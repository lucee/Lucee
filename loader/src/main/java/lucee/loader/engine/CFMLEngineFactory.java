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
import java.io.File;
import java.io.OutputStream;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.UnknownHostException;
import java.security.CodeSource;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;


import lucee.loader.util.VersionImpl;
import lucee.runtime.config.maven.Version;

import com.intergral.fusiondebug.server.FDControllerFactory;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import lucee.commons.io.log.Log;
import lucee.loader.TP;
import lucee.runtime.engine.CFMLEngineImpl;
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
public class CFMLEngineFactory {

	public static final Version VERSION_ZERO = VersionImpl.parseVersion("0.0.0.0", null);
	private static final long GB1 = 1024 * 1024 * 1024;
	private static final long MB100 = 1024 * 1024 * 100;
	private static final int MAX_REDIRECTS = 5;

	private static CFMLEngineFactory factory;
	private static CFMLEngine singelton;

	private static File luceeServerRoot;

	private final ClassLoader mainClassLoader = new TP().getClass().getClassLoader();
	private Version version;
	private File resourceRoot;

	// private PrintWriter out;

	private final LoggerImpl logger;

	// do not remove/ranme, grapped by core directly
	protected ServletConfig config;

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
	 * returns instance of this factory (singelton = always the same instance)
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

		return singelton;
	}

	/**
	 * returns instance of this factory (singelton = always the same instance)
	 *
	 * @return Singelton Instance of the Factory
	 * @throws RuntimeException runtime exception
	 */
	public static CFMLEngine getInstance() throws RuntimeException {
		if (singelton != null) return singelton;
		throw new RuntimeException("Engine is not initialized, you must first call getInstance(ServletConfig)");
	}

	public static void registerInstance(final CFMLEngine engine) {
		setEngine(engine);
	}

	/**
	 * returns instance of this factory (singelton always the same instance)
	 *
	 * @param config servlet config
	 * @param listener not used anymore, the engine is never replaced at runtime (LDEV-7016)
	 * @return Singelton Instance of the Factory
	 * @throws ServletException servlet exception
	 */
	public static CFMLEngine getInstance(final ServletConfig config, final EngineChangeListener listener) throws ServletException {
		getInstance(config);
		// register the config of this servlet, getInstance(config) does not when the engine already exists
		singelton.addServletConfig(config);

		// make the FDController visible for the FDClient
		FDControllerFactory.makeVisible();

		return singelton;
	}

	void readInitParam(final ServletConfig config) {
		if (luceeServerRoot != null) return;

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
	 * @throws ServletException
	 */
	private void initEngineIfNecessary() throws ServletException {
		if (singelton == null) initEngine();
	}

	private void initEngine() throws ServletException {
		// LDEV-7016: loader and core are one jar, the engine is created directly, there is no core to load or to switch
		final long start = System.currentTimeMillis();
		try {
			setEngine(CFMLEngineImpl.getInstance(this));
			version = singelton.getInfo().getVersion();
			log(LoggerImpl.LOG_DEBUG, "Loaded Lucee Version [" + version + "]");
		}
		catch (final Exception e) {
			ServletException se = new ServletException(e);
			Util.initCauseEL(se, e);
			throw se;
		}
		log(LoggerImpl.LOG_DEBUG, "loaded Lucee in " + (System.currentTimeMillis() - start) + "ms");
	}

	private static CFMLEngine setEngine(final CFMLEngine engine) {
		singelton = engine;
		return singelton;
	}

	protected static String getSystemPropOrEnvVar(String name, String defaultValue) {
		return Util.getSystemPropOrEnvVar(name, defaultValue);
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
		if (engine instanceof CFMLEngineImpl) return ((CFMLEngineImpl) engine).getExistingConfigServer();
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

	public LoggerImpl getLogger() {
		return logger;
	}

	// LDEV-7016: the utility methods of the former CFMLEngineFactorySupport
	private static File tempFile;
	private static File homeFile;


	/**
	 * copy an inputstream to an outputstream
	 * 
	 * @param in input stream
	 * @param out output stream
	 * @throws IOException in case the process fails
	 */
	public final static void copy(final InputStream in, final OutputStream out) throws IOException {
		final byte[] buffer = new byte[0xffff];
		int len;
		try {
			while ((len = in.read(buffer)) != -1)
				out.write(buffer, 0, len);
		}
		finally {
			closeEL(in);
			closeEL(out);
		}
	}

	/**
	 * close inputstream without an Exception
	 * 
	 * @param is input stream
	 */
	public final static void closeEL(final InputStream is) {
		try {
			if (is != null) is.close();
		}
		catch (final Throwable e) {
		}
	}

	/**
	 * close outputstream without an Exception
	 * 
	 * @param os output stream
	 */
	public final static void closeEL(final OutputStream os) {
		try {
			if (os != null) os.close();
		}
		catch (final Throwable e) {
		}
	}

	/**
	 * read String data from an InputStream and returns it as String Object
	 * 
	 * @param is InputStream to read data from.
	 * @return readed data from InputStream
	 * @throws IOException io exception
	 */
	public static String toString(final InputStream is) throws IOException {
		final BufferedReader br = new BufferedReader(new InputStreamReader(is));
		final StringBuilder content = new StringBuilder();

		String line = br.readLine();
		if (line != null) {
			content.append(line);
			while ((line = br.readLine()) != null)
				content.append("\n" + line);
		}
		br.close();
		return content.toString();
	}

	/**
	 * cast a lucee string version to an int version
	 * 
	 * @param version input version
	 * @param defaultValue default value
	 * @return int version
	 */
	public static Version toVersion(String version, final Version defaultValue) {
		// remove extension if there is any
		final int rIndex = version.lastIndexOf(".lco");
		if (rIndex != -1) version = version.substring(0, rIndex);

		return VersionImpl.parse(version, true, defaultValue);
	}

	public static String removeQuotes(String str, final boolean trim) {
		if (str == null) return str;
		if (trim) str = str.trim();
		if (str.length() < 2) return str;

		final char first = str.charAt(0);
		final char last = str.charAt(str.length() - 1);

		if ((first == '"' || first == '\'') && first == last) return str.substring(1, str.length() - 1);

		return str;
	}

	/**
	 * replace path placeholder with the real path, placeholders are
	 * [{temp-directory},{system-directory},{home-directory}]
	 * 
	 * @param path path
	 * @return updated path
	 */
	public static String parsePlaceHolder(String path) {
		if (path == null) return path;
		// Temp
		if (path.startsWith("{temp")) {
			if (path.startsWith("}", 5)) path = new File(getTempDirectory(), path.substring(6)).toString();
			else if (path.startsWith("-dir}", 5)) path = new File(getTempDirectory(), path.substring(10)).toString();
			else if (path.startsWith("-directory}", 5)) path = new File(getTempDirectory(), path.substring(16)).toString();
		}
		// System
		else if (path.startsWith("{system")) {
			if (path.charAt(7) == ':') {
				// now we read the properties name
				int end = path.indexOf('}', 8);
				if (end > 8) {
					String name = path.substring(8, end);
					String prop = System.getProperty(name);
					if (prop != null) return new File(new File(prop), path.substring(end + 1)).getAbsolutePath();
				}
			}
			else if (path.startsWith("}", 7)) path = new File(getSystemDirectory(), path.substring(8)).toString();
			else if (path.startsWith("-dir}", 7)) path = new File(getSystemDirectory(), path.substring(12)).toString();
			else if (path.startsWith("-directory}", 7)) path = new File(getSystemDirectory(), path.substring(18)).toString();
		}

		// env
		else if (path.startsWith("{env:")) {
			// now we read the properties name
			int end = path.indexOf('}', 5);
			if (end > 5) {
				String name = path.substring(5, end);
				String env = System.getenv(name);
				if (env != null) return new File(new File(env), path.substring(end + 1)).getAbsolutePath();
			}
		}

		// Home
		else if (path.startsWith("{home")) {
			if (path.startsWith("}", 5)) path = new File(getHomeDirectory(), path.substring(6)).toString();
			else if (path.startsWith("-dir}", 5)) path = new File(getHomeDirectory(), path.substring(10)).toString();
			else if (path.startsWith("-directory}", 5)) path = new File(getHomeDirectory(), path.substring(16)).toString();
		}
		// ClassLoaderDir
		if (path.startsWith("{classloader")) {
			if (path.startsWith("}", 12)) path = new File(getClassLoaderDirectory(), path.substring(13)).toString();
			else if (path.startsWith("-dir}", 12)) path = new File(getClassLoaderDirectory(), path.substring(17)).toString();
			else if (path.startsWith("-directory}", 12)) path = new File(getClassLoaderDirectory(), path.substring(23)).toString();
		}

		return path;
	}

	public static File getHomeDirectory() {
		if (homeFile != null) return homeFile;

		final String homeStr = System.getProperty("user.home");
		if (homeStr != null) {
			homeFile = new File(homeStr);
			homeFile = getCanonicalFileEL(homeFile);
		}
		return homeFile;
	}

	public static File getClassLoaderDirectory() {
		return getClassLoaderRoot(TP.class.getClassLoader());
	}

	/**
	 * returns the Temp Directory of the System
	 * 
	 * @return temp directory
	 */
	public static File getTempDirectory() {
		if (tempFile != null) return tempFile;

		final String tmpStr = System.getProperty("java.io.tmpdir");
		if (tmpStr != null) {
			tempFile = new File(tmpStr);
			if (tempFile.exists()) {
				tempFile = getCanonicalFileEL(tempFile);
				return tempFile;
			}
		}
		try {
			final File tmp = File.createTempFile("engine-check-temp-dir", ".tmp");
			tempFile = tmp.getParentFile();
			tempFile = getCanonicalFileEL(tempFile);
			tmp.delete();
		}
		catch (final IOException ioe) {
		}

		return tempFile;
	}

	/**
	 * @return return System directory
	 */
	public static File getSystemDirectory() {
		final String pathes = System.getProperty("java.library.path");
		if (pathes != null) {
			final String[] arr = pathes.split(File.pathSeparator);
			// String[] arr=List.toStringArrayEL(List.listToArray(pathes,File.pathSeparatorChar));
			for (final String element: arr)
				if (element.toLowerCase().indexOf("windows\\system") != -1) {
					final File file = new File(element);
					if (file.exists() && file.isDirectory() && file.canWrite()) return getCanonicalFileEL(file);

				}
			for (final String element: arr)
				if (element.toLowerCase().indexOf("windows") != -1) {
					final File file = new File(element);
					if (file.exists() && file.isDirectory() && file.canWrite()) return getCanonicalFileEL(file);

				}
			for (final String element: arr)
				if (element.toLowerCase().indexOf("winnt") != -1) {
					final File file = new File(element);
					if (file.exists() && file.isDirectory() && file.canWrite()) return getCanonicalFileEL(file);

				}
			for (final String element: arr)
				if (element.toLowerCase().indexOf("win") != -1) {
					final File file = new File(element);
					if (file.exists() && file.isDirectory() && file.canWrite()) return getCanonicalFileEL(file);

				}
			for (final String element: arr) {
				final File file = new File(element);
				if (file.exists() && file.isDirectory() && file.canWrite()) return getCanonicalFileEL(file);
			}
		}
		return null;
	}

	private static File getCanonicalFileEL(final File file) {
		try {
			return file.getCanonicalFile();
		}
		catch (final IOException e) {
			return file;
		}
	}
}
