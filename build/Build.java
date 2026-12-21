import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.jar.Manifest;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * LDEV-7140 the steps of the build that Ant did before, started as a Java source file by the exec-maven-plugin
 * (java build/Build.java [mode] [arguments]). The modes:
 *
 * manifest: the version file (lucee/version) and the manifest of the jar (the manifest of the loader plus the headers of the core, plus Lucee-Version and Built-Date) in the classes folder,
 * it fails when the manifest of the core contains OSGi headers (LDEV-7013). What the antrun execution version-and-manifest did.
 * manifest [root folder] [classes folder] [version] [build timestamp]
 *
 * extensions: the extensions of the build (what the Ant targets check-*, addExtensions and copyExtensions did). The extensions are
 * defined in the headers Require-Extension (bundled in the jar) and Minimal-Extension (only the build installs them) of the manifest of the core. The build property build.extensions of the pom repeats the versions of Minimal-Extension.
 *
 * - cleans the temp folder of the build
 * - downloads the .lex files that are not in the cache folder yet (the cache is shared with the other worktrees of the clone, a download
 *   goes to a part file that only this process uses, is checked against the .sha1 file when there is one and gets its name with one atomic rename)
 * - copies them into [classes]/extensions (with the .index file), they are bundled into the jar
 * - copies them into the base folder of the Lucee that creates the archives
 *
 * Started as a Java source file by the exec-maven-plugin:
 * extensions [core MANIFEST.MF] [root folder] [cache folder] [classes folder] [temp folder] [Maven Central url] [lucee-services url] [snapshot url]
 *
 * context: the files of the context (CFML of the admin, the documentation ...) merged in temp/context, TestBox and its globber module in temp/testbox
 * (what copyDeployFiles and __extract_testbox did)
 * context [root folder] [cache folder] [temp folder] [version] [TestBox version] [TestBox url] [globber version] [globber url]
 *
 * maven: the maven folder of the bundled extensions (lucee.runtime.mvn.MavenBundleCollector, the classes of the core are in the classpath)
 * maven [core MANIFEST.MF] [root folder] [cache folder] [classes folder] [skip: true|false] [Maven Central url] [lucee-services url]
 *
 * finish: the archives that Lucee created (build/archives.cfs) go in the jar, the json files next to it, the base folder for the tests in target/archive
 * finish [temp folder] [classes folder] [target folder]
 *
 * variants: the light jar (no bundled extensions, no maven folder, no Require-Extension in the manifest) and the zero jar (the light jar without the admin and the
 * documentation), built from the shaded jar. They go to the GitHub release and to maven.lucee-services.com, Maven attaches them with the classifiers light and zero.
 * variants [the shaded jar] [target folder] [version]
 *
 * tests: runs the CFML test cases (build/tests.cfs) with the jar that was built, in a JVM of its own (what the Ant targets tests, __build_testbox and __extract_testbox did)
 * warmup: starts the jar that was built with lucee.enable.warmup=true, Lucee has to exit with 0 by itself (build/warmup.cfs)
 * both: key=value arguments, see tests() and warmup()
 *
 * In a git worktree the default cache (root/cache) is the cache of the main worktree, so a new worktree does not download the extensions again.
 */
public class Build {

	private static final String PID = java.lang.management.ManagementFactory.getRuntimeMXBean().getName().split("@")[0];

	private static class Ext {
		String group;
		String artifact;
		String version;
		String classifier = "";

		/** the file in the cache folder */
		String cacheName() {
			return "mvn_" + group + "_" + artifact + "_" + version + (classifier.isEmpty() ? "" : "_" + classifier) + ".lex";
		}

		/** the file in the base folder of Lucee (extensions/available), without the classifier */
		String availableName() {
			return "mvn_" + group + "_" + artifact + "_" + version + ".lex";
		}

		@Override
		public String toString() {
			return group + ":" + artifact + ":" + version + (classifier.isEmpty() ? "" : ":" + classifier);
		}
	}

	public static void main(String[] all) throws Exception {
		if (all.length < 1) {
			System.err.println("usage: Build <extensions|context|maven|finish> [arguments]");
			System.exit(2);
		}
		String[] args = java.util.Arrays.copyOfRange(all, 1, all.length);
		switch (all[0]) {
		case "manifest":
			manifest(args);
			break;
		case "extensions":
			extensions(args);
			break;
		case "context":
			context(args);
			break;
		case "maven":
			maven(args);
			break;
		case "finish":
			finish(args);
			break;
		case "tests":
			tests(args);
			break;
		case "warmup":
			warmup(args);
			break;
		case "variants":
			variants(args);
			break;
		default:
			System.err.println("unknown mode [" + all[0] + "]");
			System.exit(2);
		}
	}

	private static final String[] OSGI_HEADERS = new String[] { "Bundle-Version:", "Bundle-Name:", "Bundle-SymbolicName:", "Bundle-ManifestVersion:",
			"Bundle-RequiredExecutionEnvironment:", "Bundle-ClassPath:", "Import-Package:", "Export-Package:" };

	private static void manifest(String[] args) throws Exception {
		if (args.length < 4) {
			System.err.println("usage: Build manifest [root folder] [classes folder] [version] [build timestamp]");
			System.exit(2);
		}
		Path root = new File(args[0]).toPath();
		Path classes = new File(args[1]).toPath();
		String version = args[2];
		String timestamp = args[3];

		Path loader = root.resolve("loader/src/main/java/META-INF/MANIFEST.MF");
		Path core = root.resolve("core/src/main/java/META-INF/MANIFEST.MF");

		// LDEV-7013 the manifest of the core has no OSGi headers anymore, the file is merged from 8.0: when the headers come back with a merge, keep the 9.0 version of the file
		String coreText = new String(Files.readAllBytes(core), StandardCharsets.UTF_8);
		for (String header: OSGI_HEADERS) {
			if (coreText.contains("\n" + header)) {
				System.err.println("core/src/main/java/META-INF/MANIFEST.MF contains OSGi headers, Lucee 9 is not an OSGi bundle (LDEV-7013). When merging 8.0 into 9.0 keep the 9.0 version of the file.");
				System.exit(1);
			}
		}

		Files.createDirectories(classes.resolve("lucee"));
		Files.write(classes.resolve("lucee/version"), (version + ":" + timestamp).getBytes(StandardCharsets.UTF_8));

		StringBuilder sb = new StringBuilder();
		for (String line: Files.readAllLines(loader, StandardCharsets.UTF_8)) {
			if (line.trim().isEmpty()) continue;
			sb.append(line).append('\n');
		}
		for (String line: Files.readAllLines(core, StandardCharsets.UTF_8)) {
			if (line.trim().isEmpty() || line.startsWith("Manifest-Version:")) continue;
			sb.append(line).append('\n');
		}
		sb.append("Lucee-Version: ").append(version).append('\n');
		sb.append("Built-Date: ").append(timestamp).append('\n');
		Files.createDirectories(classes.resolve("META-INF"));
		Files.write(classes.resolve("META-INF/MANIFEST.MF"), sb.toString().getBytes(StandardCharsets.UTF_8));
	}

	private static void extensions(String[] args) throws Exception {
		if (args.length < 8) {
			System.err.println("usage: Build extensions <core MANIFEST.MF> <root> <cache> <classes> <temp> <repo url: Maven Central> <repo url: lucee-services> <repo url: snapshots>");
			System.exit(2);
		}
		File manifest = new File(args[0]);
		File root = new File(args[1]);
		File cache = sharedCache(root, new File(args[2]));
		File classes = new File(args[3]);
		File temp = new File(args[4]);
		String central = slash(args[5]);
		String cdn = slash(args[6]);
		String snapshots = slash(args[7]);

		List<Ext> exts = readRequiredExtensions(manifest);
		// LDEV-6589 the extensions of Minimal-Extension are not part of the jar, but the build needs them (the archives are compiled with them)
		List<Ext> all = new ArrayList<>(exts);
		for (Ext ext: readExtensions(manifest, "Minimal-Extension")) {
			boolean known = false;
			for (Ext e: exts)
				if (e.group.equals(ext.group) && e.artifact.equals(ext.artifact)) known = true;
			if (!known) all.add(ext);
		}
		if (all.isEmpty()) throw new IOException("no extension defined in the header Require-Extension or Minimal-Extension of " + manifest);

		System.out.println("---------- clean " + temp + " ----------");
		delete(temp.toPath());
		cache.mkdirs();

		Path extDir = classes.toPath().resolve("extensions");
		delete(extDir);
		Files.createDirectories(extDir);
		Path available = temp.toPath().resolve("archive/base/lucee-server/context/extensions/available");
		Files.createDirectories(available);

		StringBuilder index = new StringBuilder();
		for (Ext ext: all) {
			File lex = new File(cache, ext.cacheName());
			if (!isCompleteArchive(lex)) {
				String url = resolve(ext, central, cdn, snapshots);
				System.out.println("download " + url);
				downloadWithRetry(url, lex);
			}
			Files.copy(lex.toPath(), available.resolve(ext.availableName()), StandardCopyOption.REPLACE_EXISTING);
			if (!exts.contains(ext)) continue;
			String name = "mvn_" + ext.group + "_" + ext.artifact + "_" + version(lex) + ".lex";
			Files.copy(lex.toPath(), extDir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
			index.append(name).append(';');
			System.out.println("add " + extDir.resolve(name));
		}
		Files.write(extDir.resolve(".index"), index.toString().getBytes(StandardCharsets.UTF_8));
		System.out.println("---------- " + exts.size() + " bundled extensions, " + (all.size() - exts.size()) + " more for the build ----------");
	}

	/** in a git worktree .git is a file ("gitdir: [main]/.git/worktrees/[name]"), the default cache is then the cache of the main worktree */
	static File sharedCache(File root, File cache) throws IOException {
		if (!cache.getCanonicalFile().equals(new File(root, "cache").getCanonicalFile())) {
			System.out.println("cache set by the user: " + cache);
			return cache;
		}
		File git = new File(root, ".git");
		if (!git.isFile()) return cache;
		String line = Files.readAllLines(git.toPath(), StandardCharsets.UTF_8).stream().findFirst().orElse("");
		String gitdir = line.substring(line.indexOf(':') + 1).trim();
		int idx = gitdir.lastIndexOf("/worktrees/");
		if (idx == -1) idx = gitdir.lastIndexOf("\\worktrees\\");
		// a submodule has "[main]/.git/modules/[name]", a bare repository "[bare]/worktrees/[name]": only a worktree of a normal repository shares
		File common = idx == -1 ? null : new File(gitdir.substring(0, idx));
		if (common == null || !common.getName().equals(".git") || !common.isDirectory()) {
			System.out.println(root + " is no worktree of a normal repository, the cache stays in this tree");
			return cache;
		}
		File shared = new File(common.getParentFile(), "cache");
		System.out.println("worktree of " + common.getParentFile() + ", the extension cache is shared: " + shared);
		return shared;
	}

	// MARK: context

	// the files Ant does not copy (default excludes of the copy task)
	private static boolean excluded(Path file) {
		String n = file.getFileName().toString();
		return n.equals(".DS_Store") || n.equals(".git") || n.equals(".gitattributes") || n.equals(".gitignore") || n.equals(".gitmodules") || n.equals(".svn")
				|| n.equals(".cvsignore") || n.equals("CVS") || n.equals("SCCS") || n.equals("vssver.scc") || n.equals(".hg") || n.equals(".hgignore") || n.equals(".hgsub")
				|| n.equals(".hgsubstate") || n.equals(".hgtags") || n.equals(".bzr") || n.equals(".bzrignore") || n.endsWith("~") || n.startsWith("._")
				|| (n.startsWith("#") && n.endsWith("#")) || n.startsWith(".#") || (n.startsWith("%") && n.endsWith("%"));
	}

	private interface Filter {
		boolean accept(Path relative);
	}

	/** copies the files below source to target (overwrite), only the files the filter accepts; a missing source is an error, as it is for the copy task */
	private static int copyTree(Path source, Path target, Filter filter) throws IOException {
		if (!Files.isDirectory(source)) throw new IOException("the folder " + source + " does not exist");
		int[] count = new int[1];
		try (Stream<Path> walk = Files.walk(source)) {
			for (Path file: (Iterable<Path>) walk::iterator) {
				Path rel = source.relativize(file);
				boolean skip = false;
				for (Path part: rel)
					if (excluded(part)) skip = true;
				if (skip || rel.toString().isEmpty()) continue;
				if (Files.isDirectory(file)) {
					// an empty folder is copied when the filter accepts it (as the copy task of Ant does)
					if (filter == null || filter.accept(rel)) Files.createDirectories(target.resolve(rel));
				}
				else if (filter == null || filter.accept(rel)) {
					Files.createDirectories(target.resolve(rel).getParent());
					Files.copy(file, target.resolve(rel), StandardCopyOption.REPLACE_EXISTING);
					count[0]++;
				}
			}
		}
		return count[0];
	}

	private static boolean isPluginFile(Path rel) {
		String n = rel.getFileName().toString();
		return n.endsWith(".cfm") || n.endsWith(".cfc") || n.endsWith(".xml") || n.endsWith(".json");
	}

	private static void context(String[] args) throws Exception {
		if (args.length < 8) {
			System.err.println("usage: Build context <root> <cache> <temp> <version> <TestBox version> <TestBox url> <globber version> <globber url>");
			System.exit(2);
		}
		File root = new File(args[0]);
		File cache = sharedCache(root, new File(args[1]));
		Path temp = new File(args[2]).toPath();
		String version = args[3];
		Path srcCore = root.toPath().resolve("core/src/main/java");
		Path srcCfml = root.toPath().resolve("core/src/main/cfml/context");
		Path ctx = temp.resolve("context");

		// the version of the build, used for the docker build
		Files.write(root.toPath().resolve("buildVersionNumber.txt"), version.getBytes(StandardCharsets.UTF_8));

		System.out.println("---------- copying files from " + srcCfml + " and " + srcCore.resolve("resource") + " to " + ctx + " ----------");
		// a run of this mode never merges over the files of an earlier one
		delete(ctx);
		delete(temp.resolve("testbox"));
		Files.createDirectories(ctx.resolve("cfml"));
		// context files are both under cfml and java, they are merged in the temp folder
		copyTree(srcCore.resolve("resource"), ctx.resolve("context"), null);
		copyTree(srcCfml, ctx.resolve("cfml"), null);
		Filter json = rel -> rel.getFileName().toString().endsWith(".json") && rel.getNameCount() == 1;
		copyTree(srcCfml.resolve("admin/resources/language"), ctx.resolve("context/admin/resources/language"), json);
		copyTree(srcCfml.resolve("admin/plugin"), ctx.resolve("context/admin/plugin"), BuildFilters.PLUGIN);

		// separate the lucee context from the admin and the docs
		Filter noAdminDoc = rel -> !(rel.startsWith("admin") || rel.startsWith("doc"));
		copyTree(ctx.resolve("cfml"), ctx.resolve("cfml-context"), noAdminDoc);
		copyTree(srcCfml.resolve("admin/resources/language"), ctx.resolve("cfml-context/admin/resources/language"), json);
		copyTree(srcCfml.resolve("admin/plugin"), ctx.resolve("cfml-context/admin/plugin"), BuildFilters.PLUGIN);

		testbox(cache, temp, args[4], args[5], args[6], args[7]);
		Files.createDirectories(temp.resolve("loader/extensions"));
	}

	/** TestBox and its globber module: downloaded into the cache, extracted into temp/testbox */
	private static void testbox(File cache, Path temp, String tbVersion, String tbUrl, String gVersion, String gUrl) throws IOException {
		cache.mkdirs();
		File tbZip = new File(cache, "testbox-" + tbVersion + ".zip");
		if (!isCompleteArchive(tbZip)) downloadWithRetry(tbUrl, tbZip);
		File gZip = new File(cache, "globber-" + gVersion + ".zip");
		if (!isCompleteArchive(gZip)) downloadWithRetry(gUrl, gZip);
		Path testbox = temp.resolve("testbox");
		delete(testbox);
		System.out.println("---------- extracting TestBox " + tbVersion + " and globber " + gVersion + " ----------");
		unzip(tbZip, testbox, null, 0);
		// only the models are needed, without the first folder of the archive
		unzip(gZip, testbox.resolve("system/modules/globber"), name -> name.startsWith("globber-" + gVersion + "/models/") || name.equals("globber-" + gVersion + "/box.json"), 1);
	}

	private interface NameFilter {
		boolean accept(String name);
	}

	/** cutDirs: the number of leading folders that are removed from the names in the archive */
	private static void unzip(File zip, Path target, NameFilter filter, int cutDirs) throws IOException {
		try (ZipFile zf = new ZipFile(zip)) {
			java.util.Enumeration<? extends ZipEntry> entries = zf.entries();
			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				String name = entry.getName();
				if (filter != null && !filter.accept(name)) continue;
				String[] parts = name.split("/");
				if (parts.length <= cutDirs) continue;
				Path dest = target.resolve(String.join("/", java.util.Arrays.copyOfRange(parts, cutDirs, parts.length))).normalize();
				if (!dest.startsWith(target.normalize())) throw new IOException("the entry " + name + " of " + zip + " points outside of " + target);
				if (entry.isDirectory()) {
					Files.createDirectories(dest);
					continue;
				}
				Files.createDirectories(dest.getParent());
				try (InputStream is = zf.getInputStream(entry)) {
					Files.copy(is, dest, StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}
	}

	private static class BuildFilters {
		static final Filter PLUGIN = rel -> isPluginFile(rel);
	}

	// MARK: maven

	private static void maven(String[] args) throws Exception {
		if (args.length < 7) {
			System.err.println("usage: Build maven <core MANIFEST.MF> <root> <cache> <classes> <skip> <repo url: Maven Central> <repo url: lucee-services>");
			System.exit(2);
		}
		if ("true".equalsIgnoreCase(args[4])) {
			System.out.println("skipMavenBundle is set, the maven folder is not collected");
			return;
		}
		File root = new File(args[1]);
		File cache = sharedCache(root, new File(args[2]));
		File classes = new File(args[3]);
		delete(classes.toPath().resolve("maven"));
		System.out.println("---------- collect maven dependencies of the bundled extensions ----------");
		// the classes of the core are in the classpath of the process, the class is not known when this file is compiled
		Class.forName("lucee.runtime.mvn.MavenBundleCollector").getMethod("main", String[].class).invoke(null,
				(Object) new String[] { args[0], cache.getPath(), new File(classes, "maven").getPath(), new File(classes, "extensions").getPath(), slash(args[5]), slash(args[6]) });
	}

	// MARK: finish

	private static void finish(String[] args) throws Exception {
		if (args.length < 3) {
			System.err.println("usage: Build finish <temp> <classes> <target>");
			System.exit(2);
		}
		Path archive = new File(args[0]).toPath().resolve("archive");
		Path classes = new File(args[1]).toPath();
		Path target = new File(args[2]).toPath();
		System.out.println("---------- copy the generated archives in place ----------");
		for (String lar: new String[] { "lucee-context.lar", "lucee-admin.lar", "lucee-doc.lar" })
			copyFile(archive.resolve(lar), classes.resolve("resource/context/" + lar));
		copyFile(archive.resolve("config-schema.json"), target.resolve("config-schema.json"));
		copyFile(archive.resolve("env-vars.json"), target.resolve("env-vars.json"));
		// the tests need the archives and the base folder of the build
		copyTree(archive, target.resolve("archive"), null);
	}

	private static void copyFile(Path from, Path to) throws IOException {
		if (!Files.isRegularFile(from)) throw new IOException(from + " was not created");
		Files.createDirectories(to.getParent());
		Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
	}

	// MARK: tests and warmup

	private static java.util.Map<String, String> options(String[] args) {
		java.util.Map<String, String> map = new java.util.HashMap<>();
		for (String arg: args) {
			int index = arg.indexOf('=');
			if (index == -1) continue;
			map.put(arg.substring(0, index), arg.substring(index + 1));
		}
		return map;
	}

	private static boolean on(String value) {
		return "true".equalsIgnoreCase(value == null ? "" : value.trim());
	}

	/** the classpath of the project without what the jar brings itself (the classes folder, ASM and commons-pool2 are shaded into it) */
	private static List<String> runtimeClasspath(String classpath, File classes) throws IOException {
		List<String> result = new ArrayList<>();
		for (String entry: classpath.split(File.pathSeparator)) {
			if (entry.isEmpty()) continue;
			String norm = entry.replace('\\', '/');
			if (new File(entry).getCanonicalFile().equals(classes.getCanonicalFile())) continue;
			if (norm.contains("/org/ow2/asm/") || norm.contains("/org/apache/commons/commons-pool2/")) continue;
			result.add(entry);
		}
		return result;
	}

	/**
	 * the tests run with jakarta 11 (a patch from the Ant build: the code base has to work with 10 and 11), the jars are in the maven repository of the user, downloaded
	 * from Maven Central when they are not there
	 */
	private static List<String> jakarta11(List<String> classpath, String version, String central) throws IOException {
		List<String> result = new ArrayList<>();
		for (String entry: classpath) {
			String norm = entry.replace('\\', '/');
			String replaced = entry;
			for (String artifact: new String[] { "jakarta.jakartaee-api", "jakarta.jakartaee-web-api" }) {
				if (!norm.matches(".*/jakarta/platform/" + artifact.replace(".", "\\.") + "/[^/]+/" + artifact.replace(".", "\\.") + "-[^/]+\\.jar")) continue;
				File jar = new File(System.getProperty("user.home"), ".m2/repository/jakarta/platform/" + artifact + "/" + version + "/" + artifact + "-" + version + ".jar");
				if (!isCompleteArchive(jar)) {
					jar.getParentFile().mkdirs();
					downloadWithRetry(slash(central) + "jakarta/platform/" + artifact + "/" + version + "/" + artifact + "-" + version + ".jar", jar);
				}
				replaced = jar.getPath();
			}
			result.add(replaced);
		}
		return result;
	}

	private static int run(List<String> command, File dir) throws IOException, InterruptedException {
		System.out.println("---------- " + String.join(" ", command.subList(0, Math.min(command.size(), 3))) + " ... ----------");
		return new ProcessBuilder(command).directory(dir).inheritIO().start().waitFor();
	}

	/**
	 * key=value: root, cache, temp, target, jar (the jar that was built), java (another Java for the tests, optional), testbox.version,
	 * testbox.url, globber.version, globber.url, jakarta.version, central, test.extensions (the extensions the tests need), testExtensions (a folder with additional .lex
	 * files) and the test properties (testFilter, testLabels, testHideJavaStack, testVerbose, testAdditional, testSkip, testDebug, testDebugAbort, testRandomSort,
	 * testSuiteExtends, testServices, testDebugger, UseEpsilonGC, FlightRecording, LUCEE_BUILD_ENV), that are handed over to the tests.
	 */
	private static void tests(String[] args) throws Exception {
		java.util.Map<String, String> o = options(args);
		File root = new File(o.get("root"));
		File cache = sharedCache(root, new File(o.get("cache")));
		Path temp = new File(o.get("temp")).toPath();
		File target = new File(o.get("target"));
		Path test = root.toPath().resolve("test");

		// the tests start with a clean temp folder, what they need from the build is put back: the archives (base folder, testbox.lar), the jar
		delete(temp);
		Files.createDirectories(temp);
		copyTree(target.toPath().resolve("archive"), temp.resolve("archive"), null);
		Files.copy(new File(o.get("jar")).toPath(), temp.resolve("lucee.jar"), StandardCopyOption.REPLACE_EXISTING);
		testbox(cache, temp, o.get("testbox.version"), o.get("testbox.url"), o.get("globber.version"), o.get("globber.url"));

		// additional extensions to install
		String extDir = o.getOrDefault("testExtensions", "");
		if (!extDir.isEmpty()) {
			File[] lexes = new File(extDir).listFiles((d, n) -> n.endsWith(".lex"));
			Path deploy = temp.resolve("archive/base/lucee-server/deploy");
			Files.createDirectories(deploy);
			System.out.println("Adding test extensions (*.lex) from: [" + extDir + "]");
			if (lexes != null) for (File lex: lexes) {
				System.out.println("Deploying test extension: [" + lex + "]");
				Files.copy(lex.toPath(), deploy.resolve(lex.getName()), StandardCopyOption.REPLACE_EXISTING);
			}
		}

		// the jar first, then the libraries, then the jars of the tests
		List<String> cp = new ArrayList<>();
		cp.add(temp.resolve("lucee.jar").toString());
		cp.addAll(jakarta11(runtimeClasspath(System.getProperty("java.class.path"), new File(o.get("jar")).getParentFile().toPath().resolve("classes").toFile()), o.getOrDefault("jakarta.version", "11.0.0"), o.getOrDefault("central", "https://repo1.maven.org/maven2/")));
		File[] jars = test.resolve("lib").toFile().listFiles((d, n) -> n.endsWith(".jar"));
		if (jars != null) for (File jar: jars)
			cp.add(jar.getPath());

		List<String> cmd = new ArrayList<>();
		String javaExec = o.getOrDefault("java", "").trim();
		cmd.add(javaExec.isEmpty() ? System.getProperty("java.home") + File.separator + "bin" + File.separator + "java" : javaExec);
		System.out.println("execute testcases with java " + cmd.get(0));
		String[] names = { "testFilter", "testLabels", "testHideJavaStack", "testVerbose", "testAdditional", "testSkip", "testDebug", "testDebugAbort", "testRandomSort",
				"testSuiteExtends", "testServices" };
		cmd.add("-Dtest=" + test);
		for (String name: names)
			cmd.add("-D" + name + "=" + o.getOrDefault(name, ""));
		cmd.add("-Dtemp=" + temp);
		cmd.add("-Dbasedir=" + root);
		cmd.add("-Dsrcall=" + root.toPath().resolve("core/src/main"));
		cmd.add("-Dlucee.allow.reflection=true");
		cmd.add("-DtestboxArchive=" + temp.resolve("archive/testbox.lar"));
		cmd.add("-Dexecute=true");
		cmd.add("-DindividualStorageKeys=false");
		cmd.add("-Dlucee.base.dir=" + temp.resolve("archive/base"));
		cmd.add("-Dlucee.web.dir=" + temp.resolve("archive/webroot"));
		cmd.add("-Dlucee.cli.contextRoot=" + test);
		cmd.add("-Dlucee-extensions=" + o.getOrDefault("test.extensions", ""));
		cmd.add("-Dlucee.enable.dialect=true");
		cmd.add("-Dlucee.extensions.install=true");
		cmd.add("-Dlucee.full.null.support=false");
		cmd.add("-Dlucee.cli.printExceptions=true");
		cmd.add("-Dlucee.ssl.checkserveridentity=false");
		cmd.add("-DLUCEE_BUILD_ENV=" + o.getOrDefault("LUCEE_BUILD_ENV", ""));
		cmd.add("-Dlucee.enable.bundle.download=true");
		// some test cases download jars, so that is okay, but we want to see them
		cmd.add("-Dlucee.maven.download.policy.startup=warn");
		cmd.add("-Dlucee.maven.download.policy.runtime=warn");
		if (on(o.get("testVerbose"))) cmd.add("-Dlucee.maven.download.policy.log.level=info");
		cmd.add("-Dlucee.vdirs.sharedkey=testsecret");
		if (on(o.get("UseEpsilonGC"))) {
			cmd.add("-XX:+UnlockExperimentalVMOptions");
			cmd.add("-XX:+UseEpsilonGC");
			cmd.add("-XX:+AlwaysPreTouch");
		}
		if (on(o.get("FlightRecording"))) {
			cmd.add("-XX:StartFlightRecording=disk=true,dumponexit=true,filename=" + temp.resolve("../lucee-testcases.jfr") + ",maxsize=1024m,maxage=1d,settings=profile,path-to-gc-roots=true");
			cmd.add("-XX:FlightRecorderOptions=stackdepth=128");
		}
		if (on(o.get("testDebugger"))) {
			cmd.add("-Xdebug");
			cmd.add("-Xrunjdwp:transport=dt_socket,server=y,suspend=y,address=5000");
		}
		cmd.add("-classpath");
		cmd.add(String.join(File.pathSeparator, cp));
		cmd.add(root.toPath().resolve("build/RunCfml.java").toString());
		cmd.add(root.toPath().resolve("build/tests.cfs").toString());
		// the working directory is a folder of the project like ant/ was (a path like ../temp/... that contractPath() returns has to resolve to the temp folder of the project)
		int exit = run(cmd, new File(root, "build"));
		if (exit != 0) {
			System.err.println("the test cases failed, exit code " + exit);
			System.exit(exit);
		}
	}

	/** key=value: root, temp, jar, java (optional); the classpath of this process (the project) is the classpath of the warmup test */
	private static void warmup(String[] args) throws Exception {
		java.util.Map<String, String> o = options(args);
		File root = new File(o.get("root"));
		Path temp = new File(o.get("temp")).toPath();
		Path dir = temp.resolve("warmup");
		Files.createDirectories(dir);
		System.out.println("---------- Testing LUCEE_ENABLE_WARMUP ----------");
		List<String> cp = new ArrayList<>();
		cp.add(new File(o.get("jar")).getPath());
		cp.addAll(runtimeClasspath(System.getProperty("java.class.path"), new File(o.get("jar")).getParentFile().toPath().resolve("classes").toFile()));
		List<String> cmd = new ArrayList<>();
		String javaExec = o.getOrDefault("java", "").trim();
		cmd.add(javaExec.isEmpty() ? System.getProperty("java.home") + File.separator + "bin" + File.separator + "java" : javaExec);
		cmd.add("-Dbasedir=" + root);
		cmd.add("-Dlucee.base.dir=" + dir.resolve("base"));
		cmd.add("-Dlucee.web.dir=" + dir.resolve("webroot"));
		cmd.add("-Dlucee.enable.warmup=true");
		cmd.add("-classpath");
		cmd.add(String.join(File.pathSeparator, cp));
		cmd.add(root.toPath().resolve("build/RunCfml.java").toString());
		cmd.add(root.toPath().resolve("build/warmup.cfs").toString());
		int exit = run(cmd, dir.toFile());
		if (exit != 0) {
			System.err.println("the warmup test failed, exit code " + exit);
			System.exit(exit);
		}
	}

	// MARK: variants

	private static final String[] ZERO_EXCLUDES = new String[] { "resource/context/lucee-admin.lar", "resource/context/lucee-doc.lar" };

	private static void variants(String[] args) throws Exception {
		if (args.length < 3) {
			System.err.println("usage: Build variants <the shaded jar> <target> <version>");
			System.exit(2);
		}
		File main = new File(args[0]);
		File target = new File(args[1]);
		String version = args[2];
		byte[] manifest = manifestWithoutRequireExtension(main);
		variant(main, new File(target, "lucee-light-" + version + ".jar"), manifest, new String[0]);
		variant(main, new File(target, "lucee-zero-" + version + ".jar"), manifest, ZERO_EXCLUDES);
	}

	/** the manifest without the header Require-Extension (and its continuation lines) */
	static byte[] manifestWithoutRequireExtension(File jar) throws IOException {
		try (ZipFile zip = new ZipFile(jar)) {
			ZipEntry entry = zip.getEntry("META-INF/MANIFEST.MF");
			if (entry == null) throw new IOException(jar + " has no META-INF/MANIFEST.MF");
			String text;
			try (InputStream is = zip.getInputStream(entry)) {
				text = new String(is.readAllBytes(), StandardCharsets.UTF_8);
			}
			text = text.replaceAll("Require-Extension:[^\\r\\n]*(\\r?\\n [^\\r\\n]*)*\\r?\\n", "");
			if (text.contains("Require-Extension")) throw new IOException("the manifest of the light jar still contains Require-Extension");
			return text.getBytes(StandardCharsets.UTF_8);
		}
	}

	private static void addFolders(ZipOutputStream out, java.util.Set<String> folders, String file) throws IOException {
		int index = file.indexOf('/');
		while (index != -1) {
			String folder = file.substring(0, index + 1);
			if (folders.add(folder)) {
				out.putNextEntry(new ZipEntry(folder));
				out.closeEntry();
			}
			index = file.indexOf('/', index + 1);
		}
	}

	/**
	 * the entries of the shaded jar, in the same order, without the manifest (it comes first, without Require-Extension), the folders extensions and maven and the given
	 * files, an empty extensions/.index comes last. A zip (not a jar), so the manifest stays as it is.
	 */
	private static void variant(File main, File dest, byte[] manifest, String[] excludes) throws IOException {
		Files.deleteIfExists(dest.toPath());
		try (ZipFile in = new ZipFile(main); ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(dest.toPath()))) {
			java.util.Set<String> folders = new java.util.HashSet<>();
			addFolders(out, folders, "META-INF/MANIFEST.MF");
			ZipEntry mf = new ZipEntry("META-INF/MANIFEST.MF");
			out.putNextEntry(mf);
			out.write(manifest);
			out.closeEntry();
			java.util.Enumeration<? extends ZipEntry> entries = in.entries();
			outer: while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				String name = entry.getName();
				if (name.equals("META-INF/MANIFEST.MF") || name.equals("extensions") || name.startsWith("extensions/") || name.equals("maven") || name.startsWith("maven/")) continue;
				for (String exclude: excludes)
					if (name.equals(exclude)) continue outer;
				// the folders of a file are entries of the zip as well (as the zip task of Ant does)
				if (!entry.isDirectory()) addFolders(out, folders, name);
				else if (!folders.add(name)) continue;
				ZipEntry copy = new ZipEntry(name);
				copy.setTime(entry.getTime());
				out.putNextEntry(copy);
				if (!entry.isDirectory()) {
					try (InputStream is = in.getInputStream(entry)) {
						is.transferTo(out);
					}
				}
				out.closeEntry();
			}
			addFolders(out, folders, "extensions/.index");
			out.putNextEntry(new ZipEntry("extensions/.index"));
			out.closeEntry();
		}
		System.out.println(dest);
	}

	// MARK: Require-Extension

	/** group:artifact:version[:classifier][;name=value]..., the other attributes (since, label ...) are not needed here */
	static List<Ext> readRequiredExtensions(File manifestFile) throws IOException {
		return readExtensions(manifestFile, "Require-Extension");
	}

	static List<Ext> readExtensions(File manifestFile, String header) throws IOException {
		String value;
		try (InputStream is = Files.newInputStream(manifestFile.toPath())) {
			value = new Manifest(is).getMainAttributes().getValue(header);
		}
		List<Ext> result = new ArrayList<>();
		if (value == null) return result;
		for (String line: value.split(",")) {
			line = line.trim();
			if (line.isEmpty()) continue;
			String[] parts = line.split(";");
			String[] gav = parts[0].trim().split(":");
			if (gav.length < 3) throw new IOException("the extension [" + line + "] is not a Maven definition (group:artifact:version)");
			Ext ext = new Ext();
			ext.group = gav[0].trim();
			ext.artifact = gav[1].trim();
			ext.version = gav[2].trim();
			if (gav.length > 3) ext.classifier = gav[3].trim();
			for (int i = 1; i < parts.length; i++) {
				int index = parts[i].indexOf('=');
				if (index == -1) continue;
				String name = parts[i].substring(0, index).trim();
				if (name.equals("version")) throw new IOException("the extension [" + line + "] has the attribute version, the version is the third part of the definition");
			}
			result.add(ext);
		}
		return result;
	}

	/** the version in the manifest of the extension (the name of the file in the jar comes from it) */
	static String version(File lex) throws IOException {
		try (ZipFile zip = new ZipFile(lex)) {
			ZipEntry entry = zip.getEntry("META-INF/MANIFEST.MF");
			if (entry == null) throw new IOException(lex + " has no META-INF/MANIFEST.MF");
			try (InputStream is = zip.getInputStream(entry)) {
				String version = new Manifest(is).getMainAttributes().getValue("version");
				if (version == null) throw new IOException("the manifest of " + lex + " has no version");
				version = version.trim();
				if (version.length() > 1 && version.startsWith("\"") && version.endsWith("\"")) version = version.substring(1, version.length() - 1).trim();
				return version;
			}
		}
	}

	// MARK: resolve

	private static boolean isSnapshot(String version) {
		return version.toUpperCase().contains("SNAPSHOT");
	}

	/** release: Central, then lucee-services. snapshot: the snapshot repository, Central, then lucee-services (its metadata has no entry for a classifier, then the literal url) */
	static String resolve(Ext ext, String central, String cdn, String snapshots) throws IOException {
		List<String> repos = new ArrayList<>();
		// the old cdn.lucee.org host cached the literal URL and served stale builds when a snapshot was republished, so lucee-services is only
		// the last resort for snapshots, for those that are published there only (like the OSGi extension), after the snapshot repository and Central
		if (isSnapshot(ext.version)) {
			repos.add(snapshots);
			repos.add(central);
			repos.add(cdn);
		}
		else {
			repos.add(central);
			repos.add(cdn);
		}
		StringBuilder tried = new StringBuilder();
		for (String repo: repos) {
			String url;
			if (isSnapshot(ext.version)) {
				String value = resolveSnapshotValue(repo, ext);
				if (value != null) url = base(repo, ext) + ext.artifact + "-" + value + suffix(ext) + ".lex";
				else if (repo.equals(cdn)) url = literal(repo, ext);
				else continue;
			}
			else url = literal(repo, ext);
			tried.append("\n- ").append(url);
			int status = status(url);
			if (status >= 200 && status < 300) return url;
			System.out.println("Extension not found (" + status + "): " + url);
		}
		throw new IOException("Could not find [" + ext + ".lex] in any repository. Tried:" + tried);
	}

	private static String base(String repo, Ext ext) {
		return repo + ext.group.replace('.', '/') + "/" + ext.artifact + "/" + ext.version + "/";
	}

	private static String suffix(Ext ext) {
		return ext.classifier.isEmpty() ? "" : "-" + ext.classifier;
	}

	private static String literal(String repo, Ext ext) {
		return base(repo, ext) + ext.artifact + "-" + ext.version + suffix(ext) + ".lex";
	}

	/** the entry has to match classifier AND extension lex */
	private static String resolveSnapshotValue(String repo, Ext ext) {
		try {
			String xml = fetchText(base(repo, ext) + "maven-metadata.xml");
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setNamespaceAware(false);
			Document doc = factory.newDocumentBuilder().parse(new InputSource(new java.io.StringReader(xml)));
			NodeList nodes = doc.getElementsByTagName("snapshotVersion");
			for (int i = 0; i < nodes.getLength(); i++) {
				Node node = nodes.item(i);
				String extension = childText(node, "extension");
				String classifier = childText(node, "classifier");
				String value = childText(node, "value");
				if ("lex".equals(extension) && value != null && (classifier == null ? "" : classifier).equals(ext.classifier)) return value;
			}
		}
		catch (Exception e) {
			// not found in this repository
		}
		return null;
	}

	private static String childText(Node node, String name) {
		NodeList children = node.getChildNodes();
		for (int i = 0; i < children.getLength(); i++) {
			if (name.equals(children.item(i).getNodeName())) return children.item(i).getTextContent().trim();
		}
		return null;
	}

	// MARK: download

	private static HttpURLConnection open(String url, String method) throws IOException {
		HttpURLConnection conn = (HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
		conn.setRequestMethod(method);
		conn.setConnectTimeout(10000);
		conn.setReadTimeout(60000);
		conn.setInstanceFollowRedirects(true);
		return conn;
	}

	private static int status(String url) {
		try {
			return open(url, "HEAD").getResponseCode();
		}
		catch (IOException e) {
			return -1;
		}
	}

	private static String fetchText(String url) throws IOException {
		try (InputStream is = open(url, "GET").getInputStream()) {
			return new String(is.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/** a download is tried 3 times (what the get task of Ant did), a flaky connection must not fail the build */
	static void downloadWithRetry(String url, File dest) throws IOException {
		IOException last = null;
		for (int attempt = 1; attempt <= 3; attempt++) {
			try {
				download(url, dest);
				return;
			}
			catch (IOException e) {
				last = e;
				System.out.println("download of " + url + " failed (attempt " + attempt + " of 3): " + e.getMessage());
			}
		}
		throw last;
	}

	/** into a part file of this process, checked against the .sha1 sidecar when there is one, then published with one atomic rename */
	static void download(String url, File dest) throws IOException {
		File part = new File(dest.getPath() + ".part." + PID);
		try {
			try (InputStream is = open(url, "GET").getInputStream()) {
				Files.copy(is, part.toPath(), StandardCopyOption.REPLACE_EXISTING);
			}
			if (!isCompleteArchive(part)) throw new IOException("could not download " + url + " to " + dest + ", the file is not a complete archive");
			String expected = null;
			try {
				expected = fetchText(url + ".sha1").trim();
			}
			catch (IOException e) {
				System.out.println("no .sha1 sidecar for " + url + ", skipping checksum verification");
			}
			if (expected != null && !expected.isEmpty()) {
				// a sidecar can have the file name after the hash
				expected = expected.split("\\s+")[0];
				String actual = sha1(part.toPath());
				if (!actual.equalsIgnoreCase(expected)) throw new IOException("SHA-1 mismatch for " + dest + " against " + url + ".sha1");
				System.out.println("SHA-1 verified for " + dest);
			}
			publish(part.toPath(), dest.toPath());
		}
		finally {
			Files.deleteIfExists(part.toPath());
		}
	}

	private static void publish(Path part, Path dest) throws IOException {
		try {
			Files.move(part, dest, StandardCopyOption.ATOMIC_MOVE);
		}
		catch (FileAlreadyExistsException | AccessDeniedException e) {
			// another build published it first (on Windows the rename onto a file that build still has open fails with AccessDeniedException)
			if (!Files.isRegularFile(dest) || Files.size(dest) <= 0) throw e;
		}
		catch (AtomicMoveNotSupportedException e) {
			Files.move(part, dest, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static String sha1(Path file) throws IOException {
		try (InputStream is = Files.newInputStream(file)) {
			MessageDigest md = MessageDigest.getInstance("SHA-1");
			byte[] buffer = new byte[8192];
			int len;
			while ((len = is.read(buffer)) != -1)
				md.update(buffer, 0, len);
			StringBuilder sb = new StringBuilder();
			for (byte b: md.digest())
				sb.append(String.format("%02x", b));
			return sb.toString();
		}
		catch (java.security.NoSuchAlgorithmException e) {
			throw new IOException(e);
		}
	}

	static boolean isCompleteArchive(File file) {
		if (!file.isFile() || file.length() <= 0) return false;
		try (ZipFile zip = new ZipFile(file)) {
			return zip.size() > 0;
		}
		catch (IOException e) {
			return false;
		}
	}

	// MARK: files

	private static String slash(String url) {
		return url.endsWith("/") ? url : url + "/";
	}

	private static void delete(Path dir) throws IOException {
		if (!Files.exists(dir)) return;
		try (Stream<Path> walk = Files.walk(dir)) {
			for (Path p: (Iterable<Path>) walk.sorted(Comparator.reverseOrder())::iterator)
				Files.delete(p);
		}
	}
}
