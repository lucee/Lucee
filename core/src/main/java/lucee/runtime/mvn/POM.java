package lucee.runtime.mvn;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.xml.sax.SAXException;

import lucee.commons.digest.HashUtil;
import lucee.commons.io.SystemUtil;
import lucee.commons.io.log.Log;
import lucee.commons.io.res.Resource;
import lucee.commons.lang.StringUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.Pair;
import lucee.commons.lang.SerializableObject;
import lucee.commons.net.http.HTTPEngine;
import lucee.commons.tree.TreeNode;
import lucee.runtime.config.maven.MavenUpdateProvider;
import lucee.runtime.config.maven.MavenUpdateProvider.Repository;
import lucee.loader.util.VersionImpl;
import lucee.runtime.config.maven.Version;
import lucee.runtime.mvn.POMReader.Dependency;
import lucee.runtime.op.Caster;
import lucee.runtime.thread.ThreadUtil;

public final class POM {

	public static final int CONNECTION_TIMEOUT = 5000;
	public static final int READ_TIMEOUT_HEAD = 5000;
	public static final int READ_TIMEOUT_GET = 5000;

	public static final int SCOPE_COMPILE = 1;
	public static final int SCOPE_TEST = 2;
	public static final int SCOPE_PROVIDED = 4;
	public static final int SCOPE_RUNTIME = 8;
	public static final int SCOPE_SYSTEM = 16;
	public static final int SCOPE_IMPORT = 32;

	public static final int SCOPE_NONE = 0;
	public static final int SCOPE_NOT_TEST = SCOPE_COMPILE + SCOPE_PROVIDED + SCOPE_RUNTIME + SCOPE_SYSTEM + SCOPE_IMPORT;
	public static final int SCOPE_ALL = SCOPE_NOT_TEST + SCOPE_TEST;
	public static final int SCOPES_FOR_RUNTIME = SCOPE_COMPILE + SCOPE_RUNTIME;
	public static final int SCOPES_FOR_MANAGEMENT = SCOPE_ALL;

	private Resource localDirectory;
	private final String groupId;
	private final String artifactId;
	private final String version;
	private final String classifier;
	private final String extension;
	private final String scope;
	private final String optional;
	private final int dependencyScope;
	private final int dependencyScopeManagement;
	private final boolean transitive;
	private final List<String> exclusions;

	private List<POM> dependencies;
	private List<POM> dependencyManagement;
	private Collection<Repository> initRepositories;
	private Collection<Repository> childRepositories;

	private Map<String, String> properties;
	private POM parent;
	private boolean isInit = false;
	private boolean isInitParent = false;
	private boolean isInitRepositories = false;
	private boolean isInitProperties = false;
	private boolean isInitDependencies = false;
	private boolean isInitDependencyManagement = false;
	private boolean isInitXML = false;
	public static final Map<String, POM> cache = new ConcurrentHashMap<>();

	private String packaging;
	private String name;
	private String description;
	private String url;
	private Object token = new SerializableObject();
	private POMReader reader;
	private Log log;
	private String artifactExtension;
	private String hash;
	private final String checksum;
	private boolean custom;
	private boolean artifactDownloaded;

	public static POM getInstance(Resource localDirectory, String groupId, String artifactId, String version, Log log) {
		return getInstance(localDirectory, null, groupId, artifactId, version, null, null, null, SCOPES_FOR_RUNTIME, SCOPES_FOR_MANAGEMENT, true, log);
	}

	public static POM getInstance(Resource localDirectory, String groupId, String artifactId, String version, String classifier, int dependencyScope, Log log) {
		return getInstance(localDirectory, groupId, artifactId, version, classifier, null, dependencyScope, log);
	}

	/**
	 * @param extension overrides the artifact extension that is otherwise taken from the packaging of
	 *            the POM, null for default
	 */
	public static POM getInstance(Resource localDirectory, String groupId, String artifactId, String version, String classifier, String extension, int dependencyScope, Log log) {
		return getInstance(localDirectory, null, groupId, artifactId, version, classifier, extension, null, null, null, dependencyScope, SCOPES_FOR_MANAGEMENT, true, log);
	}

	public static POM getInstance(Resource localDirectory, String groupId, String artifactId, String version, int dependencyScope, Log log) {
		return getInstance(localDirectory, null, groupId, artifactId, version, null, null, null, dependencyScope, SCOPES_FOR_MANAGEMENT, true, log);
	}

	static POM getInstance(Resource localDirectory, Collection<Repository> repositories, String groupId, String artifactId, String version, String scope, String optional,
			String checksum, int dependencyScope, int dependencyScopeManagement, Log log) {
		return getInstance(localDirectory, repositories, groupId, artifactId, version, scope, optional, checksum, dependencyScope, dependencyScopeManagement, true, log);
	}

	static POM getInstance(Resource localDirectory, Collection<Repository> repositories, String groupId, String artifactId, String version, String scope, String optional,
			String checksum, int dependencyScope, int dependencyScopeManagement, boolean triggeerLoad, Log log) {
		return getInstance(localDirectory, repositories, groupId, artifactId, version, null, null, scope, optional, checksum, dependencyScope, dependencyScopeManagement,
				triggeerLoad, log);
	}

	static POM getInstance(Resource localDirectory, Collection<Repository> repositories, String groupId, String artifactId, String version, String classifier, String extension,
			String scope, String optional, String checksum, int dependencyScope, int dependencyScopeManagement, boolean triggeerLoad, Log log) {
		return getInstance(localDirectory, repositories, groupId, artifactId, version, classifier, extension, scope, optional, checksum, dependencyScope, dependencyScopeManagement,
				true, null, triggeerLoad, log);
	}

	/**
	 * @param transitive false to resolve only this artifact and none of the artifacts it depends on
	 * @param exclusions groupId:artifactId patterns (* is a wildcard) of artifacts that are skipped when
	 *            resolving the dependencies, null for none. They are applied to the whole dependency
	 *            tree below this POM.
	 */
	public static POM getInstance(Resource localDirectory, String groupId, String artifactId, String version, String classifier, String extension, int dependencyScope,
			boolean transitive, Collection<String> exclusions, Log log) {
		return getInstance(localDirectory, null, groupId, artifactId, version, classifier, extension, null, null, null, dependencyScope, SCOPES_FOR_MANAGEMENT, transitive,
				exclusions, true, log);
	}

	static POM getInstance(Resource localDirectory, Collection<Repository> repositories, String groupId, String artifactId, String version, String classifier, String extension,
			String scope, String optional, String checksum, int dependencyScope, int dependencyScopeManagement, boolean transitive, Collection<String> exclusions,
			boolean triggeerLoad, Log log) {
		MavenUtil.validateCoordinates(groupId, artifactId, version);
		MavenUtil.validateCoordinate("classifier", classifier, false);
		MavenUtil.validateCoordinate("extension", extension, false);
		triggeerLoad = false;
		final List<String> excl = MavenUtil.toExclusions(exclusions);
		String id = toId(localDirectory, groupId, artifactId, version, classifier, extension, scope, optional, dependencyScope, dependencyScopeManagement, transitive, excl);
		final boolean load = triggeerLoad;
		return cache.computeIfAbsent(id, k -> new POM(localDirectory, repositories, groupId, artifactId, version, classifier, extension, scope, optional, checksum, dependencyScope,
				dependencyScopeManagement, transitive, excl, load, log));
	}

	private static String toId(Resource localDirectory, String groupId, String artifactId, String version, String classifier, String extension, String scope, String optional,
			int dependencyScope, int dependencyScopeManagement, boolean transitive, List<String> exclusions) {
		return localDirectory + ":" + groupId + ":" + artifactId + ":" + version + (StringUtil.isEmpty(classifier, true) ? "" : ":" + classifier.trim())
				+ (StringUtil.isEmpty(extension, true) ? "" : "@" + extension.trim()) + ":" + scope + ":" + optional + ":" + dependencyScope + ":" + dependencyScopeManagement
				+ optionsId(transitive, exclusions);
	}

	private static String optionsId(boolean transitive, List<String> exclusions) {
		String id = transitive ? "" : "#nontransitive";
		if (!exclusions.isEmpty()) id += "#exclusions=" + String.join(",", exclusions);
		return id;
	}

	private POM(Resource localDirectory, Collection<Repository> repositories, String groupId, String artifactId, String version, String classifier, String extension, String scope,
			String optional, String checksum, int dependencyScope, int dependencyScopeManagement, boolean transitive, List<String> exclusions, boolean triggeerLoad, Log list) {

		if (groupId == null) throw new IllegalArgumentException("groupId cannot be null");
		if (artifactId == null) throw new IllegalArgumentException("artifactId cannot be null");

		// treat a blank version the same as null, so the latest release is resolved below
		if (version != null && version.trim().isEmpty()) version = null;

		if (repositories == null) {
			// only include snapshot repos when we actually need a snapshot
			boolean needsSnapshots = version != null && version.toUpperCase().contains("SNAPSHOT");
			this.initRepositories = needsSnapshots ? MavenUpdateProvider.getRepositories(null)
					: MavenUpdateProvider.getReleaseRepositories(null);
		}
		else this.initRepositories = repositories;

		// LDEV-6612 no version: prefer the highest version already in the local maven directory (for
		// example deployed by an installed extension) before asking the remote repositories
		if (version == null && localDirectory != null) version = latestLocalVersion(localDirectory, groupId, artifactId);

		if (version == null) {
			try {
				Version v = MavenUpdateProvider.last(initRepositories, groupId, artifactId, MavenUpdateProvider.TYPE_RELEASE);
				version = v.toString();
			}
			catch (Exception e) {
				IllegalArgumentException iae = new IllegalArgumentException(
						"version cannot be null for [" + groupId + ":" + artifactId + "] " + "and fetching the latest release version also failed: " + e.getMessage());
				ExceptionUtil.initCauseEL(iae, e);
				throw iae;
			}
		}

		this.localDirectory = localDirectory;
		this.checksum = checksum;
		this.groupId = groupId.trim();
		this.artifactId = artifactId.trim();
		this.version = version == null ? null : version.trim();
		this.classifier = StringUtil.isEmpty(classifier, true) ? null : classifier.trim();
		this.extension = StringUtil.isEmpty(extension, true) ? null : extension.trim().toLowerCase();
		this.scope = scope == null ? null : scope.trim();
		this.optional = optional == null ? null : optional.trim();
		this.dependencyScopeManagement = dependencyScopeManagement;
		this.dependencyScope = dependencyScope;
		this.transitive = transitive;
		this.exclusions = exclusions;
		this.log = log;
		if (triggeerLoad) initXMLAsync();

	}

	public void initXMLAsync() {
		// LDEV-6715: the download uses the proxy of the request that created the POM
		ThreadUtil.getThread(HTTPEngine.withRequestProxy(() -> {
			synchronized (token) {
				try {
					initXML();
				}
				catch (IOException e) {}
			}
		}), true).start();
	}

	void initXML() throws IOException {
		if (!isInitXML) {
			synchronized (token) {
				if (!isInitXML) {
					MavenUtil.download(this, initRepositories, "pom", log);
					try {
						reader = POMReader.getInstance(getPath());
					}
					catch (SAXException e) {
						IOException cause = ExceptionUtil.toIOException(e);
						IOException ioe = new IOException("failed to load pom file [" + toString() + "]");
						ExceptionUtil.initCauseEL(ioe, cause);
						throw ioe;
					}
					this.packaging = reader.getPackaging();
					custom = true;
					this.artifactExtension = this.packaging;
					if (artifactExtension == null || "bundle".equalsIgnoreCase(artifactExtension)) {
						custom = false;
						this.artifactExtension = "jar";
					}
					if (extension != null) {
						this.artifactExtension = extension;
						custom = false;
					}

					this.name = reader.getName();
					this.description = reader.getDescription();
					this.url = reader.getURL();
					this.isInitXML = true;
				}
			}
		}
	}

	private void initParent() throws IOException {
		if (!isInitParent) {
			synchronized (token) {
				if (!isInitParent) {
					if (log != null) log.debug("maven", "int parent for " + this);
					initXML();

					Dependency p = reader.getParent();
					if (p != null) {
						// chicken egg, because there is no parent yet, this cannot use properties from parent
						this.parent = MavenUtil.toPOM(this.localDirectory, initRepositories, p, reader.getProperties(), dependencyScope, dependencyScopeManagement, exclusions, log);
						// parent.init();
					}
					isInitParent = true;
				}
			}
		}
	}

	private void initProperties() throws IOException {
		if (!isInitProperties) {
			synchronized (token) {
				if (!isInitProperties) {
					initParent();
					if (log != null) log.debug("maven", "int properties for " + this);
					properties = MavenUtil.getProperties(reader.getProperties(), parent);
					isInitProperties = true;
				}
			}
		}
	}

	private void initRepositories() throws IOException {
		if (!isInitRepositories) {
			synchronized (token) {
				if (!isInitRepositories) {
					if (log != null) log.debug("maven", "int repositories for " + this);
					initProperties();
					childRepositories = MavenUtil.getRepositories(reader.getRepositories(), this, parent, properties, initRepositories);
					isInitRepositories = true;
				}
			}
		}
	}

	/**
	 * the reader is set by initXML(), which either sets it or throws an exception, so it must never be
	 * null at this point. If it is, fail with a clear message instead of a NullPointerException.
	 */
	private void checkReader() throws IOException {
		if (reader == null) {
			throw new IOException("failed to load the pom file for [" + toString() + "], the pom reader is not available");
		}
	}

	private void initDependencies() throws IOException {
		if (!isInitDependencies) {
			synchronized (token) {
				if (!isInitDependencies) {
					if (log != null) log.debug("maven", "int dependencies for " + this);

					initProperties();
					checkReader();
					if (dependencyScope > 0) {
						dependencies = transitive ? MavenUtil.getDependencies(reader.getDependencies(), this, parent, properties, localDirectory, false, log) : new ArrayList<>();
					}
					isInitDependencies = true;
				}
			}
		}
	}

	private void initDependencyManagement() throws IOException {
		if (!isInitDependencyManagement) {
			synchronized (token) {
				if (!isInitDependencyManagement) {
					if (log != null) log.debug("maven", "init dependency management for " + this);

					initProperties();
					checkReader();

					if (dependencyScopeManagement > 0)
						dependencyManagement = MavenUtil.getDependencyManagement(reader.getDependencyManagements(), this, parent, properties, localDirectory, log);
					isInitDependencyManagement = true;
				}
			}
		}
	}

	/*
	 * private void init() throws IOException { if (!isInit) { synchronized
	 * (SystemUtil.createToken("POM", groupId + ":" + artifactId + ":" + version)) { if (!isInit) { if
	 * (log != null) log.debug("maven", "int for " + this); initProperties(); initRepositories();
	 * initDependencyManagement(); initDependencies(); isInit = true; } } } }
	 */

	public String getGroupId() {
		return groupId;
	}

	public String getArtifactId() {
		return artifactId;
	}

	public String getVersion() {
		return version;
	}

	/**
	 * @return the classifier of the artifact or null; the POM itself never has a classifier
	 */
	public String getClassifier() {
		return classifier;
	}

	public String getPackaging() throws IOException {
		initXML();
		return this.packaging == null ? "jar" : this.packaging;
	}

	public String getName() throws IOException {
		initXML();
		return this.name;
	}

	public String getDescription() throws IOException {
		initXML();
		return this.description;
	}

	public String getURL() throws IOException {
		initXML();
		return this.url;
	}

	public int getDependencyScopeManagement() {
		return dependencyScopeManagement;
	}

	public int getDependencyScope() {
		return dependencyScope;
	}

	public String getScopeAsString() {
		return scope;
	}

	public int getScope() {
		return MavenUtil.toScope(getScopeAsString(), SCOPE_COMPILE);
	}

	public String getOptionalAsString() {
		return optional;
	}

	public boolean getOptional() {
		return Boolean.TRUE.equals(Caster.toBoolean(optional, null));
	}

	public Resource getPath() {
		return local(localDirectory, "pom");
	}

	private StringBuilder _hash(StringBuilder sb) throws IOException {
		List<POM> deps = getDependencies();
		if (deps != null) {
			for (POM p: deps) {
				p._hash(sb);
			}
		}
		sb.append(groupId).append(';').append(artifactId).append(';').append(version);
		return sb;
	}

	public String hash() throws IOException {
		if (hash == null) {
			synchronized (groupId) {
				if (hash == null) {
					hash = HashUtil.create64BitHashAsString(_hash(new StringBuilder()));
				}
			}
		}
		return hash;
	}

	public void downloadArtifact() throws IOException {
		synchronized (SystemUtil.createToken("downloadArtifact", id())) {
			if (!artifactDownloaded) {
				if (this.artifactExtension != null && !"pom".equalsIgnoreCase(this.artifactExtension)) {
					try {
						MavenUtil.download(this, initRepositories, artifactExtension, log);
					}
					catch (IOException ioe) {
						if (!custom) throw ioe;
					}
				}
				artifactDownloaded = true;
			}
		}
	}

	public Resource getArtifact() throws IOException {
		initXML();
		if (!artifactDownloaded) {
			downloadArtifact();
		}
		if (artifactExtension == null) return null;
		return local(localDirectory, artifactExtension);
	}

	public Resource getArtifact(String ext) throws IOException {
		if (ext == null || ext.equalsIgnoreCase(artifactExtension)) {
			return getArtifact();
		}
		initXML();
		return MavenUtil.download(this, initRepositories, ext, log);
	}

	public boolean isInit() {
		return isInit;
	}

	public POM getParent() throws IOException {
		initParent();
		return parent;
	}

	public Map<String, String> getProperties() throws IOException {
		initProperties();
		return properties;
	}

	public List<POM> getDependencies() throws IOException {
		initDependencies();
		return dependencies;
	}

	public List<POM> getDependencyManagement() throws IOException {
		initDependencyManagement();
		return dependencyManagement;
	}

	public Collection<Repository> getRepositories() throws IOException {
		initRepositories();
		return childRepositories;
	}

	public Resource getLocalDirectory() {
		return localDirectory;
	}

	public boolean isTransitive() {
		return transitive;
	}

	/**
	 * @return groupId:artifactId patterns of the artifacts that are skipped when resolving the
	 *         dependencies
	 */
	public List<String> getExclusions() {
		return exclusions;
	}

	/**
	 * the id extended with the options that change the resolved dependencies, the same as id() for a POM
	 * that resolves everything
	 */
	public String idWithOptions() {
		return id() + optionsId(transitive, exclusions);
	}

	public String id() {
		String id = classifier == null ? groupId + ":" + artifactId + ":" + version : groupId + ":" + artifactId + ":" + version + ":" + classifier;
		return extension == null ? id : id + "@" + extension;
	}

	public boolean isOptional() {
		return Boolean.TRUE.equals(Caster.toBoolean(optional, null));
	}

	Resource local(String extension) {
		return local(localDirectory, extension);
	}

	Resource local(Resource dir, String extension) {
		return local(dir, groupId, artifactId, version, "pom".equalsIgnoreCase(extension) ? null : classifier, extension);
	}

	public static Resource local(Resource dir, String groupId, String artifactId, String version, String extension) {
		return local(dir, groupId, artifactId, version, null, extension);
	}

	public static Resource local(Resource dir, String groupId, String artifactId, String version, String classifier, String extension) {
		MavenUtil.validateCoordinates(groupId, artifactId, version);
		Resource parent = localDir(dir, groupId, artifactId, version);
		if (!parent.isDirectory()) parent.mkdirs();
		return parent.getRealResource(toFileName(artifactId, version, classifier, extension));
	}

	/**
	 * artifactId-version[-classifier].extension
	 */
	public static String toFileName(String artifactId, String version, String classifier, String extension) {
		MavenUtil.validateCoordinate("artifactId", artifactId, false);
		MavenUtil.validateCoordinate("version", version, false);
		MavenUtil.validateCoordinate("classifier", classifier, false);
		MavenUtil.validateCoordinate("extension", extension, false);
		return artifactId + "-" + version + (StringUtil.isEmpty(classifier, true) ? "" : "-" + classifier.trim()) + "." + extension;
	}

	/**
	 * path of the artifact relative to the repository root, the POM never has a classifier
	 */
	public String toScriptName(String extension) {
		MavenUtil.validateCoordinates(groupId, artifactId, version);
		return groupId.replace('.', '/') + "/" + artifactId + "/" + version + "/"
				+ toFileName(artifactId, version, "pom".equalsIgnoreCase(extension) ? null : classifier, extension);
	}

	/** Pure path resolution for the {@code {mvnDir}/{group}/{artifact}/{version}/} directory. No side effects. */
	public static Resource localDir(Resource dir, String groupId, String artifactId, String version) {
		MavenUtil.validateCoordinates(groupId, artifactId, version);
		return dir.getRealResource(groupId.replace('.', '/') + "/" + artifactId + "/" + version + "/");
	}

	/**
	 * highest version of the artifact available in the local maven directory (a version directory that
	 * contains the jar or the pom), null if there is none
	 */
	static String latestLocalVersion(Resource dir, String groupId, String artifactId) {
		Resource artifactDir = localArtifactDir(dir, groupId.trim(), artifactId.trim());
		if (!artifactDir.isDirectory()) return null;
		Resource[] children = artifactDir.listResources();
		if (children == null) return null;
		Version latest = null;
		String latestRaw = null;
		Version v;
		String name;
		for (Resource child: children) {
			if (!child.isDirectory()) continue;
			name = child.getName();
			if (!child.getRealResource(artifactId.trim() + "-" + name + ".jar").isFile() && !child.getRealResource(artifactId.trim() + "-" + name + ".pom").isFile()) continue;
			v = VersionImpl.parseVersion(name, null);
			if (v == null) continue;
			if (latest == null || v.compareTo(latest) > 0) {
				latest = v;
				latestRaw = name;
			}
		}
		return latestRaw;
	}

	/** Pure path resolution for the {@code {mvnDir}/{group}/{artifact}/} directory. No side effects. */
	public static Resource localArtifactDir(Resource dir, String groupId, String artifactId) {
		MavenUtil.validateCoordinates(groupId, artifactId, null);
		return dir.getRealResource(groupId.replace('.', '/') + "/" + artifactId);
	}

	public URL getArtifactAsURL(String type, Collection<Repository> repositories, boolean validate) throws IOException {
		if (repositories == null || repositories.isEmpty()) repositories = getRepositories();

		Repository[] repos = MavenUtil.sort(repositories);

		MavenUtil.validateCoordinates(groupId, artifactId, version);
		MavenUtil.validateCoordinate("type", type, false);
		StringBuilder sb = null;
		String scriptName = toScriptName(type);

		// without validation, we simply use the first repo from the array
		if (!validate) {
			return new URL(repos[0].getUrl() + scriptName);
		}

		URL url = null;
		Exception cause = null;

		for (Repository r: repos) {
			try {
				url = new URL(r.getUrl() + scriptName);

				if (HTTPEngine.exists(url, CONNECTION_TIMEOUT, READ_TIMEOUT_HEAD, true)) {
					return url;
				}

				if (sb == null) sb = new StringBuilder();
				else sb.append(", ");
				sb.append(url.toExternalForm());
			}
			catch (Exception e) {
				cause = e;
				if (url != null) {
					if (sb == null) sb = new StringBuilder();
					else sb.append(", ");
					sb.append(url.toExternalForm());
				}
			}
		}

		IOException ioe = new IOException("Failed to download java artifact [" + toString() + "] for type [" + type + "], attempted endpoint(s): [" + sb + "]");
		if (cause != null) ExceptionUtil.initCauseEL(ioe, cause);
		throw ioe;
	}

	@Override
	public String toString() {
		StringBuilder sb = new StringBuilder();
		// sb.append("level:").append(level);
		sb.append("groupID:").append(groupId);
		sb.append(";artifactId:").append(artifactId);
		if (version != null) sb.append(";version:").append(version);
		if (scope != null) sb.append(";scope:").append(scope);
		if (optional != null) sb.append(";optional:").append(optional);
		return sb.toString();
	}

	/*
	 * ===========================================================================================
	 * ================================== HELPER METHODS =========================================
	 * ===========================================================================================
	 */
	public List<TreeNode<POM>> getAllDependenciesAsTrees() throws IOException {
		return getAllDependenciesAsTrees(true);
	}

	public List<TreeNode<POM>> getAllDependenciesAsTrees(boolean optional) throws IOException {
		return getDependencies(this, true, 0, new TreeNode<POM>(this), optional).getChildren();
	}

	public List<POM> getAllDependencies() throws IOException {
		return getAllDependencies(true);
	}

	public List<POM> getAllDependencies(boolean optional) throws IOException {
		List<POM> list = getDependencies(this, true, 0, new TreeNode<POM>(this), optional).asList();
		list.remove(0);
		return list;
	}

	private static TreeNode<POM> getDependenciesSerial(POM pom, boolean recursive, int level, TreeNode<POM> node) throws IOException {
		try {
			List<POM> deps = pom.getDependencies();
			if (deps != null) {
				for (POM p: deps) {
					try {
						if (!node.addChild(p)) continue;
						if (recursive) getDependencies(p, recursive, level + 1, node, true);
					}
					catch (IOException ioe) {
						node.removeChild(p);
						// if optional we let it go
						if (!p.isOptional()) throw ioe;
					}
				}
			}
			return node;
		}
		catch (IOException cause) {
			IOException e = new IOException("failed to load dependencies in [" + pom + "]");
			ExceptionUtil.initCauseEL(e, cause);
			throw e;
		}
	}

	private static TreeNode<POM> getDependencies(POM pom, boolean recursive, int level, TreeNode<POM> node, boolean optional) throws IOException {
		ExecutorService executor = null;
		try {
			List<POM> deps = pom.getDependencies();
			if (deps != null && deps.size() > 0) {
				// LDEV-6320: single-threaded to avoid triggering 429 from Maven Central
				executor = ThreadUtil.createExecutorService(1, false);
				List<Future<Pair<IOException, POM>>> futures = new ArrayList<>();
				for (POM p: deps) {

					if ((!optional && p.getOptional()) || !node.addChild(p)) continue;
					// Handle recursive processing in a separate thread
					if (recursive) {
						// LDEV-6715: dependencies are downloaded with the proxy of the calling request
						Future<Pair<IOException, POM>> future = executor.submit(HTTPEngine.withRequestProxyCallable(() -> {
							try {
								getDependencies(p, recursive, level + 1, node, optional);
							}
							catch (IOException ioe) {
								return new Pair<IOException, POM>(ioe, p);
							}
							return new Pair<IOException, POM>(null, p);
						}));
						futures.add(future);
					}
				}

				// Wait for all tasks to complete
				Pair<IOException, POM> pair;
				for (Future<Pair<IOException, POM>> future: futures) {
					try {
						pair = future.get();
						if (pair.getName() != null) {
							node.removeChild(pair.getValue());
							// if optional we let it go
							if (!pair.getValue().isOptional()) throw pair.getName();
						}
					}
					catch (ExecutionException e) {
						throw ExceptionUtil.toIOException(e.getCause());

					}
					catch (InterruptedException e) {
						throw ExceptionUtil.toIOException(e);
					}
				}
			}
			return node;
		}
		catch (IOException cause) {
			IOException e = new IOException("Failed to load dependencies in [" + pom + "]");
			ExceptionUtil.initCauseEL(e, cause);
			throw e;
		}
		finally {
			if (executor != null) {
				executor.shutdown();
				try {
					if (!executor.awaitTermination(60, TimeUnit.SECONDS)) {
						executor.shutdownNow();
					}
				}
				catch (InterruptedException ie) {
					executor.shutdownNow();
					Thread.currentThread().interrupt();
				}
			}
		}
	}

	public List<TreeNode<POM>> getAllDependencyManagementAsTrees() throws IOException {
		return getDependencyManagement(this, true, 0, new TreeNode<POM>(this)).getChildren();
	}

	public List<POM> getAllDependencyManagement() throws IOException {
		List<POM> list = getDependencyManagement(this, true, 0, new TreeNode<POM>(this)).asList();
		list.remove(0);
		return list;
	}

	private static TreeNode<POM> getDependencyManagement(POM pom, boolean recursive, int level, TreeNode<POM> node) throws IOException {
		try {
			List<POM> deps = pom.getDependencyManagement();
			if (deps != null) {

				for (POM p: deps) {

					try {
						if (!node.addChild(p)) continue;
						if (recursive) getDependencyManagement(p, recursive, level + 1, node);
					}
					catch (IOException ioe) {
						node.removeChild(p);
						// if (!p.isOptional()) throw ioe;
					}
				}
			}
			return node;
		}
		catch (IOException cause) {
			IOException e = new IOException("failed to load dependency management in [" + pom + "]");
			ExceptionUtil.initCauseEL(e, cause);
			throw e;
		}
	}

	public TreeNode<POM> getAllParentsAsTree() throws IOException {
		return getParents(this, null);
	}

	public List<POM> getAllParents() throws IOException {
		TreeNode<POM> parents = getParents(this, null);
		if (parents == null) return new ArrayList<POM>();
		return parents.asList();
	}

	private static TreeNode<POM> getParents(POM pom, TreeNode<POM> parents) throws IOException {
		if (pom != null) {
			POM parent = pom.getParent();
			if (parent != null) {
				if (parents == null) parents = new TreeNode<POM>(parent);
				else {
					if (!parents.addChild(parent)) return parents;
				}
				getParents(parent, parents);
			}
		}
		return parents;
	}

	public Resource[] getJars() throws IOException {
		return getJars(true);
	}

	public Resource[] getJars(boolean optional) throws IOException {
		Collection<POM> poms = getJarPOMs(optional);
		Resource[] jars = new Resource[poms.size()];
		int index = 0;
		for (POM p: poms) {
			jars[index++] = p.getArtifact();
		}
		return jars;
	}

	public Collection<POM> getJarPOMs(boolean optional) throws IOException {
		return getJarPOMs(optional, true);
	}

	/**
	 * @param download if false, only the pom files are loaded, the jar of a returned POM is downloaded
	 *            when calling getArtifact()
	 */
	public Collection<POM> getJarPOMs(boolean optional, boolean download) throws IOException {
		// LDEV-6747 only one version per groupId:artifactId, the nearest to this pom wins (Maven dependency
		// mediation)
		Map<String, POM> map = new LinkedHashMap<>();
		initXML();
		// current
		if ("jar".equalsIgnoreCase(this.artifactExtension)) {
			if (!download || getArtifact() != null) {
				map.put(toGroupArtifact(this), this);
			}
		}

		List<POM> dependencies = getAllDependenciesNearestWins(optional);
		if (dependencies != null) {
			for (POM p: dependencies) {
				if ("jar".equalsIgnoreCase(p.artifactExtension)) {
					if (!download || p.getArtifact() != null) {
						map.putIfAbsent(toGroupArtifact(p), p);
					}
				}
			}
		}
		return map.values();
	}

	/**
	 * returns all dependencies (transitive) with only one version per groupId:artifactId, the version
	 * nearest to this pom wins, on the same depth the first declared wins (Maven "nearest wins").
	 * Dependencies of a version that lost are not followed.
	 */
	public List<POM> getAllDependenciesNearestWins(boolean optional) throws IOException {
		List<POM> result = new ArrayList<>();
		Set<String> selected = new HashSet<>();
		selected.add(toGroupArtifact(this));

		List<POM> level = new ArrayList<>();
		level.add(this);
		List<POM> next;
		List<POM> deps;
		while (!level.isEmpty()) {
			next = new ArrayList<>();
			for (POM pom: level) {
				try {
					deps = pom.getDependencies();
				}
				catch (IOException cause) {
					// if optional we let it go
					if (pom != this && pom.isOptional()) {
						result.remove(pom);
						selected.remove(toGroupArtifact(pom));
						continue;
					}
					IOException e = new IOException("Failed to load dependencies in [" + pom + "]");
					ExceptionUtil.initCauseEL(e, cause);
					throw e;
				}
				if (deps == null) continue;
				for (POM p: deps) {
					if (!optional && p.getOptional()) continue;
					// a version of this artifact is already selected (nearer or declared before)
					if (!selected.add(toGroupArtifact(p))) continue;
					result.add(p);
					next.add(p);
				}
			}
			level = next;
		}
		return result;
	}

	private static String toGroupArtifact(POM pom) {
		return pom.groupId + ":" + pom.artifactId;
	}

	public String getChecksum() {
		return checksum;
	}
}
