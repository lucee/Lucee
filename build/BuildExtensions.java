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

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * LDEV-7140 the extensions of the build (what the Ant targets check-*, addExtensions and copyExtensions did). The extensions are
 * defined in the header Require-Extension of the manifest of the core, the manifest is the only place for their versions.
 *
 * - cleans the temp folder of the build
 * - downloads the .lex files that are not in the cache folder yet (the cache is shared with the other worktrees of the clone, a download
 *   goes to a part file that only this process uses, is checked against the .sha1 file when there is one and gets its name with one atomic rename)
 * - copies them into [classes]/extensions (with the .index file), they are bundled into the jar
 * - copies them into the base folder of the Lucee that creates the archives
 *
 * Started as a Java source file by the exec-maven-plugin:
 * java build/BuildExtensions.java [core MANIFEST.MF] [root folder] [cache folder] [classes folder] [temp folder] [Maven Central url] [lucee-services url] [snapshot url]
 *
 * In a git worktree the default cache (root/cache) is the cache of the main worktree, so a new worktree does not download the extensions again.
 */
public class BuildExtensions {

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

	public static void main(String[] args) throws Exception {
		if (args.length < 8) {
			System.err.println("usage: BuildExtensions <core MANIFEST.MF> <root> <cache> <classes> <temp> <repo url: Maven Central> <repo url: lucee-services> <repo url: snapshots>");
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
		if (exts.isEmpty()) throw new IOException("no extension defined in the header Require-Extension of " + manifest);

		System.out.println("---------- clean " + temp + " ----------");
		delete(temp.toPath());
		cache.mkdirs();

		Path extDir = classes.toPath().resolve("extensions");
		delete(extDir);
		Files.createDirectories(extDir);
		Path available = temp.toPath().resolve("archive/base/lucee-server/context/extensions/available");
		Files.createDirectories(available);

		StringBuilder index = new StringBuilder();
		for (Ext ext: exts) {
			File lex = new File(cache, ext.cacheName());
			if (!isCompleteArchive(lex)) {
				String url = resolve(ext, central, cdn, snapshots);
				System.out.println("download " + url);
				downloadWithRetry(url, lex);
			}
			String name = "mvn_" + ext.group + "_" + ext.artifact + "_" + version(lex) + ".lex";
			Files.copy(lex.toPath(), extDir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
			index.append(name).append(';');
			Files.copy(lex.toPath(), available.resolve(ext.availableName()), StandardCopyOption.REPLACE_EXISTING);
			System.out.println("add " + extDir.resolve(name));
		}
		Files.write(extDir.resolve(".index"), index.toString().getBytes(StandardCharsets.UTF_8));
		System.out.println("---------- " + exts.size() + " extensions ----------");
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

	// MARK: Require-Extension

	/** group:artifact:version[:classifier][;name=value]..., the other attributes (since, label ...) are not needed here */
	static List<Ext> readRequiredExtensions(File manifestFile) throws IOException {
		String value;
		try (InputStream is = Files.newInputStream(manifestFile.toPath())) {
			value = new Manifest(is).getMainAttributes().getValue("Require-Extension");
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
