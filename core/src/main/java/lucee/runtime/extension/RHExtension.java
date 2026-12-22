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
package lucee.runtime.extension;

import lucee.loader.util.VersionImpl;
import lucee.runtime.osgi.BundleDefinition;
import lucee.runtime.osgi.OSGi;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

import lucee.runtime.config.maven.Version;

import lucee.Info;
import lucee.commons.digest.Hash;
import lucee.commons.io.IOUtil;
import lucee.commons.io.SystemUtil;
import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.commons.io.res.Resource;
import lucee.commons.io.res.filter.ExtensionResourceFilter;
import lucee.commons.io.res.util.ResourceUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.Pair;
import lucee.commons.lang.StringUtil;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigAdmin;
import lucee.runtime.config.ConfigPro;
import lucee.runtime.config.ConfigServer;
import lucee.runtime.config.ConfigUtil;
import lucee.runtime.config.ConfigWeb;
import lucee.runtime.config.ConfigWebPro;
import lucee.runtime.config.Constants;
import lucee.runtime.config.DeployHandler;
import lucee.runtime.config.ResetFilter;
import lucee.runtime.config.maven.ExtensionProvider;
import lucee.runtime.engine.InfoImpl;
import lucee.runtime.engine.ThreadLocalConfig;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.DatabaseException;
import lucee.runtime.exp.PageException;
import lucee.runtime.exp.PageRuntimeException;
import lucee.runtime.functions.conversion.DeserializeJSON;
import lucee.runtime.mvn.MavenUtil;
import lucee.runtime.mvn.MavenUtil.MavenCoordinate;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;
import lucee.runtime.osgi.VersionRange;
import lucee.runtime.thread.ThreadUtil;
import lucee.runtime.type.Array;
import lucee.runtime.type.ArrayImpl;
import lucee.runtime.type.Collection;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Query;
import lucee.runtime.type.QueryImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.dt.DateTime;
import lucee.runtime.type.query.CurrentRow;
import lucee.runtime.type.util.ArrayUtil;
import lucee.runtime.type.util.KeyConstants;
import lucee.runtime.type.util.ListUtil;
import lucee.transformer.dynamic.meta.dynamic.ClazzDynamic;

/**
 * Extension completely handled by the engine and not by the Install/config.xml
 */
public final class RHExtension implements Serializable {

	public static final short INSTALL_OPTION_NOT = 0;
	public static final short INSTALL_OPTION_IF_NECESSARY = 1;
	public static final short INSTALL_OPTION_FORCE = 2;

	public static final short ACTION_NONE = 0;
	public static final short ACTION_COPY = 1;
	public static final short ACTION_MOVE = 2;

	private static final long serialVersionUID = 2904020095330689714L;

	private static final BundleDefinition[] EMPTY_BD = new BundleDefinition[0];

	public static final int RELEASE_TYPE_ALL = 0;
	public static final int RELEASE_TYPE_SERVER = 1;
	public static final int RELEASE_TYPE_WEB = 2;

	private static final ExtensionResourceFilter LEX_FILTER = new ExtensionResourceFilter("lex");

	private static final boolean EXTENSIONS_CONFIG_ONLY = Caster.toBooleanValue(SystemUtil.getSystemPropOrEnvVar("lucee.extensions.config.only", null), false);

	private static Set<String> metadataFilesChecked = new HashSet<>();
	private static RHExtensionCollection collection;
	// private static Map<String, RHExtension> instancesHash;
	// private static Map<String, RHExtension> instancesFile;
	// private static Map<String, Resource> installedFiles = null;
	private static Map<String, Resource> availableFiles = null;
	private static boolean doInitAvailable = true;

	private ExtensionMetadata metadata;
	private transient volatile List<ExtensionDependencies.Requirement> requirements;
	private Resource extensionFile = null;

	// may not exist, only used for init
	private String _id;
	private String _version;
	private final String hash;
	private Config config;
	private boolean installed;
	private ExtensionDefintion edInit;
	private ExtensionDefintion edExtended;
	private MavenCoordinate coordinate;

	/*
	 * public static RHExtension getInstanceX(Config config, String id, String version) throws
	 * PageException { return getInstance(config, new ExtensionDefintion(id, version).setSource(config,
	 * getExtensionFile(config, id, version, null))); }
	 */

	private static void initInstalled(Config config) {
		// load installed extensions
		synchronized (SystemUtil.createToken("RHExtension.getInstance", "init")) {
			if (collection == null) {
				Log log = config.getLog("deploy");

				// installed
				if (LogUtil.doesDebug(log)) {
					log.debug("extension", "load installed extensions from directory [" + ((ConfigPro) config).getExtensionInstalledDir() + "] ");
				}
				RHExtension rhe;

				RHExtensionCollection tmpCollection = new RHExtensionCollection();
				// Map<String, RHExtension> tmpHash = new ConcurrentHashMap<>();
				// Map<String, RHExtension> tmpFile = new ConcurrentHashMap<>();
				String hash;
				for (Resource res: loadExtensionInstalledFiles(config)) {
					// tmpFilename.put(e.getKey(), rhe);
					hash = hash(res);
					rhe = new RHExtension(config, res, ExtensionDefintion.toExtensionDefinitionFromStorageName(res.getName()), hash, true).asyncInit();
					// extension file following old pattern
					if (!res.getName().startsWith("mvn_") && !ExtensionDefintion.startsWithUUID(res.getName())) {
						log.debug("extension", "rename installed extension from from [" + res.getName() + "] to [" + rhe.getStorageName() + "]");
						Resource tmp = res.getParentResource().getRealResource(rhe.getStorageName());
						try {
							res.moveTo(tmp);
							res = tmp;
							rhe.extensionFile = res;
						}
						catch (IOException e) {
							log.error("extension", e);
						}
					}
					tmpCollection.put(hash, res.getName(), rhe);
					if (LogUtil.doesDebug(log)) {
						log.debug("extension", "load installed extension [" + res.getName() + "] ");
					}
				}
				collection = tmpCollection;
			}
		}
	}

	private static void initAvailable(Config config, Log log) {
		// load installed extensions
		synchronized (SystemUtil.createToken("RHExtension.getInstance", "init")) {
			if (doInitAvailable) {
				// should not be necessary, but just in case
				initInstalled(config);

				// installed
				if (LogUtil.doesDebug(log)) {
					log.debug("extension", "load available extensions from directory [" + ((ConfigPro) config).getExtensionAvailableDir() + "] ");
				}
				RHExtension rhe;
				Resource res;
				RHExtensionCollection tmpColl = new RHExtensionCollection();
				String hash;
				for (Entry<String, Resource> e: loadExtensionAvailableFiles(config).entrySet()) {
					res = e.getValue();
					hash = hash(res);
					rhe = new RHExtension(config, res, ExtensionDefintion.toExtensionDefinitionFromStorageName(res.getName()), hash, false).asyncInit();

					// extension file following old pattern
					if (!res.getName().startsWith("mvn_") && !ExtensionDefintion.startsWithUUID(res.getName())) {
						log.debug("extension", "rename available extension from from [" + res.getName() + "] to [" + rhe.getStorageName() + "]");
						Resource tmp = res.getParentResource().getRealResource(rhe.getStorageName());
						try {
							res.moveTo(tmp);
							res = tmp;
							rhe.extensionFile = res;
						}
						catch (IOException ex) {
							log.error("extension", ex);
						}
					}
					if (collection.containsHash(hash)) continue;

					tmpColl.put(hash, res.getName(), rhe);
					if (LogUtil.doesDebug(log)) {
						log.debug("extension", "load available extension [" + res.getName() + "] ");
					}
				}

				for (lucee.runtime.extension.RHExtensionCollection.Entry e: tmpColl.getExtensions(RHExtensionCollection.TYPE_ALL)) {
					collection.put(e.getHash(), e.getFilename(), e.getRHExtension());
				}
				doInitAvailable = false;
			}
		}
	}

	public static boolean flush(RHExtension ext) {
		return collection.remove(ext) != null;
	}

	public static List<RHExtensionCollection.Entry> getInstalledExtensions(Config config) {
		if (collection == null) {
			initInstalled(config);
		}
		return collection.getExtensions(RHExtensionCollection.TYPE_INSTALLED);
	}

	public static List<RHExtensionCollection.Entry> getExtensions(Config config) {
		if (collection == null) {
			initInstalled(config);
		}
		if (doInitAvailable) {
			initAvailable(config, config.getLog("deploy"));
		}
		return collection.getExtensions(RHExtensionCollection.TYPE_ALL);
	}

	public static List<RHExtensionCollection.Entry> getAvailableExtensions(Config config) {
		if (collection == null) {
			initInstalled(config);
		}
		if (doInitAvailable) {
			initAvailable(config, config.getLog("deploy"));
		}
		return collection.getExtensions(RHExtensionCollection.TYPE_NOT_INSTALLED);
	}

	public static RHExtension getInstance(Config config, Resource ext, RHExtension defaultValue, Log log) {
		try {
			lucee.runtime.extension.RHExtensionCollection.Entry entry = _getInstance(config, ext, null, log);
			if (entry != null) return entry.getRHExtension();
		}
		catch (Exception e) {}
		return defaultValue;
	}

	public static RHExtension getInstance(Config config, Resource ext, Log log) {
		return _getInstance(config, ext, ExtensionDefintion.toExtensionDefinitionFromStorageName(ext.getName()), log).getRHExtension();
	}

	private static lucee.runtime.extension.RHExtensionCollection.Entry _getInstance(Config config, Resource ext, ExtensionDefintion ed, Log log) {
		if (collection == null) {
			initInstalled(config);
		}

		String hash = hash(ext);

		lucee.runtime.extension.RHExtensionCollection.Entry entry = collection.getByHash(hash);
		if (entry == null) {
			synchronized (SystemUtil.createToken("RHExtension.getInstance", ext.getAbsolutePath())) {
				entry = collection.getByHash(hash);
				if (entry == null) {

					if (doInitAvailable) {
						initAvailable(config, log);
					}
					entry = collection.getByHash(hash);
					if (entry == null) {
						if (LogUtil.doesDebug(log)) {
							log.debug("extension", "loading extension file [" + ext + "]");
						}
						RHExtension rhe = new RHExtension(config, ext, ed, hash, false).asyncInit();
						return collection.put(hash, ed != null ? ed.getStorageName(false) : rhe.getStorageName(), rhe);
					}
				}
			}
		}
		return entry;
	}

	public static String hash(Resource ext) {
		String key;
		try {
			key = Hash.md5(ext, 8192) + "-" + Caster.toString(ext.length());
		}
		catch (IOException e) {
			key = ext.getAbsolutePath();
		}
		return key;
	}

	public static RHExtension getInstance(Config config, ExtensionDefintion ed, boolean downloadIfNecessary, RHExtension defaultValue, Log log) {
		try {
			return getInstance(config, ed, downloadIfNecessary, log);
		}
		catch (Exception ex) {
			return defaultValue;
		}
	}

	public static RHExtension getInstance(Config config, final ExtensionDefintion ed, boolean downloadIfNecessary, Log log) throws PageException {
		// has source
		if (ed._getSource(null) != null) {
			return _getInstance(config, ed._getSource(null), ed, log).getRHExtension();
		}

		if (collection == null) {
			initInstalled(config);
		}

		// check in existing instances by filename matching gav
		RHExtension instance = _getInstanceByGAV(config, ed, false, log);
		if (instance != null) return instance;

		// check in existing instances by filename matching id
		instance = _getInstanceBId(config, ed, downloadIfNecessary, false, log);
		if (instance != null) return instance;

		//////////////////
		if (doInitAvailable) {
			initAvailable(config, log);
			lucee.runtime.extension.RHExtensionCollection.Entry entry = collection.get(ed);
			if (entry != null) {
				if (LogUtil.doesDebug(log)) {
					log.debug("extension", "7:found matching extension for [" + ed + "] by comparing by object comparsion, because we could not load by file match."
							+ " filename is [" + entry.getRHExtension().getExtensionFile() + "], but we did look for [" + entry.getRHExtension().getStorageName() + "]");
				}
				return entry.getRHExtension();
			}
		}
		if (downloadIfNecessary) {
			MavenCoordinate coordinate = ed.getCoordinate(config, true);
			// check in existing instances by GAV
			if (coordinate != null && coordinate.isValid()) {
				return _getInstance(config, DeployHandler.downloadExtensionFromMaven((ConfigPro) config, ed, false, true, log), ed, log).getRHExtension();
			}

			return _getInstance(config, DeployHandler.downloadExtension((ConfigPro) config, ed, null, true), ed, log).getRHExtension();
		}

		throw new ApplicationException("the extension [" + ed + "] is not available locally");
	}

	private static RHExtension _getInstanceBId(Config config, ExtensionDefintion ed, boolean downloadIfNecessary, boolean b, Log log) {
		if (!StringUtil.isEmpty(ed.getId()) && ed.getId() != null) {
			// we have no version definition, we need to know the latest versions
			if (downloadIfNecessary && StringUtil.isEmpty(ed.getVersion())) {
				try {
					lucee.runtime.config.maven.Version latest = DeployHandler.getLatestVersionFor((ConfigPro) config, ed, null, true);
					if (latest == null) return null;
					ed.setParam("version", latest.toString());
				}
				catch (PageException e) {
					return null;
				}
			}
			// check in existing instances by id/version
			if (ed.getId() != null) {
				if (ed.getVersion() != null) {
					for (lucee.runtime.extension.RHExtensionCollection.Entry e: collection.getExtensions()) {
						if (ed.getStorageName(false).equals(e.getFilename())) {
							if (LogUtil.doesDebug(log)) {
								log.debug("extension", "3:found matching extension for [" + ed + "] in the installed folder with name [" + e.getFilename() + "] and hash ["
										+ e.getHash() + "]. no need to fully load it!");
							}
							return e.getRHExtension();
						}
					}
					// check in available files
					for (Entry<String, Resource> e: loadExtensionAvailableFiles(config).entrySet()) {
						if (ed.getStorageName(false).equals(e.getKey())) {
							if (LogUtil.doesDebug(log)) {
								log.debug("extension",
										"4:found matching extension for [" + ed + "] in the available folder with name [" + e.getKey() + "]. no need to fully load it!");
							}
							return _getInstance(config, e.getValue(), ed, log).getRHExtension();
						}
					}

				}
				else {
					RHExtension match = null, ext;
					for (lucee.runtime.extension.RHExtensionCollection.Entry e: collection.getExtensions()) {
						if (e.getFilename().startsWith("id_" + ed.getId() + "_")) {
							ext = e.getRHExtension();
							try {
								if (match == null || VersionImpl.compare(VersionImpl.parseOSGi(match.getVersion()), VersionImpl.parseOSGi(ext.getVersion())) > 0) {
									match = ext;
								}
							}
							catch (IOException ex) {
								LogUtil.log(Log.LEVEL_DEBUG, "extension", "ignoring an extension with an invalid version: " + ex.getMessage());
							}
						}
					}
					if (match != null) {
						if (LogUtil.doesDebug(log)) {
							log.debug("extension", "5:found matching extension for [" + ed + "] in the installed folder with name [" + match.getExtensionFile().getName()
									+ "]. no need to fully load it!");
						}
						return match;
					}

					{
						for (Entry<String, Resource> e: loadExtensionAvailableFiles(config).entrySet()) {
							if (e.getKey().startsWith("id_" + ed.getId() + "_")) {
								ext = _getInstance(config, e.getValue(), ed, log).getRHExtension();
								try {
									if (match == null || VersionImpl.compare(VersionImpl.parseOSGi(match.getVersion()), VersionImpl.parseOSGi(ext.getVersion())) > 0) {
										match = ext;
									}
								}
								catch (IOException ex) {
									LogUtil.log(Log.LEVEL_DEBUG, "extension", "ignoring an extension with an invalid version: " + ex.getMessage());
								}
							}
						}
						if (match != null) {
							if (LogUtil.doesDebug(log)) {
								log.debug("extension", "6:found matching extension for [" + ed + "] in the installed folder with name [" + match.getExtensionFile().getName()
										+ "]. no need to fully load it!");
							}
							return match;
						}
					}

				}
			}
		}
		return null;
	}

	private static RHExtension _getInstanceByGAV(Config config, ExtensionDefintion ed, boolean investigate, Log log) {
		MavenCoordinate coordinate = ed.getCoordinate(config, investigate);
		if (coordinate != null && coordinate.isValid()) {
			for (lucee.runtime.extension.RHExtensionCollection.Entry e: collection.getExtensions()) {
				if (e.getFilename().equals(ed.getStorageName(investigate))) {
					if (LogUtil.doesDebug(log)) {
						log.debug("extension", "1:found matching extension for [" + ed + "] in the installed folder with name [" + e.getFilename() + "] and hash [" + e.getHash()
								+ "]. no need to fully load it!");
					}
					return e.getRHExtension();
				}
			}

			// check in available files
			for (Entry<String, Resource> e: loadExtensionAvailableFiles(config).entrySet()) {
				if (ed.getStorageName(false).equals(e.getKey())) {
					if (LogUtil.doesDebug(log)) {
						log.debug("extension", "2:found matching extension for [" + ed + "] in the available folder with name [" + e.getKey() + "]. no need to fully load it!");
					}
					return _getInstance(config, e.getValue(), ed, log).getRHExtension();
				}
			}
		}
		return null;
	}

	public static RHExtension getInstalledDifferentVersion(Config config, ExtensionDefintion ed, Log log) {
		initInstalled(config);

		// by ga
		MavenCoordinate coordinate = ed.getCoordinate(config, true);
		boolean hasGAV = coordinate != null && coordinate.isValid();
		String id = ed.getId();
		boolean hasId = !StringUtil.isEmpty(id, true);
		RHExtension ext;
		for (lucee.runtime.extension.RHExtensionCollection.Entry entry: collection.getExtensions()) {
			ext = entry.getRHExtension();
			// ignore same version
			if (!ext.installed() || ed.getVersion().equals(ext.getVersion())) {
				continue;
			}

			// gav
			if (hasGAV && coordinate.groupId.equals(ext.getGroupId()) && coordinate.artifactId.equals(ext.getArtifactId())) {
				if (LogUtil.doesDebug(log)) {
					log.debug("extension", "found a different version installed [" + ext.toExtensionDefinition() + "] as the version we wanna install [" + ed + "].");
				}
				return ext;
			}
			// id
			if (hasId && id.equals(ext.getId())) {
				if (LogUtil.doesDebug(log)) {
					log.debug("extension", "found a different version installed [" + ext.toExtensionDefinition() + "] as the version we wanna install [" + ed + "].");
				}
				return ext;
			}
		}
		return null;
	}

	private RHExtension(Config config, Resource ext, ExtensionDefintion ed, String hash, boolean installed) {
		this.config = config;
		this.hash = hash;
		if (ext == null) throw new NullPointerException();
		if (!ext.isFile()) throw new RuntimeException("extension [" + ext + "] is invalid");

		this.extensionFile = ext;
		this.installed = installed;

		this.edInit = ed;
		if (ed != null) {
			if (!StringUtil.isEmpty(ed.getId(), true)) _id = ed.getId().trim();
			if (!StringUtil.isEmpty(ed.getVersion(), true)) _version = ed.getVersion().trim();
			if (ed.getCoordinate(config, false) != null) {
				this.coordinate = ed.getCoordinate(config, false);
			}
		}
	}

	private RHExtension asyncInit() {
		ThreadUtil.getThread(() -> {
			try {
				getMetadata();
				// if (addTo != null) addTo.put(md.getId() + ":" + md.getVersion(), this);

			}
			catch (Exception e) {
				LogUtil.log("extension", e);
			}
		}, true).start();
		return this;
	}

	public ExtensionMetadata getMetadata() {
		if (metadata == null) {
			synchronized (this) {
				if (metadata == null) {
					try {
						metadata = read(config, hash);
						if (metadata != null) {// && data.containsKey("startBundles")) {
							return metadata;
						}
					}
					catch (Exception e) {
						LogUtil.log(config, "extension-metadata-read", e, Log.LEVEL_ERROR, "application");
					}

					ExtensionMetadata tmp = new ExtensionMetadata();
					try {
						init(config, tmp, extensionFile, hash);
					}
					catch (Exception e) {
						throw new PageRuntimeException(Caster.toPageException(e)); // MUST improve exception handling, no runtime
					}
					return metadata = tmp;
				}
			}
		}
		return this.metadata;
	}

	private static void init(Config config, ExtensionMetadata metadata, Resource extensionFile, String hash) throws PageException {
		// make sure the config is registerd with the thread
		if (ThreadLocalPageContext.getConfig() == null) ThreadLocalConfig.register(config);
		// is it a web or server context?

		load(config, metadata, extensionFile);
		// write metadata to XML

		Resource mdf = getMetaDataFile(config, hash);
		if (!metadataFilesChecked.contains(mdf.getAbsolutePath()) && !mdf.isFile()) {
			Struct data = new StructImpl(Struct.TYPE_LINKED);
			_populate(data, null, metadata);
			try {
				write(config, metadata, hash);
			}
			catch (Exception e) {
				LogUtil.log(config, "extension-metadata-write", e, Log.LEVEL_ERROR, "application");
			}

			metadataFilesChecked.add(mdf.getAbsolutePath()); // that way we only have to check this once
		}
	}

	public boolean installed() {
		return installed;
	}

	public boolean available(ConfigPro config) {
		return config.getExtensionAvailableDir().equals(extensionFile.getParentResource());
	}

	public boolean makevailable(ConfigPro config) throws IOException {
		if (!available(config) && !installed()) {
			Resource trg = config.getExtensionAvailableDir().getRealResource(getStorageName());
			extensionFile.copyTo(trg, false);
			extensionFile = trg;
			return true;
		}
		return false;
	}

	public static ExtensionMetadata read(Config config, String hash) throws IOException, ClassNotFoundException {
		Resource mdf = getMetaDataFile(config, hash);
		if (mdf.exists()) {
			synchronized (SystemUtil.createToken("RHExtension.serialisation", mdf.getAbsolutePath())) {
				if (mdf.exists()) {
					Object obj = ClazzDynamic.deserialize(config.getClass().getClassLoader(), mdf.getInputStream());
					if (obj instanceof ExtensionMetadata) {
						return (ExtensionMetadata) obj;
					}
				}
			}
		}
		return null;
	}

	public static void write(Config config, ExtensionMetadata metadata, String hash) throws IOException {
		Resource mdf = getMetaDataFile(config, hash);
		if (!mdf.exists()) {
			synchronized (SystemUtil.createToken("RHExtension.serialisation", mdf.getAbsolutePath())) {
				if (!mdf.exists()) {
					ClazzDynamic.serialize(metadata, mdf.getOutputStream());
				}
			}
		}
	}

	// copy the file to extension dir if it is not already there
	public Resource act(Config config, short action) throws PageException {
		Resource trg = null;
		Resource trgDir;
		synchronized (SystemUtil.createToken("RHExtension", "installedFiles")) {
			try {
				if (!installed) {
					trgDir = getExtensionInstalledDir(config);
					trg = trgDir.getRealResource(getStorageName());
					trgDir.mkdirs();

					if (!extensionFile.equals(trg)) {
						if (trg.exists()) trg.delete();
						if (action == ACTION_COPY) {
							extensionFile.copyTo(trg, false);
						}
						else if (action == ACTION_MOVE) {
							ResourceUtil.moveTo(extensionFile, trg, true);
						}
						this.extensionFile = trg;
						installed = true;
						return trg;
					}
				}
			}
			catch (Exception e) {
				throw Caster.toPageException(e);
			}
			resetExtensionInstalledFile(config, getId(), getVersion());
		}
		return extensionFile;
	}

	public void moveToFailed(Config config) {
		extensionFile = DeployHandler.moveToFailedFolder(config.getDeployDirectory(), getExtensionFile());
		resetExtensionAvailableFile(config, getStorageName());
	}

	public void addToAvailable(Config config) {
		Resource ext = getExtensionFile();
		if (ext == null || ext.length() == 0 || getId() == null) return;

		Log logger = ThreadLocalPageContext.getLog(config, "deploy");
		String name = getStorageName();
		synchronized (SystemUtil.createToken("RHExtension", "availableFiles")) {
			Resource res = ((ConfigPro) config).getExtensionAvailableDir();

			res = res.getRealResource(name);
			if (res.length() == ext.length()) return;
			try {
				ResourceUtil.copy(ext, res);
				logger.info("extension", "adding [" + res + "]");
			}
			catch (IOException ex) {
				logger.error("extension", ex);
			}
			resetExtensionAvailableFile(config, name);
		}
	}

	private static class Data {
		public String image;
		public Manifest manifest;

	}

	private static void load(Config config, ExtensionMetadata metadata, Resource ext) throws PageException {

		metadata.setType(config instanceof ConfigWeb ? "web" : "server");

		final Data data = new Data();
		final List<BundleDefinition> bundles = new ArrayList<BundleDefinition>();
		final List<BundleDefinition> bundlesSync = Collections.synchronizedList(bundles);

		final List<String> jars = new ArrayList<String>();
		final List<String> jarsSync = Collections.synchronizedList(jars);

		final List<String> flds = new ArrayList<String>();
		final List<String> fldsSync = Collections.synchronizedList(flds);

		final List<String> tlds = new ArrayList<String>();
		final List<String> tldsSync = Collections.synchronizedList(tlds);

		final List<String> tags = new ArrayList<String>();
		final List<String> tagsSync = Collections.synchronizedList(tags);

		final List<String> functions = new ArrayList<String>();
		final List<String> functionsSync = Collections.synchronizedList(functions);

		final List<String> contexts = new ArrayList<String>();
		final List<String> contextsSync = Collections.synchronizedList(contexts);

		final List<String> configs = new ArrayList<String>();
		final List<String> configsSync = Collections.synchronizedList(configs);

		final List<String> webContexts = new ArrayList<String>();
		final List<String> webContextsSync = Collections.synchronizedList(webContexts);

		final List<String> applications = new ArrayList<String>();
		final List<String> applicationsSync = Collections.synchronizedList(applications);

		final List<String> components = new ArrayList<String>();
		final List<String> componentsSync = Collections.synchronizedList(components);

		final List<String> plugins = new ArrayList<String>();
		final List<String> pluginsSync = Collections.synchronizedList(plugins);

		final List<String> gateways = new ArrayList<String>();
		final List<String> gatewaysSync = Collections.synchronizedList(gateways);

		final List<String> archives = new ArrayList<String>();
		final List<String> archivesSync = Collections.synchronizedList(archives);

		try (ZipFile zip = new ZipFile(ResourceUtil.toFile(ext))) {
			// zip.stream().forEach(entry -> {
			zip.stream().parallel().forEach(entry -> {
				try {
					String path = entry.getName();
					String fileName = fileName(entry);

					String sub = subFolder(entry);
					String type = metadata.getType();
					if (!entry.isDirectory() && path.equalsIgnoreCase("META-INF/MANIFEST.MF")) {
						data.manifest = toManifest(config, zip.getInputStream(entry), true, null);
					}

					// META-INF/logo.png is not read here, it is loaded lazily by loadImage()

					// jars
					else if (!entry.isDirectory() && (startsWith(path, type, "jars") || startsWith(path, type, "jar") || startsWith(path, type, "bundles")
							|| startsWith(path, type, "bundle") || startsWith(path, type, "lib") || startsWith(path, type, "libs"))
							&& (StringUtil.endsWithIgnoreCase(path, ".jar"))) {

								jarsSync.add(fileName);
								BundleDefinition bd = toBundleDefinition(zip.getInputStream(entry));
								if (bd != null) bundlesSync.add(bd);
							}

					// flds
					else if (!entry.isDirectory() && startsWith(path, type, "flds")
							&& (StringUtil.endsWithIgnoreCase(path, ".fld") || StringUtil.endsWithIgnoreCase(path, ".fldx")))
						fldsSync.add(fileName);

					// tlds
					else if (!entry.isDirectory() && startsWith(path, type, "tlds")
							&& (StringUtil.endsWithIgnoreCase(path, ".tld") || StringUtil.endsWithIgnoreCase(path, ".tldx")))
						tldsSync.add(fileName);

					// archives
					else if (!entry.isDirectory() && (startsWith(path, type, "archives") || startsWith(path, type, "mappings")) && StringUtil.endsWithIgnoreCase(path, ".lar"))
						archivesSync.add(fileName);

					// event-gateway
					else if (!entry.isDirectory() && (startsWith(path, type, "event-gateways") || startsWith(path, type, "eventGateways"))
							&& (StringUtil.endsWithIgnoreCase(path, "." + Constants.getCFMLComponentExtension())))
						gatewaysSync.add(sub);

					// tags
					else if (!entry.isDirectory() && startsWith(path, type, "tags")) tagsSync.add(sub);

					// functions
					else if (!entry.isDirectory() && startsWith(path, type, "functions")) functionsSync.add(sub);

					// context
					else if (!entry.isDirectory() && startsWith(path, type, "context") && !StringUtil.startsWith(fileName(entry), '.')) contextsSync.add(sub);

					// web contextS
					else if (!entry.isDirectory() && (startsWith(path, type, "webcontexts") || startsWith(path, type, "web.contexts"))
							&& !StringUtil.startsWith(fileName(entry), '.'))
						webContextsSync.add(sub);

					// config
					else if (!entry.isDirectory() && startsWith(path, type, "config") && !StringUtil.startsWith(fileName(entry), '.')) configsSync.add(sub);

					// applications
					else if (!entry.isDirectory() && (startsWith(path, type, "web.applications") || startsWith(path, type, "applications") || startsWith(path, type, "web"))
							&& !StringUtil.startsWith(fileName(entry), '.'))
						applicationsSync.add(sub);

					// components
					else if (!entry.isDirectory() && (startsWith(path, type, "components")) && !StringUtil.startsWith(fileName(entry), '.')) componentsSync.add(sub);

					// plugins
					else if (!entry.isDirectory() && (startsWith(path, type, "plugins")) && !StringUtil.startsWith(fileName(entry), '.')) pluginsSync.add(sub);
				}
				catch (Exception e) {
					throw Caster.toPageRuntimeException(e);
				}

			});
		}
		catch (IOException e) {
			throw Caster.toPageException(e);
		}

		// no we read the content of the zip

		// print.e("zip:" + (System.currentTimeMillis() - start));
		// start = System.currentTimeMillis();
		// read the manifest
		if (data.manifest == null) throw new ApplicationException("The Extension [" + ext + "] is invalid,no Manifest file was found at [META-INF/MANIFEST.MF].");
		readManifestConfig(config, metadata, data.manifest, ext.getAbsolutePath(), data.image);

		metadata.setJars(jars.toArray(new String[jars.size()]));
		metadata.setFlds(flds.toArray(new String[flds.size()]));
		metadata.setTlds(tlds.toArray(new String[tlds.size()]));
		metadata.setTags(tags.toArray(new String[tags.size()]));
		metadata.setFunctions(functions.toArray(new String[functions.size()]));
		metadata.setEventGateways(gateways.toArray(new String[gateways.size()]));
		metadata.setFunctions(archives.toArray(new String[archives.size()]));

		metadata.setContexts(contexts.toArray(new String[contexts.size()]));
		metadata.setConfigs(configs.toArray(new String[configs.size()]));
		metadata.setWebContexts(webContexts.toArray(new String[webContexts.size()]));
		metadata.setApplications(applications.toArray(new String[applications.size()]));
		metadata.setComponents(components.toArray(new String[components.size()]));
		metadata.setPlugins(plugins.toArray(new String[plugins.size()]));
		metadata.setBundles(bundles.toArray(new BundleDefinition[bundles.size()]));

	}

	private static void readManifestConfig(Config config, ExtensionMetadata metadata, Manifest manifest, String label, String _img) throws ApplicationException {
		boolean isWeb = config instanceof ConfigWeb;
		metadata.setType(isWeb ? "web" : "server");
		Log logger = ThreadLocalPageContext.getLog(config, "deploy");
		Info info = ConfigUtil.getEngine(config).getInfo();

		Attributes attr = manifest.getMainAttributes();

		metadata.setArtifactId(StringUtil.unwrap(attr.getValue("artifactId")));
		metadata.setGroupId(StringUtil.unwrap(attr.getValue("groupId")));
		// TODO this info can also be read from the Maven folder within META-INF

		metadata.setSymbolicName(StringUtil.unwrap(attr.getValue("symbolic-name")));
		metadata.setName(StringUtil.unwrap(attr.getValue("name")), label);
		label = metadata.getName();
		metadata.setVersion(StringUtil.unwrap(attr.getValue("version")), label);
		label += " : " + metadata._getVersion();
		metadata.setId(StringUtil.unwrap(attr.getValue("id")), label);
		metadata.setDescription(StringUtil.unwrap(attr.getValue("description")));
		String str = StringUtil.unwrap(attr.getValue("Built-Date"));
		if (!StringUtil.isEmpty(str, true)) {
			DateTime dt = Caster.toDate(str, false, TimeZone.getDefault(), null);
			if (dt != null) metadata.setBuiltDate(dt);
		}
		metadata.setTrial(Caster.toBooleanValue(StringUtil.unwrap(attr.getValue("trial")), false));
		if (_img == null) _img = StringUtil.unwrap(attr.getValue("image"));
		metadata.setImage(_img);
		String cat = StringUtil.unwrap(attr.getValue("category"));
		if (StringUtil.isEmpty(cat, true)) cat = StringUtil.unwrap(attr.getValue("categories"));
		metadata.setCategories(cat);
		metadata.setMinCoreVersion(StringUtil.unwrap(attr.getValue("lucee-core-version")), info);
		metadata.setMinLoaderVersion(StringUtil.unwrap(attr.getValue("lucee-loader-version")), info);
		metadata.setStartBundles(Caster.toBooleanValue(StringUtil.unwrap(attr.getValue("start-bundles")), true));
		// "" means none, null is reserved for metadata written before the header was known
		String requireExt = StringUtil.unwrap(attr.getValue("require-extension"));
		metadata.setRequiredExtensions(requireExt == null ? "" : requireExt);

		metadata.setAMF(StringUtil.unwrap(attr.getValue("amf")), logger);
		metadata.setResource(StringUtil.unwrap(attr.getValue("resource")), logger);
		metadata.setSearch(StringUtil.unwrap(attr.getValue("search")), logger);
		metadata.setMimeType(StringUtil.unwrap(attr.getValue("mimetype")), logger);
		metadata.setLogEngine(StringUtil.unwrap(attr.getValue("log-engine")), logger);
		metadata.setHttpEngine(StringUtil.unwrap(attr.getValue("http-engine")), logger);
		metadata.setRegexEngine(StringUtil.unwrap(attr.getValue("regex-engine")), logger);
		metadata.setORM(StringUtil.unwrap(attr.getValue("orm")), logger);
		metadata.setWebservice(StringUtil.unwrap(attr.getValue("webservice")), logger);
		metadata.setMonitor(StringUtil.unwrap(attr.getValue("monitor")), logger);
		metadata.setCaches(StringUtil.unwrap(attr.getValue("cache")), logger);
		metadata.setCacheHandler(StringUtil.unwrap(attr.getValue("cache-handler")), logger);
		metadata.setJDBC(StringUtil.unwrap(attr.getValue("jdbc")), logger);
		metadata.setStartupHook(StringUtil.unwrap(attr.getValue("startup-hook")), logger);
		metadata.setMaven(StringUtil.unwrap(attr.getValue("maven")), logger);
		metadata.setMapping(StringUtil.unwrap(attr.getValue("mapping")), logger);
		metadata.setEventGatewayInstances(StringUtil.unwrap(attr.getValue("event-gateway-instance")), logger);
	}

	public void validate(Config config) throws ApplicationException {
		validate(ConfigUtil.getEngine(config).getInfo());
	}

	public void validate(Info info) throws ApplicationException {
		VersionRange minCoreVersion = getMetadata().getMinCoreVersion();
		if (minCoreVersion != null && !minCoreVersion.isWithin(info.getVersion())) {
			throw new InvalidVersion("The Extension [" + getMetadata().getName() + "] cannot be loaded, " + Constants.NAME + " Version must be at least ["
					+ minCoreVersion.toString() + "], version is [" + info.getVersion().toString() + "].");
		}
		if (getMetadata().getMinLoaderVersion() > SystemUtil.getLoaderVersion()) {
			throw new InvalidVersion("The Extension [" + getMetadata().getName() + "] cannot be loaded, " + Constants.NAME + " Loader Version must be at least ["
					+ getMetadata().getMinLoaderVersion() + "], update the Lucee.jar first.");
		}
		ExtensionDefintion req = getRequiredExtension(info);
		if (req != null && isOlderThan(req)) {
			throw new InvalidVersion("The Extension [" + getMetadata().getName() + "] cannot be loaded, version [" + getVersion() + "] is older than the required minimum version ["
					+ req.getVersion() + "].");
		}
	}

	public boolean isValidFor(Info info) {
		VersionRange minCoreVersion = getMetadata().getMinCoreVersion();
		if (minCoreVersion != null && !minCoreVersion.isWithin(info.getVersion())) {
			return false;
		}
		if (getMetadata().getMinLoaderVersion() > SystemUtil.getLoaderVersion()) {
			return false;
		}
		return true;
	}

	private ExtensionDefintion getRequiredExtension(Info info) {
		if (!EXTENSIONS_CONFIG_ONLY && info instanceof InfoImpl) {
			InfoImpl ii = (InfoImpl) info;
			List<ExtensionDefintion> reqExts = ii.getRequiredExtension();
			String thisId = getId();
			if (reqExts != null && thisId != null) {
				for (ExtensionDefintion ed: reqExts) {
					if (thisId.equalsIgnoreCase(ed.getId())) return ed;
				}
			}
			// LDEV-6589 Minimal-Extension, matched by group and artifact
			if (hasGAV()) return ii.getMinimalExtension(getGroupId(), getArtifactId());
		}
		return null;
	}

	/**
	 * the raw value of the manifest key require-extension (LDEV-6808), "" if there is none. Metadata that
	 * was cached before the header was known has no value (null), then the manifest is read again.
	 */
	public String getRequiredRaw() {
		ExtensionMetadata md = getMetadata();
		String raw = md.getRequiredExtensions();
		if (raw != null) return raw;
		synchronized (md) {
			raw = md.getRequiredExtensions();
			if (raw != null) return raw;
			raw = "";
			try (ZipInputStream zis = new ZipInputStream(IOUtil.toBufferedInputStream(extensionFile.getInputStream()))) {
				ZipEntry e = zis.getNextEntry();
				while (e != null && !"META-INF/MANIFEST.MF".equalsIgnoreCase(e.getName())) {
					e = zis.getNextEntry();
				}
				if (e != null) {
					String value = StringUtil.unwrap(new Manifest(zis).getMainAttributes().getValue("require-extension"));
					if (value != null) raw = value;
				}
			}
			catch (Exception e) {
				LogUtil.log("deploy", "extension", e);
			}
			md.setRequiredExtensions(raw);
			return raw;
		}
	}

	/**
	 * the extensions this extension needs (LDEV-6808), read from the raw header without resolving
	 * anything, the list is cached
	 */
	public List<ExtensionDependencies.Requirement> getRequirements() {
		List<ExtensionDependencies.Requirement> result = requirements;
		if (result == null) requirements = result = ExtensionDependencies.parseRequirements(getRequiredRaw());
		return result;
	}

	/**
	 * the extensions this extension needs (LDEV-6808), declared with the manifest key require-extension,
	 * resolved to extension definitions (this can need the network, use getRequirements for a check).
	 * 
	 * @throws ApplicationException when an entry is malformed
	 */
	public List<ExtensionDefintion> getRequiredExtensions() throws ApplicationException {
		String raw = getRequiredRaw();
		if (StringUtil.isEmpty(raw, true)) return new ArrayList<ExtensionDefintion>();
		List<String> malformed = new ArrayList<String>();
		List<ExtensionDefintion> result = toExtensionDefinitions(raw, malformed);
		if (!malformed.isEmpty()) {
			throw new ApplicationException("The extension [" + getMetadata().getName() + "] has an invalid definition of the required extensions: " + String.join("; ", malformed));
		}
		return result;
	}

	public boolean isOlderThan(ExtensionDefintion ed) {
		if (StringUtil.isEmpty(ed.getVersion(), true)) return false;
		Version reqVersion = VersionImpl.parseOSGi(ed.getVersion(), null);
		if (reqVersion == null) return false;
		Version thisVersion = VersionImpl.parseOSGi(getVersion(), null);
		return thisVersion != null && VersionImpl.compare(thisVersion, reqVersion) < 0;
	}

	public void deployBundles(Config config, boolean load) throws IOException {
		// no we read the content of the zip
		ZipInputStream zis = new ZipInputStream(IOUtil.toBufferedInputStream(extensionFile.getInputStream()));
		ZipEntry entry;
		String path;
		String fileName;
		String type;
		try {
			while ((entry = zis.getNextEntry()) != null) {
				path = entry.getName();
				fileName = fileName(entry);
				type = getMetadata().getType();
				// jars
				if (!entry.isDirectory() && (startsWith(path, type, "jars") || startsWith(path, type, "jar") || startsWith(path, type, "bundles")
						|| startsWith(path, type, "bundle") || startsWith(path, type, "lib") || startsWith(path, type, "libs")) && (StringUtil.endsWithIgnoreCase(path, ".jar"))) {

					ConfigAdmin.updateJar(config, zis, fileName, false, load);
				}

				zis.closeEntry();
			}
		}
		finally {
			IOUtil.close(zis);
		}
	}

	private boolean isJarEntry(ZipEntry entry, String type) {
		String path = entry.getName();
		return !entry.isDirectory() && (startsWith(path, type, "jars") || startsWith(path, type, "jar") || startsWith(path, type, "bundles") || startsWith(path, type, "bundle")
				|| startsWith(path, type, "lib") || startsWith(path, type, "libs")) && (StringUtil.endsWithIgnoreCase(path, ".jar"));
	}

	/**
	 * reads name and version of a bundle from the manifest of a jar, this needs no OSGi provider
	 * 
	 * @return the definition or null if the jar is not a bundle
	 */
	private static BundleDefinition toBundleDefinition(InputStream is) {
		try (ZipInputStream zis = new ZipInputStream(is)) {
			// the manifest is not always one of the first entries of a jar
			ZipEntry e = zis.getNextEntry();
			while (e != null && !"META-INF/MANIFEST.MF".equalsIgnoreCase(e.getName())) {
				e = zis.getNextEntry();
			}
			if (e == null) return null;
			Manifest mf = new Manifest(zis);
			String name = mf.getMainAttributes().getValue("Bundle-SymbolicName");
			if (StringUtil.isEmpty(name, true)) return null;
			// remove directives like ;singleton:=true
			int index = name.indexOf(';');
			if (index != -1) name = name.substring(0, index);
			String version = mf.getMainAttributes().getValue("Bundle-Version");
			return StringUtil.isEmpty(version, true) ? new BundleDefinition(name.trim()) : new BundleDefinition(name.trim(), version.trim());
		}
		catch (Exception e) {
			return null;
		}
	}

	/**
	 * a jar is identified the way OSGi identifies it, so the same bundle with a different file name is
	 * the same jar. A jar that is not a bundle is identified by name and checksum.
	 */
	private static String jarKey(File jar, ZipEntry entry) {
		String id = OSGi.get().getId(jar);
		return id != null ? id : fileName(entry) + ":" + entry.getCrc();
	}

	private static String jarKey(ZipInputStream zis, ZipEntry entry) throws IOException {
		Resource tmp = SystemUtil.getProcessTempDirectory().getRealResource(fileName(entry));
		try {
			IOUtil.copy(zis, tmp, false);
			// the crc is only known after the entry was read
			return jarKey(ResourceUtil.toFile(tmp), entry);
		}
		finally {
			tmp.delete();
		}
	}

	private Set<String> getJarKeys() throws IOException {
		Set<String> keys = new HashSet<String>();
		ZipInputStream zis = new ZipInputStream(IOUtil.toBufferedInputStream(extensionFile.getInputStream()));
		try {
			ZipEntry entry;
			String type = getMetadata().getType();
			while ((entry = zis.getNextEntry()) != null) {
				if (isJarEntry(entry, type)) {
					keys.add(jarKey(zis, entry));
				}
				zis.closeEntry();
			}
		}
		finally {
			IOUtil.closeEL(zis);
		}
		return keys;
	}

	/**
	 * hand the jars of this extension back to OSGi, so it can remove what it no longer needs
	 *
	 * @param keep extensions that stay installed, a jar they contain as well is not handed back
	 */
	public void undeployBundles(Config config, java.util.Collection<RHExtension> keep) {
		ZipInputStream zis = null;
		try {
			Set<String> keepKeys = new HashSet<String>();
			if (keep != null) {
				for (RHExtension other: keep) {
					if (other != null) keepKeys.addAll(other.getJarKeys());
				}
			}
			zis = new ZipInputStream(IOUtil.toBufferedInputStream(extensionFile.getInputStream()));
			ZipEntry entry;
			String type = getMetadata().getType();
			while ((entry = zis.getNextEntry()) != null) {
				if (isJarEntry(entry, type)) {
					Resource tmp = SystemUtil.getProcessTempDirectory().getRealResource(fileName(entry));
					try {
						IOUtil.copy(zis, tmp, false);
						File jar = ResourceUtil.toFile(tmp);
						if (!keepKeys.contains(jarKey(jar, entry))) OSGi.get().uninstall(jar);
					}
					finally {
						tmp.delete();
					}
				}
				zis.closeEntry();
			}
		}
		catch (IOException e) {
			LogUtil.log(config, "extension", e);
		}
		finally {
			IOUtil.closeEL(zis);
		}
	}

	private static Resource[] loadExtensionInstalledFiles(Config config) {
		return ((ConfigPro) config).getExtensionInstalledDir().listResources(new ExtensionResourceFilter("lex"));
	}

	private static Map<String, Resource> loadExtensionAvailableFiles(Config config) {
		if (availableFiles == null) {
			synchronized (SystemUtil.createToken("RHExtension", "availableFiles")) {
				if (availableFiles == null) {
					Resource dir = ((ConfigPro) config).getExtensionAvailableDir();
					availableFiles = new ConcurrentHashMap<>();
					for (Resource res: dir.listResources(new ExtensionResourceFilter("lex"))) {
						availableFiles.put(res.getName(), res);
					}
				}
			}
		}
		return availableFiles;
	}

	public static void resetExtensionInstalledFile(Config config, String id, String version) {
		// String fileName = toHash(id, version, "lex");
		// resetExtensionFile(config, installedFiles, ((ConfigPro) config).getExtensionInstalledDir(),
		// "installedFiles", fileName);
	}

	public static void resetExtensionAvailableFile(Config config, String fileName) {
		resetExtensionFile(config, availableFiles, ((ConfigPro) config).getExtensionAvailableDir(), "availableFiles", fileName);
	}

	private static void resetExtensionFile(Config config, Map<String, Resource> files, Resource dir, String lockName, String name) {
		if (files != null) {
			synchronized (SystemUtil.createToken("RHExtension", lockName)) {
				if (files != null) {
					Resource res = files.get(name);
					// file exist in cache
					if (res != null) {
						// file no longer exist physically
						if (!res.isFile()) {
							files.remove(name);
						}
					}
					// file not exist in cache
					else {
						res = dir.getRealResource(name);
						// file exist physically
						if (res.isFile()) {
							files.put(name, res);
						}
					}
				}
			}
		}
	}

	public static void removeExtensionAvailableFile(Config config, String fileName) throws IOException {
		synchronized (SystemUtil.createToken("RHExtension", "availableFiles")) {
			Resource res = ((ConfigPro) config).getExtensionAvailableDir().getRealResource(fileName);
			if (res.isFile()) res.remove(true);
			if (availableFiles != null) {
				availableFiles.remove(fileName);
			}
		}
	}

	public String getStorageName() {
		if (hasGAV()) {
			return "mvn_" + getGroupId() + "_" + getArtifactId() + "_" + getVersion() + ".lex";
		}
		return getId() + "-" + getVersion() + ".lex";
	}

	public static Resource getMetaDataFile(Config config, String hash) {
		return getExtensionInstalledDir(config).getRealResource(hash + ".obj");
	}

	public static Resource getExtensionInstalledDir(Config config) {
		return ((ConfigPro) config).getExtensionInstalledDir();
	}

	public static void correctExtensions(Config config) throws PageException {
		// MUST use installedExtensions
		Log log = config.getLog("deploy");
		// reduce the amount of extension stored in available
		{
			int max = 2;
			Resource dir = ((ConfigPro) config).getExtensionAvailableDir();
			Resource[] resources = dir.listResources(LEX_FILTER);
			if (resources.length < 60) return;
			Map<String, List<Pair<RHExtension, Resource>>> map = new HashMap<>();
			RHExtension ext;
			List<Pair<RHExtension, Resource>> versions;
			if (resources != null) {
				for (Resource r: resources) {
					ext = getInstance(config, r, log);
					versions = map.get(ext.getStorageName());
					if (versions == null) map.put(ext.getStorageName(), versions = new ArrayList<>());
					versions.add(new Pair<RHExtension, Resource>(ext, r));
				}
			}

			for (Entry<String, List<Pair<RHExtension, Resource>>> entry: map.entrySet()) {
				if (entry.getValue().size() > max) {
					List<Pair<RHExtension, Resource>> list = entry.getValue();
					Collections.sort(list, new Comparator<Pair<RHExtension, Resource>>() {
						@Override
						public int compare(Pair<RHExtension, Resource> l, Pair<RHExtension, Resource> r) {
							try {
								return lucee.loader.util.VersionImpl.compare(lucee.loader.util.VersionImpl.parseVersion(r.getName().getVersion()),
										lucee.loader.util.VersionImpl.parseVersion(l.getName().getVersion()));
							}
							catch (IOException e) {
								return 0;
							}
						}
					});
					int count = 0;
					for (Pair<RHExtension, Resource> pair: list) {
						if (++count > max) {
							if (!pair.getValue().delete()) ResourceUtil.deleteOnExit(pair.getValue());
						}
					}

				}
			}
		}

		if (config instanceof ConfigWebPro) return;
		// extension defined in xml
		RHExtension[] xmlArrExtensions = ((ConfigPro) config).getRHExtensions();
		if (xmlArrExtensions.length == getInstalledExtensions(config).size()) return; // all is OK
		RHExtension ext;
		Map<String, RHExtension> xmlExtensions = new HashMap<>();
		for (int i = 0; i < xmlArrExtensions.length; i++) {
			ext = xmlArrExtensions[i];
			xmlExtensions.put(ext.getStorageName(), ext);
		}

		// Extension defined in filesystem
		Resource[] resources = getExtensionInstalledDir(config).listResources(LEX_FILTER);

		if (resources == null || resources.length == 0) return;
		int rt;
		RHExtension xmlExt;
		ResetFilter filter = new ResetFilter();
		try {
			for (int i = 0; i < resources.length; i++) {
				ext = getInstance(config, resources[i], log);
				xmlExt = xmlExtensions.get(ext.getStorageName());
				if (xmlExt != null && (xmlExt.getVersion() + "").equals(ext.getVersion() + "")) continue;
				rt = ext.getMetadata().getReleaseType();
				ConfigAdmin._updateRHExtension((ConfigPro) config, RHExtension.getInstance(config, resources[i], log), filter, true, true, RHExtension.ACTION_COPY, log);
			}
		}
		finally {
			filter.resetThrowPageException(config);
		}
	}

	public static BundleDefinition[] toBundleDefinitions(String strBundles) {
		if (StringUtil.isEmpty(strBundles, true)) return EMPTY_BD;

		String[] arrStrs = toArray(strBundles);
		BundleDefinition[] arrBDs;
		if (!ArrayUtil.isEmpty(arrStrs)) {
			arrBDs = new BundleDefinition[arrStrs.length];
			int index;
			for (int i = 0; i < arrStrs.length; i++) {
				index = arrStrs[i].indexOf(':');
				if (index == -1) arrBDs[i] = new BundleDefinition(arrStrs[i].trim());
				else {
					try {
						arrBDs[i] = new BundleDefinition(arrStrs[i].substring(0, index).trim(), arrStrs[i].substring(index + 1).trim());
					}
					catch (IOException e) {
						throw new PageRuntimeException(e);// should not happen
					}
				}
			}
		}
		else arrBDs = EMPTY_BD;
		return arrBDs;
	}

	public void populate(Struct el, boolean full) {
		if (!full) {
			el.clear();

			// to we have Maven data
			if (hasGAV()) {
				el.setEL(KeyConstants._maven, new MavenCoordinate(getGroupId(), getArtifactId(), getVersion()).toGAV());
			}
			else {
				// in case the extension has maven info in metadata, we dn't need to define id
				// if ((StringUtil.isEmpty(metadata.getGroupId()) || StringUtil.isEmpty(metadata.getArtifactId())))
				// {
				el.setEL(KeyConstants._id, getId());
				String name = metadata.getName();
				if (!StringUtil.isEmpty(name)) el.setEL(KeyConstants._name, name);
				el.setEL(KeyConstants._version, getVersion());
			}

			return;
		}

		_populate(el, this, null);
	}

	private static String toStringForAttr(String str) {
		if (str == null) return "";
		return str;
	}

	private static String[] toArray(String str) {
		if (StringUtil.isEmpty(str, true)) return new String[0];
		return ListUtil.listToStringArray(str.trim(), ',');
	}

	public static Query toQuery(Config config, List<RHExtension> children, Query qry) throws PageException {
		Log log = ThreadLocalPageContext.getLog(config, "deploy");
		if (qry == null) qry = createQuery();
		Iterator<RHExtension> it = children.iterator();
		while (it.hasNext()) {
			try {
				it.next().populate(qry); // ,i+1
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
				log.error("extension", t);
			}
		}
		return qry;
	}

	public static Query toQuery(Config config, RHExtension[] children, Query qry) throws PageException {
		Log log = ThreadLocalPageContext.getLog(config, "deploy");
		if (qry == null) qry = createQuery();
		if (children != null) {
			for (int i = 0; i < children.length; i++) {
				try {
					if (children[i] != null) children[i].populate(qry); // ,i+1
				}
				catch (Throwable t) {
					ExceptionUtil.rethrowIfNecessary(t);
					log.log(Log.LEVEL_WARN, "extension", t);
				}
			}
		}
		return qry;
	}

	private static Query createQuery() throws DatabaseException {
		return new QueryImpl(new Key[] { KeyConstants._id, KeyConstants._version, KeyConstants._name, KeyConstants._groupId, KeyConstants._artifactId, KeyConstants._symbolicName,
				KeyConstants._type, KeyConstants._buildDate, KeyConstants._description, KeyConstants._image, KeyConstants._releaseType, KeyConstants._trial,
				KeyConstants._categories, KeyConstants._startBundles, KeyConstants._bundles, KeyConstants._flds, KeyConstants._tlds, KeyConstants._tags, KeyConstants._functions,
				KeyConstants._contexts, KeyConstants._webcontexts, KeyConstants._config, KeyConstants._applications, KeyConstants._components, KeyConstants._plugins,
				KeyConstants._eventGateways, KeyConstants._archives }, 0, "Extensions");
	}

	public Struct toStruct() {
		return (Struct) _populate(new StructImpl(), this, null);
	}

	private void populate(Query qry) {
		_populate(new CurrentRow(qry, qry.addRow(), true), this, null);
	}

	private static Collection _populate(Collection coll, RHExtension extMayNull, ExtensionMetadata md) {
		if (md == null) {
			if (extMayNull == null) new IllegalArgumentException("you need to provide an extension or metadata");
			md = extMayNull.getMetadata();
		}
		coll.setEL(KeyConstants._id, md._getId());
		coll.setEL(KeyConstants._name, md.getName());
		coll.setEL(KeyConstants._groupId, extMayNull != null ? extMayNull.getGroupId() : md.getGroupId());
		coll.setEL(KeyConstants._artifactId, extMayNull != null ? extMayNull.getArtifactId() : md.getArtifactId());
		coll.setEL(KeyConstants._name, md.getName());
		coll.setEL(KeyConstants._symbolicName, md.getSymbolicName());
		String img = md.getImage();
		if (StringUtil.isEmpty(img) && extMayNull != null) img = extMayNull.loadImage(md);
		coll.setEL(KeyConstants._image, img);
		coll.setEL(KeyConstants._type, md.getType());
		coll.setEL(KeyConstants._description, StringUtil.emptyIfNull(md.getDescription()));
		DateTime bd = md.getBuiltDate();
		if (bd != null) coll.setEL(KeyConstants._buildDate, Caster.toString(bd, null));

		// core version
		VersionRange minCoreVersion = md.getMinCoreVersion();
		if (minCoreVersion != null) coll.setEL("luceeCoreVersion", toStringForAttr(minCoreVersion.toVersionNumberIfPossible()));
		else coll.removeEL(KeyImpl.init("luceeCoreVersion"));

		// loader version
		if (md.getMinLoaderVersion() > 0) coll.setEL("loaderVersion", Caster.toString(md.getMinLoaderVersion()));
		else coll.removeEL(KeyImpl.init("loaderVersion"));

		coll.setEL(KeyConstants._version, md._getVersion() == null ? null : md._getVersion().toString());
		coll.setEL(KeyConstants._trial, md.isTrial());
		coll.setEL(KeyConstants._releaseType, toReleaseType(md.getReleaseType(), "all"));

		coll.setEL(KeyConstants._jars, toArray(md.getJars()));
		coll.setEL(KeyConstants._flds, toArray(md.getFlds()));
		coll.setEL(KeyConstants._tlds, toArray(md.getTlds()));
		coll.setEL(KeyConstants._functions, toArray(md.getFunctions()));
		coll.setEL(KeyConstants._archives, toArray(md.getArchives()));
		coll.setEL(KeyConstants._tags, toArray(md.getTags()));
		coll.setEL(KeyConstants._contexts, toArray(md.getContexts()));
		coll.setEL(KeyConstants._webcontexts, toArray(md.getWebContexts()));
		coll.setEL(KeyConstants._config, toArray(md.getConfigs()));
		coll.setEL(KeyConstants._eventGateways, toArray(md.getEventGateways()));
		coll.setEL(KeyConstants._categories, toArray(md.getCategories()));
		coll.setEL(KeyConstants._applications, toArray(md.getApplications()));
		coll.setEL(KeyConstants._components, toArray(md.getComponents()));
		coll.setEL(KeyConstants._plugins, toArray(md.getPlugins()));
		coll.setEL(KeyConstants._startBundles, Caster.toBoolean(md.isStartBundles()));
		coll.setEL(KeyImpl.init("requiredExtensions"), extMayNull != null ? extMayNull.getRequiredRaw() : (md.getRequiredExtensions() == null ? "" : md.getRequiredExtensions()));
		coll.setEL(KeyConstants._amf, toArray(md.getAMFs()));
		coll.setEL(KeyConstants._resource, toArray(md.getResources()));
		coll.setEL(KeyConstants._search, toArray(md.getSearchs()));
		coll.setEL(KeyImpl.init("mimeType"), toArray(md.getMimeTypes()));
		coll.setEL(KeyImpl.init("logEngine"), toArray(md.getLogEngines()));
		coll.setEL(KeyImpl.init("httpEngine"), toArray(md.getHttpEngines()));
		coll.setEL(KeyImpl.init("regexEngine"), toArray(md.getRegexEngines()));
		coll.setEL(KeyConstants._orm, toArray(md.getOrms()));
		coll.setEL(KeyConstants._webservice, toArray(md.getWebservices()));
		coll.setEL(KeyConstants._monitor, toArray(md.getMonitors()));
		coll.setEL(KeyConstants._cache, toArray(md.getCaches()));
		coll.setEL(KeyImpl.init("cacheHandler"), toArray(md.getCacheHandlers()));
		coll.setEL(KeyConstants._jdbc, toArray(md.getJdbcs()));
		coll.setEL(KeyImpl.init("startupHook"), toArray(md.getStartupHooks()));
		coll.setEL(KeyConstants._mapping, toArray(md.getMappings()));
		coll.setEL(KeyConstants._maven, MavenUtil.MavenCoordinate.toArray(md.getMaven()));
		coll.setEL(KeyImpl.init("eventGatewayInstances"), toArray(md.getEventGatewayInstances()));

		BundleDefinition[] bfs = md.getBundles();

		if (bfs != null) {
			Query qryBundles = null;
			try {
				qryBundles = new QueryImpl(new Key[] { KeyConstants._name, KeyConstants._version }, bfs == null ? 0 : bfs.length, "bundles");
			}
			catch (DatabaseException e) {}
			if (qryBundles != null) {
				for (int i = 0; i < bfs.length; i++) {
					qryBundles.setAtEL(KeyConstants._name, i + 1, bfs[i].getName());
					if (bfs[i].getVersion() != null) qryBundles.setAtEL(KeyConstants._version, i + 1, bfs[i].getVersionAsString());
				}
			}
			coll.setEL(KeyConstants._bundles, qryBundles);
		}

		return coll;
	}

	private static Array toArray(String[] arr) {
		Array res = Caster.toArray(arr, null);
		if (res != null) return res;
		return new ArrayImpl();
	}

	private static <T> Object toArray(List<Map<String, T>> list) {
		ArrayImpl arr = new ArrayImpl();
		if (list == null || list.isEmpty()) return arr;
		Struct sct;
		for (Map<String, T> map: list) {
			sct = new StructImpl(Struct.TYPE_LINKED);
			for (Entry<String, T> e: map.entrySet()) {
				sct.setEL(KeyImpl.init(e.getKey()), e.getValue());
			}
			arr.appendEL(sct);
		}

		return arr;
	}

	public boolean hasGAV() {
		return (!StringUtil.isEmpty(getGroupId(), true) && !StringUtil.isEmpty(getArtifactId(), true) && !StringUtil.isEmpty(getVersion(), true));
	}

	public String getGroupId() {
		if (coordinate != null && coordinate.groupId != null) {
			return coordinate.groupId;
		}

		// from metadata
		String g = getMetadata().getGroupId();
		if (!StringUtil.isEmpty(g, true)) {
			String a = getMetadata().getArtifactId();
			if (!StringUtil.isEmpty(a, true)) {
				coordinate = new MavenCoordinate(g, a, getVersion());
			}
			return g;
		}

		if (getId() != null) {
			MavenCoordinate tmp = ExtensionProvider.toCoordinate((ConfigPro) config, getId(), true, null);
			if (tmp != null) {
				coordinate = new MavenCoordinate(tmp.groupId, tmp.artifactId, getVersion());
				return coordinate.groupId;
			}
		}

		return g;
	}

	public String getArtifactId() {
		if (coordinate != null && coordinate.artifactId != null) {
			return coordinate.artifactId;
		}

		// from metadata
		String a = getMetadata().getArtifactId();
		if (!StringUtil.isEmpty(a, true)) {
			String g = getMetadata().getGroupId();
			if (!StringUtil.isEmpty(g, true)) {
				coordinate = new MavenCoordinate(g, a, getVersion());
			}
			return a;
		}

		if (getId() != null) {
			MavenCoordinate tmp = ExtensionProvider.toCoordinate(null, getId(), true, null);
			if (tmp != null) {
				coordinate = new MavenCoordinate(tmp.groupId, tmp.artifactId, getVersion());
				return coordinate.artifactId;
			}
		}

		return a;
	}

	public String getId() {
		if (metadata == null && _id != null) return _id;
		return getMetadata()._getId();
	}

	public String getVersion() {
		if (metadata == null && _version != null) return _version;
		if (coordinate != null && coordinate.version != null) {
			return coordinate.version;
		}
		return getMetadata()._getVersion();
	}

	private static Manifest toManifest(Config config, InputStream is, boolean closeStream, Manifest defaultValue) {
		try {
			Charset cs = config.getResourceCharset();
			String str = IOUtil.toString(is, cs);
			if (StringUtil.isEmpty(str, true)) return defaultValue;
			str = str.trim() + "\n";
			return new Manifest(new ByteArrayInputStream(str.getBytes(cs)));
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			return defaultValue;
		}
		finally {
			if (closeStream) IOUtil.closeEL(is);
		}
	}

	/**
	 * loads the logo (META-INF/logo.png) of the extension file on demand and keeps it in the metadata,
	 * so it is not read and Base64 encoded for every extension at startup
	 */
	private String loadImage(ExtensionMetadata md) {
		Resource file = extensionFile;
		if (file == null || !file.isFile()) return null;
		try (ZipFile zip = new ZipFile(ResourceUtil.toFile(file))) {
			java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				if (!entry.isDirectory() && entry.getName().equalsIgnoreCase("META-INF/logo.png")) {
					String img = toBase64(zip.getInputStream(entry), true, null);
					if (!StringUtil.isEmpty(img)) md.setImage(img);
					return img;
				}
			}
		}
		catch (Exception e) {
			LogUtil.log("extension", e);
		}
		return null;
	}

	private static String toBase64(InputStream is, boolean closeStream, String defaultValue) {
		try {
			byte[] bytes = IOUtil.toBytes(is, closeStream);
			if (ArrayUtil.isEmpty(bytes)) return defaultValue;
			return Caster.toB64(bytes, defaultValue);
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			return defaultValue;
		}
	}

	public static List<Map<String, String>> toSettings(Log log, String str) {
		List<Map<String, String>> list = new ArrayList<>();
		_toSettings(list, log, str, true);
		return list;
	}

	public static List<Map<String, Object>> toSettingsObj(Log log, String str) {
		List<Map<String, Object>> list = new ArrayList<>();
		_toSettings(list, log, str, false);
		return list;
	}

	private static void _toSettings(List list, Log log, String str, boolean valueAsString) {
		try {
			Object res = DeserializeJSON.call(null, str);
			// only a single row
			if (!Decision.isArray(res) && Decision.isStruct(res)) {
				_toSetting(list, Caster.toMap(res), valueAsString);
				return;
			}
			// multiple rows
			if (Decision.isArray(res)) {
				List tmpList = Caster.toList(res);
				Iterator it = tmpList.iterator();
				while (it.hasNext()) {
					_toSetting(list, Caster.toMap(it.next()), valueAsString);
				}
				return;
			}

		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			if (log != null) log.error("Extension Installation", t);
			else LogUtil.log((Config) null, "deploy", t, Log.LEVEL_ERROR, "deploy");
		}

		return;
	}

	private static void _toSetting(List list, Map src, boolean valueAsString) throws PageException {
		Entry e;
		Iterator<Entry> it = src.entrySet().iterator();
		Map map = new HashMap();
		while (it.hasNext()) {
			e = it.next();
			map.put(Caster.toString(e.getKey()), valueAsString ? Caster.toString(e.getValue()) : e.getValue());
		}
		list.add(map);
	}

	private static boolean startsWith(String path, String type, String name) {
		return StringUtil.startsWithIgnoreCase(path, name + "/") || StringUtil.startsWithIgnoreCase(path, type + "/" + name + "/");
	}

	private static String fileName(ZipEntry entry) {
		String name = entry.getName();
		int index = name.lastIndexOf('/');
		if (index == -1) return name;
		return name.substring(index + 1);
	}

	private static String subFolder(ZipEntry entry) {
		String name = entry.getName();
		int index = name.indexOf('/');
		if (index == -1) return name;
		return name.substring(index + 1);
	}

	public Resource getExtensionFile() {
		return extensionFile;
	}

	@Override
	public boolean equals(Object objOther) {
		if (objOther == this) return true;

		if (objOther instanceof RHExtension) {
			RHExtension other = (RHExtension) objOther;

			if (other.getGroupId() != null && other.getArtifactId() != null && getGroupId() != null && getArtifactId() != null) {
				return other.getGroupId().equalsIgnoreCase(getGroupId()) && other.getArtifactId().equalsIgnoreCase(getArtifactId());
			}

			if (!getId().equals(other.getId())) return false;
			if (!getMetadata().getName().equals(other.getMetadata().getName())) return false;
			if (!getVersion().equals(other.getVersion())) return false;
			if (getMetadata().isTrial() != other.getMetadata().isTrial()) return false;
			return true;
		}
		if (objOther instanceof ExtensionDefintion) {
			throw new RuntimeException("invalid comparsion use equalTo instead");
		}

		if (objOther instanceof Struct) {
			throw new RuntimeException("invalid comparsion use equalTo instead");
		}

		return false;
	}

	public boolean equalsTo(ExtensionDefintion ed) {

		if (ed.getCoordinate(config, true) != null && getGroupId() != null && getArtifactId() != null && getVersion() != null) {
			return ed.getGroupId().equalsIgnoreCase(getGroupId()) && ed.getArtifactId().equalsIgnoreCase(getArtifactId()) && ed.getVersion().equalsIgnoreCase(getVersion());
		}
		if (ed.getId() == null) {
			return false;
		}

		if (!ed.getId().equalsIgnoreCase(getId())) {
			return false;
		}
		if (ed.getVersion() == null || getVersion() == null) {
			return true;
		}
		return ed.getVersion().equalsIgnoreCase(getVersion());

	}

	public boolean equalsTo(Struct data) {
		// gav
		String gav = Caster.toString(data.get(KeyConstants._maven, null), null);
		if (!StringUtil.isEmpty(gav, true)) {

			if (hasGAV()) {
				return gav.trim().equals(new MavenCoordinate(getGroupId(), getArtifactId(), getVersion()).toGAV());
			}
		}

		// version
		String version = Caster.toString(data.get(KeyConstants._version, null), null);
		if (!getVersion().equals(version)) return false;

		// id
		String id = Caster.toString(data.get(KeyConstants._id, null), null);
		if (!StringUtil.isEmpty(id, true) && !StringUtil.isEmpty(getId())) {
			return id.trim().equals(getId());
		}

		return false;
	}

	public boolean same(Struct data) {
		// gav
		String strGav = Caster.toString(data.get(KeyConstants._maven, null), null);
		if (!StringUtil.isEmpty(strGav, true)) {
			MavenCoordinate coordinate = MavenUtil.toCoordinate(strGav, null);
			if (coordinate != null && hasGAV()) {
				return coordinate.same(new MavenCoordinate(getGroupId(), getArtifactId(), getVersion()));
			}
		}

		// id
		String id = Caster.toString(data.get(KeyConstants._id, null), null);
		if (!StringUtil.isEmpty(id, true) && !StringUtil.isEmpty(getId())) {
			return id.trim().equals(getId());
		}

		return false;
	}

	public boolean same(RHExtension other) {
		if (other == null) return false;
		// gav
		if (other.hasGAV()) {
			MavenCoordinate coordinate = new MavenCoordinate(other.getGroupId(), other.getArtifactId(), other.getVersion());
			if (hasGAV()) {
				return coordinate.same(new MavenCoordinate(getGroupId(), getArtifactId(), getVersion()));
			}

		}

		// id
		String id = other.getId();
		if (!StringUtil.isEmpty(id, true) && !StringUtil.isEmpty(getId())) {
			return id.trim().equals(getId());
		}

		return false;
	}

	public boolean same(ExtensionDefintion other) {
		if (other == null) return false;
		// gav
		MavenCoordinate coordinate = other.getCoordinate(config, false);
		if (coordinate != null) {
			if (hasGAV()) {
				return coordinate.same(new MavenCoordinate(getGroupId(), getArtifactId(), getVersion()));
			}

		}

		// id
		String id = other.getId();
		if (!StringUtil.isEmpty(id, true) && !StringUtil.isEmpty(getId())) {
			return id.trim().equals(getId());
		}

		return false;
	}

	public static String toReleaseType(int releaseType, String defaultValue) {
		if (releaseType == RELEASE_TYPE_WEB) return "web";
		if (releaseType == RELEASE_TYPE_SERVER) return "server";
		if (releaseType == RELEASE_TYPE_ALL) return "all";
		return defaultValue;
	}

	public static int toReleaseType(String releaseType, int defaultValue) {
		if ("web".equalsIgnoreCase(releaseType)) return RELEASE_TYPE_WEB;
		if ("server".equalsIgnoreCase(releaseType)) return RELEASE_TYPE_SERVER;
		if ("all".equalsIgnoreCase(releaseType)) return RELEASE_TYPE_ALL;
		if ("both".equalsIgnoreCase(releaseType)) return RELEASE_TYPE_ALL;
		return defaultValue;
	}

	public static List<ExtensionDefintion> toExtensionDefinitions(String str) {
		List<String> malformed = new ArrayList<String>();
		List<String> unresolved = new ArrayList<String>();
		List<ExtensionDefintion> rtn = toExtensionDefinitions(str, malformed, unresolved);
		for (String m: malformed) {
			LogUtil.log(Log.LEVEL_ERROR, "deploy", "extension", "Ignoring the malformed extension definition " + m);
		}
		// LDEV-7211 a valid definition that only could not be resolved is not malformed
		for (String u: unresolved) {
			LogUtil.log(Log.LEVEL_WARN, "deploy", "extension", "Could not resolve the required extension [" + u + "] (no network access or no Maven endpoint for it?)");
		}
		return rtn;
	}

	/**
	 * LDEV-5272 same as toExtensionDefinitions(String), but entries that cannot be turned into an
	 * extension definition are not silently dropped, a description of every one of them is added to
	 * the malformed list
	 * 
	 * @param str comma separated list of extension definitions
	 * @param malformed receives a description of every entry that could not be parsed
	 */
	public static List<ExtensionDefintion> toExtensionDefinitions(String str, List<String> malformed) {
		return toExtensionDefinitions(str, malformed, null);
	}

	/**
	 * LDEV-7211 same as toExtensionDefinitions(String, List), valid Maven coordinates that could not be
	 * resolved (for example without network access) are added to unresolved instead of malformed. When
	 * unresolved is null, they are added to malformed with that reason.
	 */
	public static List<ExtensionDefintion> toExtensionDefinitions(String str, List<String> malformed, List<String> unresolved) {
		// first we split the list
		List<ExtensionDefintion> rtn = new ArrayList<ExtensionDefintion>();
		if (StringUtil.isEmpty(str)) return rtn;

		String[] arr = ListUtil.trimItems(ListUtil.listToStringArray(str, ','));
		if (ArrayUtil.isEmpty(arr)) return rtn;
		ExtensionDefintion ed;
		ExtensionProvider.LocalLEXIndex localIndex = new ExtensionProvider.LocalLEXIndex(); // LDEV-7211 read the local extension files once
		boolean[] isUnresolved = new boolean[1];
		for (int i = 0; i < arr.length; i++) {
			if (StringUtil.isEmpty(arr[i], true)) continue; // an empty entry (for example a trailing comma) is not an extension
			int reported = malformed == null ? 0 : malformed.size();
			isUnresolved[0] = false;
			ed = toExtensionDefinition(arr[i], malformed, localIndex, isUnresolved);
			if (ed != null) rtn.add(ed);
			else if (isUnresolved[0] && (malformed == null || malformed.size() == reported)) {
				if (unresolved != null) unresolved.add(arr[i]);
				else if (malformed != null) malformed.add(describeMalformed(arr[i], "the extension could not be resolved (no network access or no Maven endpoint for it?)"));
			}
			else if (malformed != null && malformed.size() == reported) {
				malformed.add(describeMalformed(arr[i], "it is not a valid extension id, maven coordinate or extension file, or the extension could not be resolved"));
			}
		}
		return rtn;
	}

	private static String describeMalformed(String entry, String reason) {
		return "[" + entry + "]: " + reason;
	}

	/**
	 * Parses a single extension definition. For a Maven coordinate that is not matched by filename, this may
	 * scan {@code extensions/available}; callers in a loop should use {@link #toExtensionDefinitions(String)}
	 * or its overloads so the directory is indexed once.
	 */
	// TODO call public static ExtensionDefintion toExtensionDefinition(String id, Map<String, String>
	// data)
	public static ExtensionDefintion toExtensionDefinition(String s) {
		return toExtensionDefinition(s, null, null, null);
	}

	/**
	 * @param localIndex index of the local extension directory shared by the entries of a list, can be null
	 * @param isUnresolved when not null, [0] is set to true when the entry is a valid Maven coordinate that
	 *            could not be resolved
	 */
	private static ExtensionDefintion toExtensionDefinition(String s, List<String> malformed, ExtensionProvider.LocalLEXIndex localIndex, boolean[] isUnresolved) {
		if (StringUtil.isEmpty(s, true)) return null;
		s = s.trim();
		String entry = s;

		String[] arrr;
		int index;
		arrr = ListUtil.trimItems(ListUtil.listToStringArray(s, ';'));
		ExtensionDefintion ed = new ExtensionDefintion();
		String name;
		Resource res;
		ConfigServer c = ThreadLocalPageContext.getConfigServer();
		Log log = c.getLog("deploy");
		MavenCoordinate coordinate = null;
		for (String ss: arrr) {
			res = null;
			// group:artifact:version:lite, "lite" only tells the build to bundle the lite version of the extension
			if (ss.length() > 5 && ss.regionMatches(true, ss.length() - 5, ":lite", 0, 5) && ss.chars().filter(ch -> ch == ':').count() == 3) ss = ss.substring(0, ss.length() - 5);
			index = ss.indexOf('=');
			if (index != -1) {
				name = ss.substring(0, index).trim();
				ed.setParam(name, ss.substring(index + 1).trim());
				if ("path".equalsIgnoreCase(name) && c != null) {
					res = ResourceUtil.toResourceExisting(c, ss.substring(index + 1).trim(), null);
				}
			}
			// gradle style maven
			else if (ed.getId() == null && (coordinate = MavenUtil.toCoordinate(ss, null)) != null) {
				ExtensionDefintion tmp = null;
				try {
					tmp = ExtensionProvider.getInstance(c, coordinate.groupId).toExtensionDefintion(c, coordinate, true, localIndex);
				}
				catch (Exception e) {
					LogUtil.log("deploy", "extension", e, Log.LEVEL_DEBUG);
				}
				if (tmp != null) ed = tmp;
				else if (isUnresolved != null) isUnresolved[0] = true;
			}
			else if (ed.getId() == null || Decision.isUUId(ed.getId())) {
				if (c == null || Decision.isUUId(ss) || (res = ResourceUtil.toResourceExisting(c, ss.trim(), null)) == null) ed.setId(ss);
			}

			if (res != null && res.isFile()) {

				Resource trgDir = c.getLocalExtensionProviderDirectory();
				Resource trg = trgDir.getRealResource(res.getName());
				if (!res.equals(trg) && !trg.isFile()) {
					try {
						IOUtil.copy(res, trg);
					}
					catch (IOException e) {
						LogUtil.log("deploy", "extension", e);
						if (malformed != null) malformed.add(describeMalformed(entry, "failed to copy the extension file [" + res + "]: " + e.getMessage()));
					}
				}
				if (!trg.isFile()) continue;

				try {
					return getInstance(c, trg, log).toExtensionDefinition();
				}
				catch (Exception e) {
					LogUtil.log("deploy", "extension", e);
					if (malformed != null) malformed.add(describeMalformed(entry, "failed to read the extension file [" + trg + "]: " + e.getMessage()));
				}
			}
		}
		return StringUtil.isEmpty(ed.getId(), true) ? null : ed;
	}

	public static ExtensionDefintion toExtensionDefinition(Config config, Map<String, String> data) throws ApplicationException {
		if (data == null || data.size() == 0) return null;

		ExtensionDefintion ed = new ExtensionDefintion();

		// String id = ConfigFactoryImpl.getAttr(config, data, KeyConstants._id);

		String name, value;
		Resource res;
		config = ThreadLocalPageContext.getConfig(config);
		Log log = config.getLog("deploy");

		for (Entry<String, String> entry: data.entrySet()) {
			name = entry.getKey().trim();
			value = entry.getValue().trim();

			ed.setParam(name, value);

			// id
			if ("id".equalsIgnoreCase(name)) {
				if (Decision.isUUId(value)) {
					ed.setId(value);
				}
			}

			// maven
			else if ("maven".equalsIgnoreCase(name) || "mvn".equalsIgnoreCase(name)) {
				MavenCoordinate coordinate = MavenUtil.toCoordinate(value, null);
				if (coordinate != null) ed.setCoordinate(coordinate);
			}

			// source
			else if ("path".equalsIgnoreCase(name) || "url".equalsIgnoreCase(name) || "resource".equalsIgnoreCase(name)) {
				String path = toResourcePath(config, value);
				res = ResourceUtil.toResourceExisting(config, path, null);
				// LDEV-6745 an explicitly defined source has to exist, we do not silently fall back to a download
				if (res == null || !res.isFile()) {
					String id = getValueIgnoreCase(data, "id");
					String version = getValueIgnoreCase(data, "version");
					// already installed in that version, we keep it
					if (!StringUtil.isEmpty(id, true) && !StringUtil.isEmpty(version, true) && isInstalled(config, id.trim(), version.trim())) {
						if (log != null) log.error("extension",
								"the " + name + " [" + path + "] defined for the extension [" + id.trim() + "] does not exist, keep the already installed version [" + version.trim() + "]");
					}
					else {
						throw new ApplicationException("the " + name + " [" + path + "] defined for the extension [" + (StringUtil.isEmpty(id, true) ? "" : id.trim()) + "] does not exist");
					}
				}
				else {
					ed.setSource(config, res);
					if (ed.getId() == null) {

						Resource trgDir = config.getLocalExtensionProviderDirectory();
						Resource trg = trgDir.getRealResource(res.getName());
						if (!res.equals(trg) && !trg.isFile()) {
							try {
								IOUtil.copy(res, trg);
							}
							catch (IOException e) {
								e.printStackTrace();
							}
						}
						if (!trg.isFile()) continue;

						try {
							return getInstance(config, trg, log).toExtensionDefinition();
						}
						catch (Exception e) {
							e.printStackTrace();
						}
					}
				}
			}
		}
		if (ed.getId() == null && ed.getCoordinate(config, false) == null) return null;
		return ed;

	}

	/**
	 * resolves placeholders like {system:...}, {env:...} and path placeholders like {lucee-server}
	 */
	public static String toResourcePath(Config config, String path) {
		path = path.trim();
		config = ThreadLocalPageContext.getConfig(config);
		if (config == null) return path;
		path = ((ConfigPro) config).replacePlaceHolder(path);
		return ConfigUtil.replacePlaceholder(path, config);
	}

	/**
	 * LDEV-6745 is the extension with the given id installed in the given version
	 */
	public static boolean isInstalled(Config config, String id, String version) {
		for (RHExtensionCollection.Entry entry: getInstalledExtensions(config)) {
			RHExtension ext = entry.getRHExtension();
			if (ext != null && id.equalsIgnoreCase(ext.getId()) && version.equalsIgnoreCase(ext.getVersion())) return true;
		}
		return false;
	}

	private static String getValueIgnoreCase(Map<String, String> data, String name) {
		for (Entry<String, String> e: data.entrySet()) {
			if (name.equalsIgnoreCase(e.getKey().trim())) return e.getValue();
		}
		return null;
	}

	public static List<RHExtension> toRHExtensions(Config config, List<ExtensionDefintion> eds) throws PageException {
		try {
			final List<RHExtension> rtn = new ArrayList<RHExtension>();
			Iterator<ExtensionDefintion> it = eds.iterator();
			ExtensionDefintion ed;
			while (it.hasNext()) {
				ed = it.next();
				if (ed != null) rtn.add(ed.toRHExtension(config));
			}
			return rtn;
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	public static class InvalidVersion extends ApplicationException {

		private static final long serialVersionUID = 8561299058941139724L;

		public InvalidVersion(String message) {
			super(message);
		}

	}

	public ExtensionDefintion toExtensionDefinition() {
		if (edExtended == null) {
			ExtensionDefintion ed;
			if (edInit == null) {
				ed = new ExtensionDefintion(this);
				ed.setId(getId());
				ed.setParam("version", getVersion());
				if (hasGAV()) {
					ed.setCoordinate(new MavenCoordinate(getGroupId(), getArtifactId(), getVersion()));
				}

			}
			else {
				ed = edInit;
				if (ed.getId() == null) ed.setId(getId());
				if (ed.getVersion() == null) ed.setParam("version", getVersion());
				if (ed.getCoordinate(config, false) == null) {
					ed.setCoordinate(new MavenCoordinate(getGroupId(), getArtifactId(), getVersion()));
				}
			}
			if (extensionFile != null) ed.setSource(null, extensionFile);

			edExtended = ed;
		}

		return edExtended;
	}

	@Override
	public String toString() {
		return toExtensionDefinition().toString();
	}

	public static void removeDuplicates(Array arrExtensions) throws PageException, IOException {
		Iterator<Entry<Key, Object>> it = arrExtensions.entryIterator();
		Entry<Key, Object> e;
		Struct child;
		String id, version;
		Map<String, Pair<Version, Key>> existing = new HashMap<>();
		List<Integer> toremove = null;
		Pair<Version, Key> pair;
		while (it.hasNext()) {
			e = it.next();
			child = Caster.toStruct(e.getValue(), null);
			if (child == null) continue;
			id = Caster.toString(child.get(KeyConstants._id, null), null);
			if (StringUtil.isEmpty(id)) continue;
			pair = existing.get(id);
			version = Caster.toString(child.get(KeyConstants._version, null), null);
			if (StringUtil.isEmpty(version)) continue;
			Version nv = VersionImpl.parseOSGi(version, null);
			if (nv == null) {
				LogUtil.log(Log.LEVEL_WARN, "extension", "ignoring the version [" + version + "] of the extension [" + id + "], it is invalid");
				continue;
			}
			if (pair != null) {
				if (toremove == null) toremove = new ArrayList<>();
				toremove.add(Caster.toInteger((VersionImpl.compare(pair.getName(), nv) > 0) ? e.getKey() : pair.getValue()));

			}
			existing.put(id, new Pair<Version, Key>(nv, e.getKey()));
		}

		if (toremove != null) {
			int[] removes = ArrayUtil.toIntArray(toremove);
			Arrays.sort(removes);
			for (int i = removes.length - 1; i >= 0; i--) {
				arrExtensions.removeE(removes[i]);
			}
		}
	}

	public void delete(ConfigPro config, Log log) throws IOException {

		if (extensionFile != null) {
			collection.removeByHash(hash(extensionFile));

			Resource available = config.getExtensionAvailableDir().getRealResource(extensionFile.getName());
			if (!available.exists()) {
				extensionFile.moveTo(available);
				if (!doInitAvailable) {
					getInstance(config, available, log);
				}
			}
			extensionFile = available;
			installed = false;
		}
	}

	public static void removeDisabled(Array arrExtensions) throws PageException {
		Iterator<Entry<Key, Object>> it = arrExtensions.entryIterator();
		Entry<Key, Object> e;
		Struct child;
		boolean enabled;
		List<Integer> toremove = null;
		while (it.hasNext()) {
			e = it.next();
			child = Caster.toStruct(e.getValue(), null);
			if (child == null) continue;
			enabled = Caster.toBooleanValue(child.get(KeyConstants._enabled, null), true);
			if (!enabled) {
				if (toremove == null) toremove = new ArrayList<>();
				toremove.add(Caster.toInteger(e.getKey()));
			}
		}

		if (toremove != null) {
			int[] removes = ArrayUtil.toIntArray(toremove);
			Arrays.sort(removes);
			for (int i = removes.length - 1; i >= 0; i--) {
				arrExtensions.removeE(removes[i]);
			}
		}
	}
}
