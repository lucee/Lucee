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
 *
 */
package lucee.commons.io.res.type.zip;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.Cleaner;
import java.lang.ref.Reference;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import lucee.commons.collection.RefMap;
import lucee.commons.collection.RefMap.ReferenceType;
import lucee.commons.digest.HashUtil;
import lucee.commons.io.IOUtil;
import lucee.commons.io.SystemUtil;
import lucee.commons.io.compress.CompressUtil;
import lucee.commons.io.log.LogUtil;
import lucee.commons.io.res.Resource;
import lucee.commons.io.res.util.ResourceUtil;
import lucee.runtime.config.ConfigServerPro;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.op.Caster;

/**
 * Reads a zip archive through its central directory. Entry content is streamed directly from the
 * archive, entries are only copied to a temporary directory when the archive is written to.
 */
final class ZipUtil {

	public static final int FORMAT_ZIP = CompressUtil.FORMAT_ZIP;

	private static final Map<String, ZipUtil> compressResources = new RefMap<>(ReferenceType.SOFT, new ConcurrentHashMap<String, Reference<ZipUtil>>());
	private static final long CHECK_TIMEOUT = 5000;
	private static final long ONE_HOUR = 60L * 60L * 1000L;
	private static final String[] EMPTY_NAMES = new String[0];
	private static final Cleaner CLEANER = Cleaner.create();

	private final Resource ffile;
	private final ZipHandle zipHandle = new ZipHandle();
	private long syn = -1;
	private Synchronizer synchronizer;
	private long lastModified = -1;
	private long lastCheck = -1;

	private int format;
	private boolean caseSensitive;
	private Resource temp;
	private Resource cacheRoot;
	private long length;
	private ZipFile zipFile;
	private Map<String, ZipNode> index;
	private boolean materialized;
	private boolean dirty;
	private String cachePrefix;

	private ZipUtil(Resource file, int format, boolean caseSensitive) throws IOException {
		this.ffile = file;
		this.format = format;
		this.caseSensitive = caseSensitive;
		CLEANER.register(this, zipHandle);
		load();
	}

	/**
	 * return zip instance matching the zipfile, singelton instance only 1 zip for one file
	 *
	 * @param zipFile
	 * @param format
	 * @param caseSensitive
	 * @return
	 * @throws IOException
	 */
	public static ZipUtil getInstance(Resource zipFile, int format, boolean caseSensitive) throws IOException {
		String key = zipFile.getAbsolutePath() + ":" + caseSensitive;
		ZipUtil compress = compressResources.get(key);
		if (compress == null) {
			synchronized (SystemUtil.createToken("compress", key)) {
				compress = compressResources.get(key);
				if (compress == null) {
					compress = new ZipUtil(zipFile, format, caseSensitive);
					compressResources.put(key, compress);
				}
			}
		}
		return compress;
	}

	private Object token() {
		return SystemUtil.createToken("compress", ffile.getAbsolutePath() + ":" + caseSensitive);
	}

	private void load() {
		long lastModified = ffile.lastModified();
		long length = ffile.length();
		if (index != null && !dirty && (Math.max(this.lastModified, lastModified) - Math.min(this.lastModified, lastModified)) <= 1000 && this.length == length
				&& (!materialized || (cacheRoot != null && cacheRoot.exists()))) {
			return;
		}
		synchronized (token()) {
			lastModified = ffile.lastModified();
			length = ffile.length();
			if (dirty) return;
			if (index != null && (Math.max(this.lastModified, lastModified) - Math.min(this.lastModified, lastModified)) <= 1000 && this.length == length
					&& (!materialized || (cacheRoot != null && cacheRoot.exists()))) {
				return;
			}

			closeZipFile();
			materialized = false;
			cacheRoot = null;
			cachePrefix = null;
			index = new HashMap<>();

			if (ffile.exists()) {
				try {
					openZipAndBuildIndex();
				}
				catch (IOException e) {
					LogUtil.log("compress", e);
					closeZipFile();
					index = new HashMap<>();
				}
			}
			// a missing archive is not created on a lookup or a read
			this.lastModified = lastModified;
			this.length = length;
		}
	}

	private void openZipAndBuildIndex() throws IOException {
		File local = toLocalFile(ffile);
		if (local == null || !local.isFile()) throw new IOException("zip archive must be a local file [" + ffile + "]");

		Charset charset = charsetForLocalZip(local);
		zipFile = new ZipFile(local, charset);
		zipHandle.open(zipFile);
		Map<String, ZipNode> nodes = new HashMap<>();
		Enumeration<? extends ZipEntry> entries = zipFile.entries();
		while (entries.hasMoreElements()) {
			ZipEntry entry = entries.nextElement();
			String path = normalizePath(entry.getName());
			if (path == null) {
				// name would not stay inside the archive tree, skip it
				continue;
			}
			if ("/".equals(path)) continue;
			boolean dir = entry.isDirectory() || entry.getName().endsWith("/") || entry.getName().endsWith("\\");
			ZipNode node = getOrCreate(nodes, path);
			node.path = path;
			if (dir) node.directory = true;
			else {
				node.file = true;
				node.entryName = entry.getName();
				node.size = entry.getSize();
			}
			if (entry.getTime() >= 0 && entry.getTime() > node.time) node.time = entry.getTime();
			ensureParents(nodes, path, node.time);
		}
		this.index = nodes;
	}

	private static File toLocalFile(Resource res) {
		if (res instanceof File) return (File) res;
		try {
			if (res.getResourceProvider() != null && !"file".equalsIgnoreCase(res.getResourceProvider().getScheme())) return null;
			return new File(res.getCanonicalPath());
		}
		catch (Exception e) {
			return null;
		}
	}

	private ZipNode getOrCreate(Map<String, ZipNode> nodes, String path) {
		String key = key(path);
		ZipNode node = nodes.get(key);
		if (node == null) {
			node = new ZipNode();
			node.path = path;
			nodes.put(key, node);
		}
		return node;
	}

	private void ensureParents(Map<String, ZipNode> nodes, String path, long time) {
		int slash = path.lastIndexOf('/');
		while (slash > 0) {
			String parentPath = path.substring(0, slash);
			String childName = path.substring(slash + 1);
			ZipNode parent = getOrCreate(nodes, parentPath);
			parent.path = parentPath;
			parent.directory = true;
			if (time > parent.time) parent.time = time;
			addChild(parent, childName);
			path = parentPath;
			slash = path.lastIndexOf('/');
		}
		if (slash == 0 && path.length() > 1) {
			// child of root is recorded on a synthetic root node
			ZipNode root = getOrCreate(nodes, "/");
			root.path = "/";
			root.directory = true;
			addChild(root, path.substring(1));
		}
	}

	private void addChild(ZipNode parent, String childName) {
		if (childName == null || childName.isEmpty()) return;
		if (parent.children == null) parent.children = new ArrayList<>();
		for (int i = 0; i < parent.children.size(); i++) {
			String existing = parent.children.get(i);
			if (caseSensitive ? existing.equals(childName) : existing.equalsIgnoreCase(childName)) return;
		}
		parent.children.add(childName);
	}

	private String key(String path) {
		return caseSensitive ? path : path.toLowerCase(Locale.ROOT);
	}

	/**
	 * Normalize an archive path to a leading-slash form with {@code .} and {@code ..} resolved. Returns
	 * null when the path would leave the archive root.
	 */
	static String normalizePath(String name) {
		if (name == null || name.isEmpty()) return "/";
		if (name.indexOf('\0') >= 0) return null;
		String raw = name.replace('\\', '/');
		boolean dirHint = raw.endsWith("/");
		StringBuilder out = new StringBuilder(raw.length() + 1);
		int len = raw.length();
		int i = 0;
		// leading slashes are treated as the archive root, not an absolute filesystem path
		while (i < len && raw.charAt(i) == '/') i++;
		// reject a windows drive at the start of the entry name
		if (i + 1 < len && raw.charAt(i + 1) == ':' && Character.isLetter(raw.charAt(i))) return null;
		out.append('/');
		int segStart = i;
		int depth = 0;
		while (i <= len) {
			if (i == len || raw.charAt(i) == '/') {
				int segLen = i - segStart;
				if (segLen == 0 || (segLen == 1 && raw.charAt(segStart) == '.')) {
					// skip empty or "."
				}
				else if (segLen == 2 && raw.charAt(segStart) == '.' && raw.charAt(segStart + 1) == '.') {
					if (depth == 0) return null;
					// pop last segment
					int cut = out.length() - 1;
					while (cut > 0 && out.charAt(cut) != '/') cut--;
					out.setLength(cut == 0 ? 1 : cut);
					depth--;
				}
				else {
					if (out.length() > 1) out.append('/');
					out.append(raw, segStart, i);
					depth++;
				}
				segStart = i + 1;
			}
			i++;
		}
		if (out.length() == 1) return "/";
		// trailing slash is not stored; directory-ness comes from the entry flag
		if (dirHint && out.length() == 1) return "/";
		return out.toString();
	}

	private void ensureFresh() {
		long current = System.currentTimeMillis();
		if (current <= lastCheck + CHECK_TIMEOUT && index != null) return;
		lastCheck = current;
		if (dirty) return;
		load();
	}

	private ZipNode find(String path) {
		ensureFresh();
		String norm = normalizePath(path);
		if (norm == null) return null;
		if (index == null) return null;
		return index.get(key(norm));
	}

	private boolean archiveExists() {
		return ffile != null && ffile.exists();
	}

	boolean entryExists(String path) {
		if (materialized) {
			Resource res = cacheResource(path, false);
			return res != null && res.exists();
		}
		String norm = normalizePath(path);
		if (norm == null) return false;
		if ("/".equals(norm)) return archiveExists();
		return find(path) != null;
	}

	boolean isDirectory(String path) {
		if (materialized) {
			Resource res = cacheResource(path, false);
			return res != null && res.isDirectory();
		}
		String norm = normalizePath(path);
		if (norm == null) return false;
		if ("/".equals(norm)) return archiveExists();
		ZipNode node = find(path);
		return node != null && node.directory;
	}

	boolean isFile(String path) {
		if (materialized) {
			Resource res = cacheResource(path, false);
			return res != null && res.isFile();
		}
		ZipNode node = find(path);
		return node != null && node.file;
	}

	boolean isReadable(String path) {
		return entryExists(path) && ffile.isReadable();
	}

	boolean isWriteable(String path) {
		if (ffile.exists()) return ffile.isWriteable();
		Resource parent = ffile.getParentResource();
		return parent != null && parent.isWriteable();
	}

	long lastModified(String path) {
		if (materialized) {
			Resource res = cacheResource(path, false);
			return res == null ? 0 : res.lastModified();
		}
		String norm = normalizePath(path);
		if (norm != null && "/".equals(norm)) return ffile.lastModified();
		ZipNode node = find(path);
		if (node == null) return 0;
		return node.time > 0 ? node.time : ffile.lastModified();
	}

	long length(String path) {
		if (materialized) {
			Resource res = cacheResource(path, false);
			return res == null ? 0 : res.length();
		}
		ZipNode node = find(path);
		if (node == null || !node.file) return 0;
		if (node.size >= 0) return node.size;
		return 0;
	}

	String[] list(String path) {
		if (materialized) {
			Resource res = cacheResource(path, false);
			return res == null ? null : res.list();
		}
		String norm = normalizePath(path);
		if (norm == null) return null;
		if ("/".equals(norm)) {
			if (!archiveExists()) return null;
			ZipNode root = index == null ? null : index.get(key("/"));
			if (root == null || root.children == null) return EMPTY_NAMES;
			return root.children.toArray(new String[root.children.size()]);
		}
		ZipNode node = find(path);
		if (node == null || !node.directory) return null;
		if (node.children == null) return EMPTY_NAMES;
		return node.children.toArray(new String[node.children.size()]);
	}

	InputStream getInputStream(String path) throws IOException {
		ensureFresh();
		if (materialized) {
			Resource res = cacheResource(path, true);
			return res.getInputStream();
		}
		ZipNode node = find(path);
		if (node == null || !node.file) throw new IOException("resource [" + path + "] does not exist or is not a file");
		if (node.entryName == null) throw new IOException("can't read entry [" + path + "]");
		// stream the entry directly from the archive, nothing is copied to the temp directory
		InputStream is = zipHandle.getInputStream(node.entryName);
		if (is == null) throw new IOException("can't read entry [" + path + "]");
		return is;
	}

	private Resource lazyExtract(ZipNode node) throws IOException {
		if (node == null || !node.file || node.entryName == null) return null;
		synchronized (token()) {
			ensureCacheRoot();
			Resource target = resolveInCache(node.path);
			if (target.exists() && target.isFile()) return target;
			if (zipFile == null) return null;
			ZipEntry entry = zipFile.getEntry(node.entryName);
			if (entry == null) return null;
			Resource parent = target.getParentResource();
			if (parent != null && !parent.exists()) parent.mkdirs();
			InputStream in = null;
			try {
				in = zipFile.getInputStream(entry);
				IOUtil.copy(in, target, false);
			}
			finally {
				IOUtil.close(in);
			}
			if (node.time > 0) target.setLastModified(node.time);
			return target;
		}
	}

	OutputStream getOutputStream(String path, boolean append) throws IOException {
		ensureWritable();
		Resource res = cacheResource(path, true);
		Resource parent = res.getParentResource();
		if (parent != null && !parent.exists()) parent.mkdirs();
		return res.getOutputStream(append);
	}

	void createDirectory(String path, boolean createParentWhenNotExists) throws IOException {
		ensureWritable();
		Resource res = cacheResource(path, true);
		res.createDirectory(createParentWhenNotExists);
		dirty = true;
	}

	void createFile(String path, boolean createParentWhenNotExists) throws IOException {
		ensureWritable();
		Resource res = cacheResource(path, true);
		res.createFile(createParentWhenNotExists);
		dirty = true;
	}

	void remove(String path, boolean force) throws IOException {
		ensureWritable();
		Resource res = cacheResource(path, true);
		res.remove(force);
		dirty = true;
	}

	boolean setLastModified(String path, long time) {
		try {
			ensureWritable();
		}
		catch (IOException e) {
			return false;
		}
		Resource res = cacheResource(path, false);
		if (res == null) return false;
		boolean ok = res.setLastModified(time);
		if (ok) dirty = true;
		return ok;
	}

	int getMode(String path) {
		if (materialized) {
			Resource res = cacheResource(path, false);
			return res == null ? 0 : res.getMode();
		}
		Resource cached = peekCache(path);
		if (cached != null && cached.exists()) return cached.getMode();
		return 0;
	}

	void setMode(String path, int mode) throws IOException {
		ensureWritable();
		Resource res = cacheResource(path, true);
		res.setMode(mode);
		dirty = true;
	}

	boolean setReadable(String path, boolean value) {
		try {
			ensureWritable();
		}
		catch (IOException e) {
			return false;
		}
		Resource res = cacheResource(path, false);
		if (res == null) return false;
		boolean ok = res.setReadable(value);
		if (ok) dirty = true;
		return ok;
	}

	boolean setWritable(String path, boolean value) {
		try {
			ensureWritable();
		}
		catch (IOException e) {
			return false;
		}
		Resource res = cacheResource(path, false);
		if (res == null) return false;
		boolean ok = res.setWritable(value);
		if (ok) dirty = true;
		return ok;
	}

	private void ensureWritable() throws IOException {
		synchronized (token()) {
			ensureFresh();
			if (materialized && cacheRoot != null && cacheRoot.exists()) return;
			materialize();
		}
	}

	private void materialize() throws IOException {
		ensureCacheRoot();
		if (index != null && zipFile != null) {
			List<ZipNode> files = new ArrayList<>();
			for (ZipNode node: index.values()) {
				if (node.directory) {
					try {
						Resource dir = resolveInCache(node.path);
						if (dir != null && !dir.exists()) dir.mkdirs();
					}
					catch (IOException e) {
						LogUtil.warn("compress", e);
					}
				}
				else if (node.file) files.add(node);
			}
			for (ZipNode node: files) {
				try {
					lazyExtract(node);
				}
				catch (IOException e) {
					LogUtil.warn("compress", e);
				}
			}
		}
		closeZipFile();
		materialized = true;
		dirty = true;
	}

	private void ensureCacheRoot() throws IOException {
		if (cacheRoot != null && cacheRoot.exists()) {
			if (cachePrefix == null) cachePrefix = cacheDirPrefix(cacheRoot);
			return;
		}
		if (temp == null) {
			String cid = "";
			ConfigServerPro cs = ThreadLocalPageContext.getConfigServer();
			if (cs != null) {
				cid = cs.getIdentification().getId();
				temp = cs.getTempDirectory();
			}
			if (temp == null) temp = SystemUtil.getProcessTempDirectory();

			temp = temp.getRealResource("compress");
			String key = ffile.getAbsolutePath() + ":" + caseSensitive;
			temp = temp.getRealResource(HashUtil.create64BitHashAsString(cid + "-" + key, Character.MAX_RADIX));
			if (!temp.exists()) temp.mkdirs();
		}

		long lm = ffile.lastModified();
		String name = HashUtil.create64BitHashAsString(Caster.toString(lm / 1000L) + ":" + Caster.toString(ffile.length()), Character.MAX_RADIX);
		Resource[] old = temp.listResources();
		cacheRoot = temp.getRealResource(name);
		if (!cacheRoot.exists()) cacheRoot.mkdirs();
		cachePrefix = cacheDirPrefix(cacheRoot);

		if (old != null) {
			long olderThan = System.currentTimeMillis() + ONE_HOUR;
			for (Resource r: old) {
				if (r.equals(cacheRoot)) continue;
				ResourceUtil.deleteFileOlderThan(r, olderThan, null);
			}
		}
	}

	private Resource resolveInCache(String path) throws IOException {
		ensureCacheRoot();
		String norm = normalizePath(path);
		if (norm == null) throw new IOException("invalid archive path [" + path + "]");
		if ("/".equals(norm)) {
			if (!isInsideCache(cacheRoot)) throw new IOException("invalid extract cache for [" + ffile + "]");
			return cacheRoot;
		}
		String rel = norm.startsWith("/") ? norm.substring(1) : norm;
		return resolveCacheEntry(cacheRoot, cachePrefix, rel);
	}

	private boolean isInsideCache(Resource candidate) {
		try {
			if (cachePrefix == null) cachePrefix = cacheDirPrefix(cacheRoot);
			String canon = candidate.getCanonicalPath();
			return canon != null && (canon.equals(cachePrefix.substring(0, cachePrefix.length() - 1)) || canon.startsWith(cachePrefix));
		}
		catch (IOException e) {
			return false;
		}
	}

	private Resource cacheResource(String path, boolean createParents) {
		try {
			Resource res = resolveInCache(path);
			if (createParents) {
				Resource parent = res.getParentResource();
				if (parent != null && !parent.exists()) parent.mkdirs();
			}
			return res;
		}
		catch (IOException e) {
			LogUtil.warn("compress", e);
			return null;
		}
	}

	private Resource peekCache(String path) {
		if (cacheRoot == null || !cacheRoot.exists()) return null;
		try {
			return resolveInCache(path);
		}
		catch (IOException e) {
			return null;
		}
	}

	public Resource getRamProviderResource(String path) {
		ensureFresh();
		if (!materialized) {
			try {
				ensureWritable();
			}
			catch (IOException e) {
				LogUtil.warn("compress", e);
			}
		}
		Resource res = cacheResource(path, false);
		return res != null ? res : cacheRoot;
	}

	/**
	 * @return the zipFile
	 */
	public Resource getCompressFile() {
		return ffile;
	}

	public synchronized void synchronize(boolean async) {
		dirty = true;
		if (!async) {
			doSynchronize();
			return;
		}
		syn = System.currentTimeMillis();
		if (synchronizer == null || !synchronizer.isRunning()) {
			synchronizer = new Synchronizer(this, 100);
			synchronizer.start();
		}
	}

	private void doSynchronize() {
		synchronized (token()) {
			try {
				if (!materialized) materialize();
				Resource[] children = cacheRoot == null ? null : cacheRoot.listResources();
				if (children == null) children = new Resource[0];
				closeZipFile();
				CompressUtil.compress(format, children, ffile, 777);
				this.lastModified = ffile.lastModified();
				this.length = ffile.length();
				dirty = false;
				// reopen the rewritten archive for later reads
				try {
					openZipAndBuildIndex();
				}
				catch (IOException e) {
					LogUtil.log("compress", e);
				}
			}
			catch (IOException e) {
				LogUtil.warn("compress", e);
			}
		}
	}

	private void closeZipFile() {
		zipHandle.close();
		zipFile = null;
	}

	/**
	 * holds the open ZipFile of the archive. A ZipFile that is replaced or released stays open until
	 * all streams that are still reading from it are closed.
	 */
	private static final class ZipHandle implements Runnable {
		private Shared current;

		synchronized void open(ZipFile zf) {
			if (current != null) current.release();
			current = new Shared(zf);
		}

		InputStream getInputStream(String entryName) throws IOException {
			Shared sh;
			synchronized (this) {
				sh = current;
				if (sh == null) return null;
				if (!sh.acquire()) return null;
			}
			try {
				ZipEntry entry = sh.zf.getEntry(entryName);
				if (entry == null) {
					sh.done();
					return null;
				}
				return new EntryInputStream(sh.zf.getInputStream(entry), sh);
			}
			catch (IOException | RuntimeException e) {
				sh.done();
				throw e;
			}
		}

		@Override
		public void run() {
			close();
		}

		synchronized void close() {
			if (current != null) current.release();
			current = null;
		}
	}

	private static final class Shared {
		private final ZipFile zf;
		private int readers;
		private boolean released;

		Shared(ZipFile zf) {
			this.zf = zf;
		}

		synchronized boolean acquire() {
			if (released) return false;
			readers++;
			return true;
		}

		synchronized void done() {
			readers--;
			if (released && readers <= 0) lucee.commons.io.compress.ZipUtil.close(zf);
		}

		synchronized void release() {
			if (released) return;
			released = true;
			if (readers <= 0) lucee.commons.io.compress.ZipUtil.close(zf);
		}
	}

	private static final class EntryInputStream extends java.io.FilterInputStream {
		private final Shared shared;
		private boolean closed;

		EntryInputStream(InputStream in, Shared shared) {
			super(in);
			this.shared = shared;
		}

		@Override
		public void close() throws IOException {
			if (closed) return;
			closed = true;
			try {
				super.close();
			}
			finally {
				shared.done();
			}
		}
	}

	class Synchronizer extends Thread {
		private ZipUtil zip;
		private int interval;
		private boolean running = true;

		public Synchronizer(ZipUtil zip, int interval) {
			this.zip = zip;
			this.interval = interval;
		}

		@Override
		public void run() {
			runZip(ffile);
		}

		private void runZip(Resource res) {
			ZipOutputStream zos = null;
			try {
				// wait for sync
				while (true) {
					SystemUtil.sleep(interval);
					if (zip.syn + interval <= System.currentTimeMillis()) break;
				}
				synchronized (token()) {
					if (!materialized) materialize();
					closeZipFile();
					zos = new ZipOutputStream(res.getOutputStream());
					CompressUtil.compressZip(cacheRoot.listResources(), zos, null);
					zip.lastModified = ffile.lastModified();
					zip.length = ffile.length();
					zip.dirty = false;
					try {
						zip.openZipAndBuildIndex();
					}
					catch (IOException e) {
						LogUtil.log("compress", e);
					}
				}
			}
			catch (IOException e) {
				LogUtil.warn("compress", e);
			}
			finally {
				IOUtil.closeEL(zos);
				running = false;
			}
		}

		public boolean isRunning() {
			return running;
		}
	}



	private static java.nio.charset.Charset charsetForLocalZip(File zip) {
		if (zip == null || !zip.isFile()) return java.nio.charset.StandardCharsets.UTF_8;
		java.util.zip.ZipFile probe = null;
		try {
			probe = new java.util.zip.ZipFile(zip, java.nio.charset.StandardCharsets.UTF_8);
			java.util.Enumeration<? extends java.util.zip.ZipEntry> en = probe.entries();
			while (en.hasMoreElements()) {
				en.nextElement();
			}
			return java.nio.charset.StandardCharsets.UTF_8;
		}
		catch (Exception e) {
			return java.nio.charset.StandardCharsets.ISO_8859_1;
		}
		finally {
			lucee.commons.io.compress.ZipUtil.close(probe);
		}
	}

	private static String cacheDirPrefix(Resource dir) throws IOException {
		if (dir == null) throw new IOException("extract cache directory is required");
		String path = dir.getCanonicalPath();
		if (path == null || path.isEmpty()) throw new IOException("invalid extract cache directory");
		char last = path.charAt(path.length() - 1);
		if (last == '/' || last == '\\') return path;
		char sep = (path.indexOf('\\') >= 0 && path.indexOf('/') < 0) ? '\\' : '/';
		return path + sep;
	}

	private static Resource resolveCacheEntry(Resource dir, String prefix, String rel) throws IOException {
		if (rel == null || rel.isEmpty() || rel.indexOf('\0') != -1) {
			throw new IOException("invalid archive path [" + rel + "]");
		}
		String name = rel.replace('\\', '/');
		if (name.startsWith("/") || (name.length() >= 2 && name.charAt(1) == ':' && Character.isLetter(name.charAt(0)))) {
			throw new IOException("archive entry [" + rel + "] is outside the extract cache");
		}
		Resource target = dir.getRealResource(name);
		String canon = target.getCanonicalPath();
		if (canon == null || prefix == null) throw new IOException("invalid extract cache path");
		String dirCanon = prefix;
		char last = dirCanon.charAt(dirCanon.length() - 1);
		if (last == '/' || last == '\\') dirCanon = dirCanon.substring(0, dirCanon.length() - 1);
		if (!(canon.equals(dirCanon) || canon.startsWith(prefix))) {
			throw new IOException("archive entry [" + rel + "] is outside the extract cache");
		}
		return target;
	}

	private static final class ZipNode {
		private String path;
		private String entryName;
		private boolean directory;
		private boolean file;
		private long size = -1;
		private long time;
		private List<String> children;
	}
}
