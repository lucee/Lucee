/**
 * Copyright (c) 2014, the Railo Company Ltd.
 * Copyright (c) 2015, Lucee Association Switzerland
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library.  If not, see <http://www.gnu.org/licenses/>.
 */
package lucee.loader.engine;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLDecoder;
import java.net.UnknownHostException;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;


import lucee.loader.util.VersionImpl;
import lucee.runtime.config.maven.Version;

import com.intergral.fusiondebug.server.FDControllerFactory;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import lucee.commons.io.log.Log;
import lucee.loader.TP;
import lucee.loader.util.BundleInfoReader;
import lucee.loader.util.DownloadVerifier;
import lucee.loader.util.Util;
import lucee.loader.util.ZipUtil;
import lucee.loader.util.log.Logging;
import lucee.runtime.config.ConfigServer;
import lucee.runtime.config.Identification;
import lucee.runtime.config.Password;

/**
 * Factory to load CFML Engine
 */
public class CFMLEngineFactory extends CFMLEngineFactorySupport {

	/** Project sources root dir, e.g. /Users/mic/Projects/Lucee/Lucee6 */
	public static final String ARG_PROJECT_DIR = "LUCEE_PROJECT_DIR";

	/** Compiler output root dir, e.g. /Users/mic/Projects/Lucee/ide-compiler-output-6 */
	public static final String ARG_CLASSES_DIR = "LUCEE_CLASSES_DIR";

	public static final Version VERSION_ZERO = VersionImpl.parseVersion("0.0.0.0", null);
	private static final long GB1 = 1024 * 1024 * 1024;
	private static final long MB100 = 1024 * 1024 * 100;
	private static final int MAX_REDIRECTS = 5;

	private static CFMLEngineFactory factory;
	// private static CFMLEngineWrapper engineListener;
	private static CFMLEngineWrapper singelton;

	private static File luceeServerRoot;

	// the class loader of the core when it is created from source in embedded mode, null when Lucee is one jar
	private URLClassLoader coreClassLoader;
	private File coreFile;
	// private CFMLEngineWrapper engine;

	private final ClassLoader mainClassLoader = new TP().getClass().getClassLoader();
	private Version version;
	private final List<EngineChangeListener> listeners = new ArrayList<>();
	private File resourceRoot;

	// private PrintWriter out;

	private final LoggerImpl logger;

	// do not remove/ranme, grapped by core directly
	protected ServletConfig config;

	private boolean embedded;

	protected CFMLEngineFactory(final ServletConfig config) {
		Logging.startupLog();
		File logFile = null;
		this.config = config;
		try {
			logFile = new File(getResourceRoot(), "context/logs/felix.log");
			if (logFile.isFile()) {
				// more than a GB (from the time we did not control it)
				if (logFile.length() > GB1) {
					logFile.delete(); // we simply delete it
				}
				else if (logFile.length() > MB100) {
					File bak = new File(logFile.getParentFile(), "felix.1.log");
					if (bak.isFile()) bak.delete();
					logFile.renameTo(bak);
				}

			}

		}
		catch (final IOException e) {
			e.printStackTrace();
		}
		logFile.getParentFile().mkdirs();
		logger = new LoggerImpl(logFile, LoggerImpl.toLevel(Util.getSystemPropOrEnvVar("felix.log.level", null), LoggerImpl.LOG_ERROR));
	}

	/**
	 * returns instance of this factory (singelton = always the same instance) do auto update when
	 * changes occur
	 *
	 * @param config servlet config
	 * @return Singelton Instance of the Factory
	 * @throws ServletException servlet exception
	 */
	public synchronized static CFMLEngine getInstance(final ServletConfig config) throws ServletException {

		if (singelton != null) {
			if (factory == null) factory = singelton.getCFMLEngineFactory(); // not sure if this ever is done, but it does not hurt
			return singelton;
		}

		if (factory == null) factory = new CFMLEngineFactory(config);

		// read init param from config
		factory.readInitParam(config);

		factory.initEngineIfNecessary();
		singelton.addServletConfig(config);

		// add listener for update
		// factory.addListener(singelton);
		return singelton;
	}

	/**
	 * returns instance of this factory (singelton = always the same instance) do auto update when
	 * changes occur
	 *
	 * @return Singelton Instance of the Factory
	 * @throws RuntimeException runtime exception
	 */
	public static CFMLEngine getInstance() throws RuntimeException {
		if (singelton != null) return singelton;
		throw new RuntimeException("Engine is not initialized, you must first call getInstance(ServletConfig)");
	}

	public static void registerInstance(final CFMLEngine engine) {
		if (engine instanceof CFMLEngineWrapper) throw new RuntimeException("That should not happen!");
		setEngine(engine);
	}

	/**
	 * returns instance of this factory (singelton always the same instance)
	 *
	 * @param config servlet config
	 * @param listener listener
	 * @return Singelton Instance of the Factory
	 * @throws ServletException servlet exception
	 */
	public static CFMLEngine getInstance(final ServletConfig config, final EngineChangeListener listener) throws ServletException {
		getInstance(config);

		// add listener for update
		factory.addListener(listener);

		// read init param from config
		factory.readInitParam(config);

		factory.initEngineIfNecessary();
		singelton.addServletConfig(config);

		// make the FDController visible for the FDClient
		FDControllerFactory.makeVisible();

		return singelton;
	}

	void readInitParam(final ServletConfig config) {
		if (luceeServerRoot != null) return;

		String strEmbedded = config.getInitParameter("embedded");
		embedded = false;
		if (!Util.isEmpty(strEmbedded, true)) {
			strEmbedded.trim().toLowerCase();
			embedded = strEmbedded.equals("true") || strEmbedded.equals("yes");
		}

		String initParam = config.getInitParameter("lucee-server-directory");
		if (Util.isEmpty(initParam)) initParam = config.getInitParameter("lucee-server-root");
		if (Util.isEmpty(initParam)) initParam = config.getInitParameter("lucee-server-dir");
		if (Util.isEmpty(initParam)) initParam = config.getInitParameter("lucee-server");
		if (Util.isEmpty(initParam)) initParam = getSystemPropOrEnvVar("lucee.server.dir", null);

		initParam = parsePlaceHolder(removeQuotes(initParam, true));
		try {
			if (!Util.isEmpty(initParam)) {
				final File root = new File(initParam);
				if (!root.exists()) {
					if (root.mkdirs()) {
						luceeServerRoot = root.getCanonicalFile();
						return;
					}
				}
				else if (root.canWrite()) {
					luceeServerRoot = root.getCanonicalFile();
					return;
				}
			}
		}
		catch (final IOException ioe) {
			ioe.printStackTrace();
		}
	}

	/**
	 * adds a listener to the factory that will be informed when a new engine will be loaded.
	 *
	 * @param listener
	 */
	private void addListener(final EngineChangeListener listener) {
		if (!listeners.contains(listener)) listeners.add(listener);
	}

	/**
	 * @throws ServletException
	 */
	private void initEngineIfNecessary() throws ServletException {
		if (singelton == null) initEngine();
	}

	public static void main(String[] args) throws IOException {
		createBundleFromSource();

	}

	public static File createBundleFromSource() throws IOException {

		// Users/mic/Projects/Lucee/Lucee6/core/target/classes/META-INF/MANIFEST.MF
		String resPrefix = "../../../";
		String pathClas = "../core/target/classes/";
		String pathCfml = "../core/src/main/cfml/";
		String pathJava = "../core/src/main/java/";
		String pathLpom = "./pom.xml";

		String s = getSystemPropOrEnvVar(ARG_PROJECT_DIR, "");
		if (!s.isEmpty()) {
			pathCfml = Paths.get(s, "/core/src/main/cfml/").toString();
			pathJava = Paths.get(s, "/core/src/main/java/").toString();
			pathLpom = Paths.get(s, "/pom.xml").toString();
			pathClas = Paths.get(s, "/core/target/classes/").toString();
			s = getSystemPropOrEnvVar(ARG_CLASSES_DIR, "");
			if (!s.isEmpty()) {
				// Lucee core classes should be in $ARG_CLASSES_DIR/core
				pathClas = Paths.get(s, "core").toString();
			}
		}

		String pathJres = Paths.get(pathJava, "resource/").toString();

		// LUCEE_CLASS_DIR allows to set custom compiler output directory for embedded mode if it is not at
		// ${LUCEE_SOURCE_DIR}/core/target/classes,
		// e.g. LUCEE_CLASS_DIR=/workspace/src/lucee/idea-compiler-output-6/production/core
		File classesDirectory = load("classes directory", "the directory containing all compiled class files from the core project", "LUCEE_CLASS_DIR", pathClas,
				resPrefix + pathClas, true);
		System.out.println("LUCEE_CLASS_DIR: " + classesDirectory);

		// read source cfml directory
		File sourceCfml = load("source directory", "the directory containg all CFML source files from the core project", "SOURCE_DIRECTORY", pathCfml, resPrefix + pathCfml, true);
		System.out.println("SOURCE_DIRECTORY: " + sourceCfml);

		// read source java directory
		File sourceJava = load("source java directory", "the directory containing Java source files from the core project", "SOURCE_JAVA_DIR", pathJava, resPrefix + pathJava,
				true);
		System.out.println("SOURCE_JAVA_DIR: " + sourceJava);

		File resourceJava = load("resource java directory", "the directory containing resources in the Java source of the core project", "", pathJres,
				resPrefix + pathJava + "resource/", true);
		System.out.println("RESOURCE_JAVA_DIR: " + resourceJava);

		// read POM File
		File pomFile = load("pom file", "the pom.xml file from the core project", "POM_FILE", pathLpom, "../../../pom.xml", false);
		System.out.println("POM: " + pomFile);

		// if (true) return null;
		File manifestFile = new File(sourceJava, "META-INF/MANIFEST.MF");

		Manifest manifest = new Manifest();
		// Assuming the manifest file is correct and complete
		try (InputStream is = new FileInputStream(manifestFile)) {
			manifest.read(is);
		}
		Attributes main = manifest.getMainAttributes();
		String bundleName = "lucee.core";
		String bundleVersion = readVersionFromPOM(pomFile);
		System.out.println("VERSION: " + bundleVersion);

		main.put(new Attributes.Name("Lucee-Version"), bundleVersion);
		// the source manifest has no build date, InfoImpl needs one
		java.text.SimpleDateFormat builtDate = new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss 'UTC'", java.util.Locale.ENGLISH);
		builtDate.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
		main.put(new Attributes.Name("Built-Date"), builtDate.format(new java.util.Date()));

		File bundleFile = File.createTempFile(bundleName + "-", ".lco");
		bundleFile.deleteOnExit();
		// bundleFile = new File("/Users/mic/tmp8/" + bundleName + "-" + bundleVersion + "-" +
		// System.currentTimeMillis() + ".lco");

		System.out.println("LCO: " + bundleFile);

		// Output file for the JAR
		JarOutputStream jos = null;
		// FileInputStream fis = null;

		try {
			jos = new JarOutputStream(new FileOutputStream(bundleFile), manifest);
			addDirectoryToJar(jos, classesDirectory, "", new FilenameFilter() {

				@Override
				public boolean accept(File dir, String name) {
					return !name.equals(".DS_Store");
					// return !name.equals(".DS_Store") && !name.endsWith(".java");
				}
			});

			// TODO this does not all copied in the right place
			addDirectoryToJar(jos, sourceCfml, "resource/", new FilenameFilter() {

				@Override
				public boolean accept(File dir, String name) {
					return !name.endsWith(".DS_Store") && !name.endsWith(".java");
				}
			});

			addDirectoryToJar(jos, resourceJava, "resource/", new FilenameFilter() {

				@Override
				public boolean accept(File dir, String name) {
					return !name.endsWith(".DS_Store") && !name.endsWith(".java");
				}
			});

			File f = new File(sourceJava, "License.txt");
			addFileToJar(jos, f, "");
		}
		finally {
			// Util.closeEL(fis);
			Util.closeEL(jos);
		}
		return bundleFile;
	}

	private static File load(String subject, String desc, String envVarName, String relpath, String relResource, boolean dir) throws IOException {
		String env = getSystemPropOrEnvVar(envVarName, "");
		File file;
		if (!Util.isEmpty(env)) {
			file = new File(env.trim());
			if ((dir && !file.isDirectory()) || (!dir && !file.isFile()))
				throw new IOException("the " + subject + " [" + file + "] (" + desc + ") you have defined via environment variable [" + envVarName + "] does not exist!");
		}
		// try to figure out based on current location
		else {
			// try to load it relative with java.io.File
			file = new File(relpath).getCanonicalFile(); // should work

			// try to load via resource
			if ((dir && !file.isDirectory()) || (!dir && !file.isFile())) {
				file = null;
				URL res = new TP().getClass().getClassLoader().getResource("");
				File f;
				try {
					f = new File(res.toURI());
					if (f.isDirectory()) {
						file = new File(f, relResource).getCanonicalFile();
					}
				}
				catch (URISyntaxException e) {}
			}
			if (file == null || ((dir && !file.isDirectory()) || (!dir && !file.isFile()))) {
				throw new IOException("could not find the " + subject + " (" + desc + "), please set the environment variable [" + envVarName + "] that points to it.");
			}
		}
		return file;
	}

	private static String readVersionFromPOM(File pomFile) throws IOException {
		String versionTagStart = "<version>";
		String versionTagEnd = "</version>";
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		Util.copy(new FileInputStream(pomFile), baos, true, true);
		String xml = new String(baos.toByteArray());
		int startIndex = xml.indexOf(versionTagStart) + versionTagStart.length();
		int endIndex = xml.indexOf(versionTagEnd);

		if (startIndex < versionTagStart.length() || endIndex == -1) {
			throw new IOException("Version tag not found");
		}

		return xml.substring(startIndex, endIndex).trim();
	}

	private static void addFileToJar(JarOutputStream jos, File file, String archivePath) {
		JarEntry entry = new JarEntry(archivePath + file.getName());
		entry.setTime(file.lastModified());
		try {
			jos.putNextEntry(entry);
			// Write file to JAR
			try (BufferedInputStream bis = new BufferedInputStream(new FileInputStream(file))) {
				byte[] buffer = new byte[4096];
				int count;
				while ((count = bis.read(buffer)) != -1) {
					jos.write(buffer, 0, count);
				}
			}
			jos.closeEntry();
		}
		catch (Exception ex) {}
	}

	private static void addDirectoryToJar(JarOutputStream jos, File folder, String parentEntryName, FilenameFilter filter) throws IOException {

		// Recursively add files to the jar
		String name;
		for (File file: folder.listFiles()) {
			if (file.isDirectory()) {
				name = (parentEntryName + file.getName() + "/").replace("//", "/");
				// System.out.println("dir:" + name);
				addDirectoryToJar(jos, file, name, filter); // Recursive call
			}
			else {
				name = (parentEntryName + file.getName()).replace("//", "/");
				// System.out.println(name);
				if ((filter != null && !filter.accept(folder, name)) || name.equals(JarFile.MANIFEST_NAME)) {
					// System.out.println(" - skipped");
					continue; // Skip the manifest file since it's already added
				}
				addFileToJar(jos, file, parentEntryName);
			}
		}
	}

	/**
	 * Lucee is one jar when the classes of the core are visible to the classloader of the loader, then there is no core file (.lco) to
	 * load and no core to update.
	 */
	private boolean isMerged() {
		return mainClassLoader.getResource("lucee/runtime/engine/CFMLEngineImpl.class") != null;
	}

	private void initMergedEngine() throws ServletException {
		long start = System.currentTimeMillis();
		try {
			final Class<?> clazz = Class.forName("lucee.runtime.engine.CFMLEngineImpl", true, mainClassLoader);
			final Method m = clazz.getMethod("getInstance", new Class[] { CFMLEngineFactory.class });
			setEngine((CFMLEngine) m.invoke(null, new Object[] { this }));
			version = singelton.getInfo().getVersion();
			log(LoggerImpl.LOG_DEBUG, "Loaded Lucee Version [" + version + "]");
		}
		catch (final InvocationTargetException e) {
			log(e.getTargetException());
			throw new ServletException(e.getTargetException());
		}
		catch (final Exception e) {
			ServletException se = new ServletException(e);
			Util.initCauseEL(se, e);
			throw se;
		}
		log(LoggerImpl.LOG_DEBUG, "loaded Lucee in " + (System.currentTimeMillis() - start) + "ms");
	}

	private void initEngine() throws ServletException {
		if (isMerged()) {
			initMergedEngine();
			return;
		}
		// LDEV-7015: the core is never switched at runtime, it is part of the Lucee jar (merged), the only other
		// case is the embedded mode (LUCEE_PROJECT_DIR) that creates the core from the sources
		final long start = System.currentTimeMillis();
		if (isEmbeddedMode()) embedded = true;

		File lucee;
		try {
			if (!embedded) throw new IOException("the core of Lucee was not found, the classes of the Lucee core must be part of the Lucee jar");
			lucee = createBundleFromSource();
			log(LoggerImpl.LOG_DEBUG, "time to create bundle from source: " + (System.currentTimeMillis() - start) + "ms");
			setEngine(loadAndGetEngine(lucee));
			version = singelton.getInfo().getVersion();
			log(LoggerImpl.LOG_DEBUG, "Loaded Lucee Version [" + version + "]");
		}
		catch (final InvocationTargetException e) {
			log(e.getTargetException());
			throw new ServletException(e.getTargetException());
		}
		catch (final Exception e) {
			ServletException se = new ServletException(e);
			Util.initCauseEL(se, e);
			throw se;
		}

		log(LoggerImpl.LOG_DEBUG, "loaded Lucee in " + (System.currentTimeMillis() - start) + "ms");
	}

	private static CFMLEngineWrapper setEngine(final CFMLEngine engine) {
		// new RuntimeException("setEngine").printStackTrace();
		if (singelton == null) singelton = new CFMLEngineWrapper(engine);
		else if (!singelton.isIdentical(engine)) {
			singelton.setEngine(engine); // reset of the old is made before
		}
		else {
			// new RuntimeException("useless call").printStackTrace();
		}

		return singelton;
	}

	protected static String getSystemPropOrEnvVar(String name, String defaultValue) {
		return Util.getSystemPropOrEnvVar(name, defaultValue);
	}

	public boolean isEmbeddedMode() {
		String s = getSystemPropOrEnvVar(ARG_PROJECT_DIR, null);
		if (s == null) return false;
		boolean result = (new File(s)).isDirectory();
		if (!result) System.out.println(ARG_PROJECT_DIR + " is set but is not pointing to a valid directory (" + s + ")");
		return result;
	}

	public void log(final Throwable t) {
		if (logger != null) logger.log(LoggerImpl.LOG_ERROR, "", t);
	}

	public void log(final int level, final String msg) {
		if (logger != null) {
			logger.log(level, msg);
		}
	}

	public boolean restart(final Password password) throws IOException, ServletException {
		if (!singelton.can(CFMLEngine.CAN_RESTART_ALL, password)) throw new IOException("Access denied to restart CFMLEngine");

		return _restart();
	}

	public boolean restart(final String configId, final Password password) throws IOException, ServletException {
		if (!singelton.can(CFMLEngine.CAN_RESTART_CONTEXT, password))// TODO restart single context
			throw new IOException("Access denied to restart CFML Context (configId:" + configId + ")");

		return _restart();
	}

	/**
	 * restart the cfml engine
	 *
	 * @param password
	 * @return has updated
	 * @throws IOException
	 * @throws ServletException
	 */
	private synchronized boolean _restart() throws ServletException {
		if (singelton != null) singelton.reset();

		initEngine();

		ConfigServer cs = getConfigServer(singelton);
		if (cs != null) {
			Log log = cs.getLog("application");
			log.info("loader", "Lucee restarted");
		}
		System.gc();
		return true;
	}

	private ConfigServer getConfigServer(CFMLEngine engine) {
		if (engine == null) return null;
		if (engine instanceof CFMLEngineWrapper) engine = ((CFMLEngineWrapper) engine).getEngine();

		try {
			// newer Lucee version engine provide this
			Method m = engine.getClass().getDeclaredMethod("getExistingConfigServer", new Class[] {});
			return (ConfigServer) m.invoke(engine, new Object[] {});
		}
		catch (Exception e) {
			// older version
			try {
				Method m = engine.getClass().getDeclaredMethod("getConfigServerImpl", new Class[] {});
				m.setAccessible(true);
				return (ConfigServer) m.invoke(engine, new Object[] {});
			}
			catch (Exception e2) {
				e2.printStackTrace();
			}
		}
		return null;
	}

	public File downloadBundle(final String symbolicName, final String symbolicVersion, Identification id) throws IOException {
		return downloadBundle(symbolicName, symbolicVersion, id, null);
	}

	public File downloadBundle(final String symbolicName, final String symbolicVersion, Identification id, final JarFile luceeCore) throws IOException {

		final File jarDir = getBundleDirectory();

		File jar = new File(jarDir, symbolicName + "-" + symbolicVersion + ".jar");
		if (jar.isFile()) return jar;

		// before we download we check if we have it bundled
		jar = deployBundledBundle(jarDir, symbolicName, symbolicVersion);
		if (jar != null && jar.isFile()) return jar;
		if (jar != null) {
			log(LoggerImpl.LOG_INFO, jar + " should exist but does not (exist?" + jar.exists() + ";file?" + jar.isFile() + ";hidden?" + jar.isHidden() + ")");
		}

		String str = getSystemPropOrEnvVar("lucee.enable.bundle.download", null);
		if (str != null && ("false".equalsIgnoreCase(str) || "no".equalsIgnoreCase(str))) { // we do not use CFMLEngine to cast, because the engine may not exist yet and it also
																							// could be "always"
			throw (new RuntimeException("Lucee is missing the Bundle jar, " + symbolicName + ":" + symbolicVersion
					+ ", and has been prevented from downloading it. If this jar is not a core jar, it will need to be manually downloaded and placed in the {{lucee-server}}/context/bundles directory."));
		}

		jar = new File(jarDir, symbolicName + "-" + symbolicVersion + (".jar"));

		URL updateUrl;
		try {
			updateUrl = BundleProvider.getInstance().getBundleAsURL(this, symbolicName, symbolicVersion, luceeCore);
		}
		catch (Exception e) {
			throw new IOException("Failed to get an endpoint for the bundle  [" + symbolicName + ":" + symbolicVersion + "]", e);
		}

		log(LoggerImpl.LOG_INFO, "Downloading bundle [" + symbolicName + ":" + symbolicVersion + "] from " + updateUrl + " and copying to " + jar);

		int code;
		HttpURLConnection conn;
		try {
			conn = (HttpURLConnection) updateUrl.openConnection();
			conn.setRequestMethod("GET");
			conn.setConnectTimeout(BundleProvider.CONNECTION_TIMEOUT);
			conn.connect();
			code = conn.getResponseCode();
		}
		catch (UnknownHostException e) {
			log(LoggerImpl.LOG_ERROR,
					"Failed to download the bundle  [" + symbolicName + ":" + symbolicVersion + "] from [" + updateUrl + "] and copy to [" + jar + "]"); // MUST
			// remove
			throw new IOException("Failed to download the bundle  [" + symbolicName + ":" + symbolicVersion + "] from [" + updateUrl + "] and copy to [" + jar + "]", e);
		}
		// the update provider is not providing a download for this
		if (code != 200) {

			// the update provider can also provide a different (final) location for this
			int count = 1;
			while ((code == 302 || code == 301) && count++ <= MAX_REDIRECTS) {
				String location = conn.getHeaderField("Location");
				// just in case we check invalid names
				if (location == null) location = conn.getHeaderField("location");
				if (location == null) location = conn.getHeaderField("LOCATION");
				log(LoggerImpl.LOG_INFO, "download redirected:" + location);

				conn.disconnect();
				URL url = new URL(location);
				try {
					conn = (HttpURLConnection) url.openConnection();
					conn.setRequestMethod("GET");
					conn.setConnectTimeout(BundleProvider.CONNECTION_TIMEOUT);
					conn.connect();
					code = conn.getResponseCode();
				}
				catch (final UnknownHostException e) {
					log(e);
					throw new IOException("Failed to download the bundle  [" + symbolicName + ":" + symbolicVersion + "] from [" + location + "] and copy to [" + jar + "]", e);
				}
			}

			// no download available!
			if (code != 200) {
				final String msg = "Failed to download the bundle for [" + symbolicName + "] in version [" + symbolicVersion + "] from [" + updateUrl
						+ "], please download manually and copy to [" + jarDir + "]";
				log(LoggerImpl.LOG_ERROR, msg);
				conn.disconnect();
				throw new IOException(msg);
			}

		}

		// if(jar.createNewFile()) {
		// LDEV-5864: the download is verified (hash from the headers or a checksum file next to the artifact) before the jar is used
		DownloadVerifier.download(conn, jar);
		return jar;
		/*
		 * } else { throw new IOException("File ["+jar.getName()+"] already exists, won't copy new one"); }
		 */
	}

	private File deployBundledBundle(File bundleDirectory, String symbolicName, String symbolicVersion) {
		String sub = "bundles/";
		String nameAndVersion = symbolicName + "|" + symbolicVersion;
		String osgiFileName = symbolicName + "-" + symbolicVersion + ".jar";

		File trg = new File(bundleDirectory, osgiFileName);
		if (trg.isFile()) return trg;

		// first we look for an exact match
		InputStream is = getClass().getResourceAsStream("bundles/" + osgiFileName);
		if (is == null) is = getClass().getResourceAsStream("/bundles/" + osgiFileName);

		if (is != null) log(LoggerImpl.LOG_DEBUG, "Found ]/bundles/" + osgiFileName + "] in lucee.jar");
		else log(LoggerImpl.LOG_INFO, "Could not find [/bundles/" + osgiFileName + "] in lucee.jar");

		if (is != null) {
			File temp = null;
			try {
				// copy to temp file
				temp = File.createTempFile("bundle", ".tmp");
				log(LoggerImpl.LOG_DEBUG, "Copying [lucee.jar!/bundles/" + osgiFileName + "] to [" + temp + "]");
				Util.copy(new BufferedInputStream(is), new FileOutputStream(temp), true, true);

				// adding bundle
				Util.fileMove(temp, trg);
				log(LoggerImpl.LOG_DEBUG, "Adding bundle [" + symbolicName + "] in version [" + symbolicVersion + "] to [" + trg + "]");
				return trg;
			}
			catch (IOException ioe) {
				ioe.printStackTrace();
			}
			finally {
				if (temp != null && temp.exists()) temp.delete();
			}
		}

		if (isWindows()) return null;
		ZipEntry entry;
		File temp;
		ZipInputStream zis = null;
		try {
			CodeSource src = CFMLEngineFactory.class.getProtectionDomain().getCodeSource();
			if (src == null) return null;
			URL loc = src.getLocation();

			zis = new ZipInputStream(loc.openStream());
			String path, name, bundleInfo;
			int index;
			while ((entry = zis.getNextEntry()) != null) {
				temp = null;
				path = entry.getName().replace('\\', '/');
				if (path.startsWith("/")) path = path.substring(1); // some zip path start with "/" some not
				if (path.startsWith(sub) && (path.endsWith(".jar"))) { // ignore non jar files or file from elsewhere
					index = path.lastIndexOf('/') + 1;
					if (index == sub.length()) { // ignore sub directories
						name = path.substring(index);
						temp = null;
						try {
							temp = File.createTempFile("bundle", ".tmp");
							Util.copy(zis, new FileOutputStream(temp), false, true);

							bundleInfo = BundleInfoReader.loadBundleInfo(temp);
							if (bundleInfo != null && nameAndVersion.equals(bundleInfo)) {
								trg = new File(bundleDirectory, name);
								temp.renameTo(trg);
								log(LoggerImpl.LOG_DEBUG, "Adding bundle [" + symbolicName + "] in version [" + symbolicVersion + "] to [" + trg + "]");

								return trg;
							}
						}
						finally {
							if (temp != null && temp.exists()) temp.delete();
						}

					}
				}
				zis.closeEntry();
			}
		}
		catch (Throwable t) {
			Util.rethrowIfNecessary(t);
		}
		finally {
			Util.closeEL(zis);
		}
		return null;
	}

	private boolean isWindows() {
		String os = System.getProperty("os.name").toLowerCase();
		return os.startsWith("windows");
	}

	public File getBundleDirectory() throws IOException {
		File bd = getDirectoryByPropOrEnv("lucee.bundles.dir");
		if (bd != null) return bd;

		bd = new File(getResourceRoot(), "bundles");
		if (!bd.exists()) bd.mkdirs();
		return bd;
	}

	/**
	 * return directory to lucee resource root
	 *
	 * @return lucee root directory
	 * @throws IOException exception thrown
	 */
	public File getResourceRoot() throws IOException {
		if (resourceRoot == null) {
			resourceRoot = new File(_getResourceRoot(), "lucee-server");
			if (!resourceRoot.exists()) resourceRoot.mkdirs();
		}
		return resourceRoot;
	}

	/**
	 * @return return running context root
	 * @throws IOException
	 * @throws IOException
	 */
	private File _getResourceRoot() throws IOException {

		// custom configuration
		if (luceeServerRoot == null) readInitParam(config);
		if (luceeServerRoot != null) return luceeServerRoot;

		File lbd = getDirectoryByPropOrEnv("lucee.base.dir"); // directory defined by the caller

		File root = lbd;
		// get the root directory
		if (root == null) root = getDirectoryByProp("jboss.server.home.dir"); // Jboss/Jetty|Tomcat
		if (root == null) root = getDirectoryByProp("jonas.base"); // Jonas
		if (root == null) root = getDirectoryByProp("catalina.base"); // Tomcat
		if (root == null) root = getDirectoryByProp("jetty.home"); // Jetty
		if (root == null) root = getDirectoryByProp("org.apache.geronimo.base.dir"); // Geronimo
		if (root == null) root = getDirectoryByProp("com.sun.aas.instanceRoot"); // Glassfish
		if (root == null) root = getDirectoryByProp("env.DOMAIN_HOME"); // weblogic
		if (root == null) root = getClassLoaderRoot(mainClassLoader).getParentFile().getParentFile();

		final File classicRoot = getClassLoaderRoot(mainClassLoader);

		// in case of a war file the server root need to be with the context
		if (lbd == null) {
			File webInf = getWebInfFolder(classicRoot);
			if (webInf != null) {
				root = webInf;
				if (!root.exists()) root.mkdir();
				log(LoggerImpl.LOG_DEBUG, "war-root-directory:" + root);
			}
		}

		log(LoggerImpl.LOG_DEBUG, "root-directory:" + root);

		if (root == null) throw new IOException("Can't locate the root of the servlet container, please define a location (physical path) for the server configuration"
				+ " with help of the servlet init param [lucee-server-directory] in the web.xml where the Lucee Servlet is defined" + " or the system property [lucee.base.dir].");

		final File modernDir = new File(root, "lucee-server");
		if (true) {
			// there is a server context in the old lucee location, move that one
			File classicDir;
			log(LoggerImpl.LOG_DEBUG, "classic-root-directory:" + classicRoot);
			boolean had = false;
			if (classicRoot.isDirectory() && (classicDir = new File(classicRoot, "lucee-server")).isDirectory()) {
				log(LoggerImpl.LOG_DEBUG, "had lucee-server classic" + classicDir);
				moveContent(classicDir, modernDir);
				had = true;
			}
			// there is a railo context
			if (!had && classicRoot.isDirectory() && (classicDir = new File(classicRoot, "railo-server")).isDirectory()) {
				log(LoggerImpl.LOG_DEBUG, "Had railo-server classic" + classicDir);
				// check if there is a Railo context
				copyRecursiveAndRename(classicDir, modernDir);
				// zip the railo-server di and delete it (optional)
				try {
					ZipUtil.zip(classicDir, new File(root, "railo-server-context-old.zip"));
					Util.delete(classicDir);
				}
				catch (final Throwable t) {
					t.printStackTrace();
				}
				// moveContent(classicDir,new File(root,"lucee-server"));
			}
		}

		return root;
	}

	private static File getWebInfFolder(File file) {
		File parent;
		while (file != null && !file.getName().equals("WEB-INF")) {
			parent = file.getParentFile();
			if (file.equals(parent)) return null; // this should not happen, simply to be sure
			file = parent;
		}
		return file;
	}

	private static void copyRecursiveAndRename(final File src, File trg) throws IOException {
		if (!src.exists()) return;

		if (src.isDirectory()) {
			if (!trg.exists()) trg.mkdirs();

			final File[] files = src.listFiles();
			for (final File file: files)
				copyRecursiveAndRename(file, new File(trg, file.getName()));
		}
		else if (src.isFile()) {
			if (trg.getName().endsWith(".rc") || trg.getName().startsWith(".")) return;

			if (trg.getName().equals("railo-server.xml")) {
				trg = new File(trg.getParentFile(), "lucee-server.xml");
				// cfLuceeConfiguration
				final FileInputStream is = new FileInputStream(src);
				final FileOutputStream os = new FileOutputStream(trg);
				try {
					String str = Util.toString(is);
					str = str.replace("<cfRailoConfiguration", "<!-- copy from Railo context --><cfLuceeConfiguration");
					str = str.replace("</cfRailoConfiguration", "</cfLuceeConfiguration");

					str = str.replace("<railo-configuration", "<!-- copy from Railo context --><cfLuceeConfiguration");
					str = str.replace("</railo-configuration", "</cfLuceeConfiguration");

					str = str.replace("{railo-config}", "{lucee-config}");
					str = str.replace("{railo-server}", "{lucee-server}");
					str = str.replace("{railo-web}", "{lucee-web}");
					str = str.replace("\"railo.commons.", "\"lucee.commons.");
					str = str.replace("\"railo.runtime.", "\"lucee.runtime.");
					str = str.replace("\"railo.cfx.", "\"lucee.cfx.");
					str = str.replace("/railo-context.ra", "/lucee-context.lar");
					str = str.replace("/railo-context", "/lucee");
					str = str.replace("railo-server-context", "lucee-server");
					str = str.replace("http://www.getrailo.org", "https://update.lucee.org");
					str = str.replace("http://www.getrailo.com", "https://update.lucee.org");

					final ByteArrayInputStream bais = new ByteArrayInputStream(str.getBytes());

					try {
						Util.copy(bais, os);
						bais.close();
					}
					finally {
						Util.closeEL(is, os);
					}
				}
				finally {
					Util.closeEL(is, os);
				}
				return;
			}

			final FileInputStream is = new FileInputStream(src);
			final FileOutputStream os = new FileOutputStream(trg);
			try {
				Util.copy(is, os);
			}
			finally {
				Util.closeEL(is, os);
			}
		}
	}

	private void moveContent(final File src, final File trg) throws IOException {
		if (src.isDirectory()) {
			final File[] children = src.listFiles();
			if (children != null) for (final File element: children)
				moveContent(element, new File(trg, element.getName()));
			src.delete();
		}
		else if (src.isFile()) {
			trg.getParentFile().mkdirs();
			src.renameTo(trg);
		}
	}

	private File getDirectoryByPropOrEnv(final String name) {
		File file = getDirectoryByProp(name);
		if (file != null) return file;
		return getDirectoryByEnv(name);
	}

	private File getDirectoryByProp(final String name) {
		return _getDirectoryBy(System.getProperty(name));
	}

	private File getDirectoryByEnv(final String name) {
		return _getDirectoryBy(System.getenv(name));
	}

	private File _getDirectoryBy(final String value) {
		if (Util.isEmpty(value, true)) return null;

		final File dir = new File(value);
		dir.mkdirs();
		if (dir.isDirectory()) return dir;

		return null;
	}

	/**
	 * returns the path where the classloader is located
	 *
	 * @param cl ClassLoader
	 * @return file of the classloader root
	 */
	public static File getClassLoaderRoot(final ClassLoader cl) {
		final String path = "lucee/loader/engine/CFMLEngine.class";
		final URL res = cl.getResource(path);
		if (res == null) return null;
		// get file and remove all after !
		String strFile = null;
		try {
			strFile = URLDecoder.decode(res.getFile().trim(), "iso-8859-1");
		}
		catch (final UnsupportedEncodingException e) {

		}
		int index = strFile.indexOf('!');
		if (index != -1) strFile = strFile.substring(0, index);

		// remove path at the end
		index = strFile.lastIndexOf(path);
		if (index != -1) strFile = strFile.substring(0, index);

		// remove "file:" at start and lucee.jar at the end
		if (strFile.startsWith("file:")) strFile = strFile.substring(5);
		if (strFile.endsWith("lucee.jar")) strFile = strFile.substring(0, strFile.length() - 9);

		File file = new File(strFile);
		if (file.isFile()) file = file.getParentFile();

		return file;
	}

	private CFMLEngine loadAndGetEngine(final File coreFile) throws IOException, ClassNotFoundException, SecurityException, NoSuchMethodException, IllegalArgumentException, IllegalAccessException, InvocationTargetException {
		long start = System.currentTimeMillis();
		// the core file is a plain jar, loaded by its own class loader on top of the one of the loader
		final URLClassLoader old = coreClassLoader;
		final File oldFile = this.coreFile;
		final URLClassLoader cl = new URLClassLoader(new URL[] { coreFile.toURI().toURL() }, mainClassLoader);
		final CFMLEngine engine;
		try {
			final Class<?> clazz = cl.loadClass("lucee.runtime.engine.CFMLEngineImpl");
			log(LoggerImpl.LOG_DEBUG, "loadClass(CFMLEngineImpl): " + (System.currentTimeMillis() - start) + "ms");
			final Method m = clazz.getMethod("getInstance", new Class[] { CFMLEngineFactory.class });
			start = System.currentTimeMillis();
			engine = (CFMLEngine) m.invoke(null, new Object[] { this });
		}
		catch (final Exception | Error e) {
			try {
				cl.close();
			}
			catch (final IOException ioe) {
				log(ioe);
			}
			throw e;
		}
		coreClassLoader = cl;
		this.coreFile = coreFile;
		log(LoggerImpl.LOG_DEBUG, "getInstance().invoke (engine initialization): " + (System.currentTimeMillis() - start) + "ms");
		if (old != null) {
			try {
				old.close();
			}
			catch (final IOException ioe) {
				log(ioe);
			}
		}
		if (oldFile != null && !oldFile.equals(coreFile)) oldFile.delete();
		return engine;
	}

	public LoggerImpl getLogger() {
		return logger;
	}

}