package lucee.runtime.config;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.Serializable;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;

import lucee.runtime.config.maven.Version;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lucee.commons.collection.MapFactory;
import lucee.commons.digest.HashUtil;
import lucee.commons.io.SystemUtil;
import lucee.commons.io.cache.Cache;
import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogEngine;
import lucee.commons.io.log.LogUtil;
import lucee.commons.io.res.Resource;
import lucee.commons.io.res.ResourceProvider;
import lucee.commons.io.res.ResourcesImpl;
import lucee.commons.io.res.ResourcesImpl.InnerResourceProviderFactory;
import lucee.commons.io.res.util.ResourceUtil;
import lucee.commons.lang.CharsetX;
import lucee.commons.lang.PhysicalClassLoader;
import lucee.commons.lang.types.RefBoolean;
import lucee.commons.lock.KeyLock;
import lucee.loader.engine.CFMLEngine;
import lucee.runtime.CFMLFactory;
import lucee.runtime.CFMLFactoryImpl;
import lucee.runtime.CIPage;
import lucee.runtime.ComponentImpl;
import lucee.runtime.ComponentPageImpl;
import lucee.runtime.Mapping;
import lucee.runtime.MappingImpl;
import lucee.runtime.PageContext;
import lucee.runtime.PageSource;
import lucee.runtime.ai.AIEngine;
import lucee.runtime.ai.AIEnginePool;
import lucee.runtime.cache.CacheConnection;
import lucee.runtime.cache.tag.CacheHandler;
import lucee.runtime.cache.tag.CacheHandlerCollection;
import lucee.runtime.cfx.CFXTagPool;
import lucee.runtime.compiler.CFMLCompilerImpl;
import lucee.runtime.component.ImportDefintion;
import lucee.runtime.config.gateway.GatewayMap;
import lucee.runtime.config.maven.MavenUpdateProvider.Repository;
import lucee.runtime.customtag.InitFile;
import lucee.runtime.db.ClassDefinition;
import lucee.runtime.db.DataSource;
import lucee.runtime.db.JDBCDriver;
import lucee.runtime.debug.DebuggerPool;
import lucee.runtime.dump.DumpWriter;
import lucee.runtime.dump.DumpWriterEntry;
import lucee.runtime.engine.ExecutionLogFactory;
import lucee.runtime.engine.ThreadQueue;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.DatabaseException;
import lucee.runtime.exp.DeprecatedException;
import lucee.runtime.exp.ExpressionException;
import lucee.runtime.exp.PageException;
import lucee.runtime.exp.PageRuntimeException;
import lucee.runtime.exp.SecurityException;
import lucee.runtime.extension.Extension;
import lucee.runtime.extension.ExtensionDefintion;
import lucee.runtime.extension.ExtensionProvider;
import lucee.runtime.extension.RHExtension;
import lucee.runtime.gateway.GatewayEngine;
import lucee.runtime.listener.ApplicationListener;
import lucee.runtime.listener.JavaSettings;
import lucee.runtime.lock.LockManager;
import lucee.runtime.monitor.ActionMonitor;
import lucee.runtime.monitor.ActionMonitorCollector;
import lucee.runtime.monitor.IntervallMonitor;
import lucee.runtime.monitor.RequestMonitor;
import lucee.runtime.net.amf.AMFEngine;
import lucee.runtime.net.http.ReqRspUtil;
import lucee.runtime.net.mail.Server;
import lucee.runtime.net.proxy.ProxyData;
import lucee.runtime.net.rpc.WSHandler;
import lucee.runtime.op.Caster;
import lucee.runtime.orm.ORMConfiguration;
import lucee.runtime.orm.ORMEngine;
import lucee.runtime.osgi.BundleDefinition;
import lucee.runtime.regex.Regex;
import lucee.runtime.rest.RestSettings;
import lucee.runtime.schedule.Scheduler;
import lucee.runtime.search.SearchEngine;
import lucee.runtime.security.SecretProvider;
import lucee.runtime.security.SecurityManager;
import lucee.runtime.spooler.SpoolerEngine;
import lucee.runtime.tag.TagHandlerPool;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.UDF;
import lucee.runtime.type.dt.TimeSpan;
import lucee.runtime.type.scope.Cluster;
import lucee.runtime.writer.CFMLWriter;
import lucee.transformer.library.function.FunctionLib;
import lucee.transformer.library.tag.TagLib;

public final class ConfigWebImpl implements ConfigWebPro {

	private ConfigServerImpl cs;
	private ConfigWebHelper helper;
	private ServletConfig config;
	private CFMLFactoryImpl factory;
	private SCCWIdentificationWeb id;
	private String _id;
	private Resource rootDir;

	private Map<Key, String> placeHolderdata;
	private boolean insidePlaceHolder;
	private Mapping[] mappings;
	private ComponentPathCache componentPathCache = new ComponentPathCache();
	private Map<String, Log> logs = new ConcurrentHashMap<>();
	private lucee.runtime.rest.Mapping[] restMappings;
	private VirtualDirectoryManager virtualDirectoryManager;

	private Map<String, Mapping> existing = MapFactory.<String, Mapping>getConcurrentMap();

	public ConfigWebImpl(CFMLFactoryImpl factory, ConfigServerImpl cs, ServletConfig config) {
		setInstance(factory, cs, config, false);
	}

	public ConfigWebPro setInstance(CFMLFactoryImpl factory, ConfigServerImpl cs, ServletConfig config, boolean reload) {
		this.id = null;
		this.factory = factory;
		this.cs = cs;
		this.config = config;
		helper = new ConfigWebHelper(cs, this);
		this.virtualDirectoryManager = new VirtualDirectoryManager(this);

		if (reload) reload();
		return this;
	}

	public void updatePassword(boolean server, Password passwordOld, Password passwordNew) throws PageException {
		try {
			PasswordImpl.updatePassword(cs, passwordOld, passwordNew);
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	private Map<Key, String> getPlaceHolderData() {
		if (placeHolderdata == null) {
			synchronized (SystemUtil.createToken("configweb", "placeHolderdata")) {
				if (placeHolderdata == null) {
					if (insidePlaceHolder) return new HashMap<>();
					insidePlaceHolder = true;
					try {
						Map<Key, String> data = new HashMap<>(cs.getPlaceHolderData());

						data.put(KeyImpl.init("web-root"), getRootDirectory().getAbsolutePath());
						data.put(KeyImpl.init("web-root-dir"), getRootDirectory().getAbsolutePath());
						data.put(KeyImpl.init("web-root-directory"), getRootDirectory().getAbsolutePath());
						data.put(KeyImpl.init("lucee-server"), this.getConfigServerDir().getAbsolutePath());
						data.put(KeyImpl.init("lucee-server-dir"), this.getConfigServerDir().getAbsolutePath());
						data.put(KeyImpl.init("lucee-server-directory"), this.getConfigServerDir().getAbsolutePath());

						placeHolderdata = Collections.unmodifiableMap(data);
					}
					finally {
						insidePlaceHolder = false;
					}
				}
			}
		}
		return placeHolderdata;
	}

	@Override
	public String replacePlaceHolder(String str) {
		return ConfigUtil.replacePlaceHolder(this, str, getPlaceHolderData());
	}

	@Override
	public String replacePlaceHolder(String str, Map<Key, String> customPlaceHolderData) {
		return ConfigUtil.replacePlaceHolder(this, str, customPlaceHolderData != null ? ConfigUtil.merge(getPlaceHolderData(), customPlaceHolderData) : getPlaceHolderData());
	}

	@Override
	public PageSource getPageSource(Mapping[] mappings, String realPath, boolean onlyTopLevel) {
		throw new PageRuntimeException(new DeprecatedException("method not supported"));
	}

	@Override
	public PageSource getPageSourceExisting(PageContext pc, Mapping[] mappings, String realPath, boolean onlyTopLevel, boolean useSpecialMappings, boolean useDefaultMapping,
			boolean onlyPhysicalExisting) {
		return ConfigUtil.getPageSourceExisting(pc, this, mappings, realPath, onlyTopLevel, useSpecialMappings, useDefaultMapping, onlyPhysicalExisting);
	}

	@Override
	public PageSource[] getPageSources(PageContext pc, Mapping[] mappings, String realPath, boolean onlyTopLevel, boolean useSpecialMappings, boolean useDefaultMapping) {
		return ConfigUtil.getPageSources(pc, this, mappings, realPath, onlyTopLevel, useSpecialMappings, useDefaultMapping, false, cs.getOnlyFirstMatch());
	}

	@Override
	public PageSource[] getPageSources(PageContext pc, Mapping[] mappings, String realPath, boolean onlyTopLevel, boolean useSpecialMappings, boolean useDefaultMapping,
			boolean useComponentMappings) {
		return ConfigUtil.getPageSources(pc, this, mappings, realPath, onlyTopLevel, useSpecialMappings, useDefaultMapping, useComponentMappings, cs.getOnlyFirstMatch());
	}

	@Override
	public Resource getRootDirectory() {
		if (rootDir == null) {
			synchronized (SystemUtil.createToken("ConfigWebImpl", "getRootDirectory")) {
				if (rootDir == null) {
					ResourceProvider frp = ResourcesImpl.getFileResourceProvider();
					this.rootDir = frp.getResource(ReqRspUtil.getRootPath(config.getServletContext()));

					// Fix for tomcat
					if (this.rootDir.getName().equals(".") || this.rootDir.getName().equals("..")) this.rootDir = this.rootDir.getParentResource();
				}
			}
		}
		return rootDir;
	}

	@Override
	public SecurityManager getSecurityManager() {
		return cs.getSecurityManager(getRootDirectory());
	}

	@Override
	public void reset() {
		helper.reset();
		cs.reset();
	}

	// FYI used by Extensions, do not remove
	public Mapping getApplicationMapping(String virtual, String physical) {
		return getApplicationMapping("application", virtual, physical, null, true, false);
	}

	public void reload() {
		synchronized (this) {
			if (mappings != null) {
				// MUST 7 is that needed?
				ConfigFactoryImpl.flushPageSourcePool(mappings);
				// resetMappings(false);// MUST 7 is that needed?
			}
		}
	}

	@Override
	public Mapping[] getMappings() {
		if (mappings == null) {
			synchronized (SystemUtil.createToken("ConfigWebImpl", "getMappings")) {
				if (mappings == null) {
					Mapping[] serverMappings = cs.getMappings();
					// Mapping
					Map<String, Mapping> mappings = MapFactory.<String, Mapping>getConcurrentMap(serverMappings.length + 1);
					boolean finished = false;
					String str;
					boolean cloneIt;
					Mapping ex;
					for (Mapping m: serverMappings) {
						if ("/".equals(m.getVirtual())) finished = true;
						cloneIt = false;
						str = m.getStrPhysical();
						if (str != null && str.indexOf('{') != -1) cloneIt = true;
						if (!cloneIt) {
							str = m.getStrArchive();
							if (str != null && str.indexOf('{') != -1) cloneIt = true;
						}
						m = cloneIt ? ((MappingImpl) m).cloneReadOnly(this) : m;

						ex = this.existing.get(m.getVirtualLowerCase());
						if (ex != null && ex.equals(m)) {
							mappings.put(ex.getVirtualLowerCase(), ex);
						}
						else {
							mappings.put(m.getVirtualLowerCase(), m);
							this.existing.put(m.getVirtualLowerCase(), m);
						}
					}
					if (!finished) {
						Mapping m;
						if (ResourceUtil.isUNCPath(getRootDirectory().getPath())) {
							m = new MappingImpl(this, "/", getRootDirectory().getPath(), null, ConfigPro.INSPECT_UNDEFINED, ConfigPro.INSPECT_INTERVAL_UNDEFINED,
									ConfigPro.INSPECT_INTERVAL_UNDEFINED, true, true, true, true, false, false, null, -1, -1);
						}
						else {
							m = new MappingImpl(this, "/", "/", null, ConfigPro.INSPECT_UNDEFINED, ConfigPro.INSPECT_INTERVAL_UNDEFINED, ConfigPro.INSPECT_INTERVAL_UNDEFINED, true,
									true, true, true, false, false, null, -1, -1);
						}

						ex = this.existing.get("/");
						if (ex != null && ex.equals(m)) {
							mappings.put("/", ex);
						}
						else {
							mappings.put("/", m);
							this.existing.put(m.getVirtualLowerCase(), m);
						}
					}
					this.mappings = ConfigUtil.sort(mappings.values().toArray(new Mapping[mappings.size()]));
				}
			}
		}
		return mappings;
	}

	@Override
	public ConfigWebImpl resetMappings() {
		// the server mappings are cached independently (e.g. admin actions read them directly), so they always have to be reset,
		// even when the web mappings were never loaded, otherwise a mapping just added stays invisible
		cs.resetMappings();
		if (mappings != null) {
			synchronized (SystemUtil.createToken("ConfigWebImpl", "getMappings")) {
				if (mappings != null) {
					ConfigFactoryImpl.flushPageSourcePool(mappings);
					mappings = null;
				}
			}
		}
		return this;
	}

	@Override
	public lucee.runtime.rest.Mapping[] getRestMappings() {
		if (restMappings == null) {
			synchronized (SystemUtil.createToken("ConfigWebImpl", "getRestMappings")) {
				if (restMappings == null) createRestMapping();
			}
		}
		return restMappings;
	}

	@Override
	public ConfigWebImpl resetRestMappings() {
		if (restMappings != null) {
			synchronized (SystemUtil.createToken("ConfigWebImpl", "getRestMappings")) {
				if (restMappings != null) {
					restMappings = null;
					cs.resetRestMappings();
				}
			}
		}
		return this;
	}

	private void createRestMapping() {
		Map<String, lucee.runtime.rest.Mapping> mappings = MapFactory.<String, lucee.runtime.rest.Mapping>getConcurrentMap();
		lucee.runtime.rest.Mapping[] sm = cs.getRestMappings();
		lucee.runtime.rest.Mapping tmp;
		if (sm != null) {
			for (int i = 0; i < sm.length; i++) {
				try {
					// if (!sm[i].isHidden()) {
					tmp = sm[i].duplicate(this, Boolean.TRUE);
					mappings.put(tmp.getVirtual(), tmp);
					// }
				}
				catch (Exception e) {

				}
			}
		}
		this.restMappings = mappings.values().toArray(new lucee.runtime.rest.Mapping[mappings.size()]);
	}

	@Override
	public String getId() {
		if (_id == null) {
			URL url = getFactory().getURL();
			String tmp = HashUtil.create64BitHashAsString(url + ":" + Caster.toString(getRootDirectory().getAbsolutePath()), Character.MAX_RADIX);
			if (url == null) return tmp;
			_id = tmp;
		}
		return _id;
	}
	/////////////// methods defined in ServletConfig

	@Override
	public String getInitParameter(String name) {
		return config.getInitParameter(name);
	}

	@Override
	public Enumeration<String> getInitParameterNames() {
		return config.getInitParameterNames();
	}

	@Override
	public ServletContext getServletContext() {
		return config.getServletContext();
	}

	@Override
	public String getServletName() {
		return config.getServletName();
	}
	/////////////// methods defined in ConfigWeb[Pro]

	@Override
	public Resource[] getResources(PageContext pc, Mapping[] mappings, String realPath, boolean onlyTopLevel, boolean useSpecialMappings, boolean useDefaultMapping,
			boolean useComponentMappings, boolean onlyFirstMatch) {
		return ConfigUtil.getResources(pc, this, mappings, realPath, onlyTopLevel, useSpecialMappings, useDefaultMapping, useComponentMappings, onlyFirstMatch);
	}

	@Override
	public PageSource toPageSource(Mapping[] mappings, Resource res, PageSource defaultValue) {
		return ConfigUtil.toPageSource(this, mappings, res, defaultValue);
	}

	@Override
	public CIPage getComponentPathCache(PageContext pc, String pathWithCFC) throws PageException {
		return componentPathCache.getPage(pc, pathWithCFC);
	}

	@Override
	public void putComponentPathCache(String pathWithCFC, PageSource ps) {
		componentPathCache.put(pathWithCFC, ps);
	}

	@Override
	public Struct listComponentPathCache() {
		return componentPathCache.list();
	}

	@Override
	public void clearComponentPathCache() {
		componentPathCache.clear();
	}

	@Override
	public AMFEngine getAMFEngine() {
		return helper.getAMFEngine();
	}

	@Override
	public ConfigServer getConfigServer(Password password) throws PageException {
		cs.checkAccess(password);
		return cs;
	}

	@Override
	public CFMLFactory getFactory() {
		return factory;
	}

	@Override
	public String getLabel() {
		return helper.getLabel();
	}

	@Override
	public LockManager getLockManager() {
		return helper.getLockManager();
	}

	@Override
	public SearchEngine getSearchEngine(PageContext pc) throws PageException {
		return helper.getSearchEngine(pc);
	}

	@Override
	public CFMLWriter getWriter(PageContext pc, HttpServletRequest req, HttpServletResponse rsp) {
		return getCFMLWriter(pc, req, rsp);
	}

	@Override
	public Mapping getApplicationMapping(String type, String virtual, String physical, String archive, boolean physicalFirst, boolean ignoreVirtual) {
		return getApplicationMapping(type, virtual, physical, archive, physicalFirst, ignoreVirtual, true, true);
	}

	@Override
	public GatewayEngine getGatewayEngine() throws PageException {
		return helper.getGatewayEngineImpl(getGatewayEntries());
	}

	@Override
	public WSHandler getWSHandler() throws PageException {
		return helper.getWSHandler();
	}

	@Override
	public CFMLCompilerImpl getCompiler() {
		return helper.getCompiler();
	}

	@Override
	public Mapping getApplicationMapping(String type, String virtual, String physical, String archive, boolean physicalFirst, boolean ignoreVirtual,
			boolean checkPhysicalFromWebroot, boolean checkArchiveFromWebroot) {
		return helper.getApplicationMapping(type, virtual, physical, archive, physicalFirst, ignoreVirtual, checkPhysicalFromWebroot, checkArchiveFromWebroot);
	}

	@Override
	public Mapping[] getApplicationMappings() {
		return helper.getApplicationMappings();
	}

	@Override
	public boolean isApplicationMapping(Mapping mapping) {
		return helper.isApplicationMapping(mapping);
	}

	@Override
	public CIPage getBaseComponentPage(PageContext pc) throws PageException {
		return helper.getBaseComponentPage(pc);
	}

	@Override
	public ComponentImpl getBaseComponentInstance(PageContext pc, ComponentPageImpl exclude, boolean executeConstr) throws PageException {
		return helper.getBaseComponentInstance(pc, exclude, executeConstr);
	}

	@Override
	public void resetBaseComponentPage() {
		helper.resetBaseComponentPage();
	}

	@Override
	public KeyLock<String> getContextLock() {
		return helper.getContextLock();
	}

	@Override
	public CacheHandlerCollection getCacheHandlerCollection(int type, CacheHandlerCollection defaultValue) {
		return helper.getCacheHandlerCollection(type, defaultValue);

	}

	@Override
	public void releaseCacheHandlers(PageContext pc) {
		helper.releaseCacheHandlers(pc);
	}

	@Override
	public DebuggerPool getDebuggerPool() {
		return helper.getDebuggerPool();
	}

	@Override
	public CFMLWriter getCFMLWriter(PageContext pc, HttpServletRequest req, HttpServletResponse rsp) {
		return helper.getCFMLWriter(pc, req, rsp);
	}

	@Override
	public CFMLWriter getCFMLWriter(PageContext pc, HttpServletRequest req, HttpServletResponse rsp, int writerType) {
		return helper.getCFMLWriter(pc, req, rsp, writerType);
	}

	@Override
	public TagHandlerPool getTagHandlerPool() {
		return helper.getTagHandlerPool();
	}

	@Override
	public String getHash() {
		return SystemUtil.hash(getServletContext());
	}

	@Override
	public Password updatePasswordIfNecessary(boolean server, String passwordRaw) {
		return PasswordImpl.updatePasswordIfNecessary(cs, cs.hspw, passwordRaw);
	}

	@Override
	public void updatePassword(boolean server, String passwordOld, String passwordNew) throws PageException {
		try {
			PasswordImpl.updatePassword(cs, passwordOld, passwordNew);
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	@Override
	public ServletConfig getServletConfig() {
		return config;
	}
	////////////// simply returns null

	@Override
	public String getUpdateType() {
		return null;
	}

	@Override
	public URL getUpdateLocation() {
		return null;
	}

	////////////// delegate to server config with custom name

	@Override
	public Log getLog(String name) {
		return cs.getLog(name);
	}

	@Override
	public Log getLog(String name, boolean createIfNecessary) throws PageException {
		return cs.getLog(name, createIfNecessary);
	}

	public String getServerSalt() {
		return cs.getSalt();
	}

	public Resource getServerConfigDir() {
		return cs.getConfigDir();
	}

	public ConfigServerImpl getConfigServerImpl() {
		return cs;
	}

	////////////// simply delegate to server config
	@Override
	public IdentificationWeb getIdentification() {
		if (id == null) {
			synchronized (SystemUtil.createToken("ConfigWebImpl", "getIdentification")) {
				if (id == null) {
					id = new SCCWIdentificationWeb(cs.getIdentification());
				}
			}
		}
		return id;
	}

	@Override
	public void setIdentification(IdentificationWeb arg0) {
		// ignore it, should not happen
		LogUtil.log(this, Log.LEVEL_FATAL, "loading", "setting a web id for single context");
	}

	@Override
	public boolean isAllowURLRequestTimeout() {
		return cs.isAllowURLRequestTimeout();
	}

	@Override
	public short getCompileType() {
		return cs.getCompileType();
	}

	@Override
	@Deprecated
	public void reloadTimeServerOffset() {
		cs.reloadTimeServerOffset();
	}

	@Override
	public long configLastModified() {
		return cs.configLastModified();
	}

	@Override
	public short getScopeCascadingType() {
		return cs.getScopeCascadingType();
	}

	@Override
	public FunctionLib getFLDs() {
		return cs.getFLDs();
	}

	@Override
	public FunctionLib[] getFLDs(int dialect) { // used in image extension
		return cs.getFLDs(dialect);
	}

	@Override
	public TagLib[] getTLDs() {
		return cs.getTLDs();
	}

	@Override
	public boolean allowImplicidQueryCall() {
		return cs.allowImplicidQueryCall();
	}

	@Override
	public boolean limitEvaluation() {
		return cs.limitEvaluation();
	}

	@Override
	public boolean mergeFormAndURL() {
		return cs.mergeFormAndURL();
	}

	@Override
	public TimeSpan getApplicationTimeout() {
		return cs.getApplicationTimeout();
	}

	@Override
	public TimeSpan getSessionTimeout() {
		return cs.getSessionTimeout();
	}

	@Override
	public TimeSpan getClientTimeout() {
		return cs.getClientTimeout();
	}

	@Override
	public TimeSpan getRequestTimeout() {
		return cs.getRequestTimeout();
	}

	@Override
	public boolean isClientCookies() {
		return cs.isClientCookies();
	}

	@Override
	public boolean isDevelopMode() {
		return cs.isDevelopMode();
	}

	@Override
	public boolean isClientManagement() {
		return cs.isClientManagement();
	}

	@Override
	public boolean isDomainCookies() {
		return cs.isDomainCookies();
	}

	@Override
	public boolean isSessionManagement() {
		return cs.isSessionManagement();
	}

	@Override
	public boolean isMailSpoolEnable() {
		return cs.isMailSpoolEnable();
	}

	@Override
	public boolean isMailSendPartial() {
		return cs.isMailSendPartial();
	}

	@Override
	public boolean isUserset() {
		return cs.isUserset();
	}

	@Override
	public Server[] getMailServers() {
		return cs.getMailServers();
	}

	@Override
	public int getMailTimeout() {
		return cs.getMailTimeout();
	}

	@Override
	public boolean getPSQL() {
		return cs.getPSQL();
	}

	@Override
	public int getQueryVarUsage() {
		return cs.getQueryVarUsage();
	}

	@Override
	public ClassLoader getClassLoader() {
		return cs.getClassLoader();
	}

	@Override
	public ClassLoader getClassLoaderEnv() {
		return cs.getClassLoaderEnv();
	}

	@Override
	public ClassLoader getClassLoaderCore() {
		return cs.getClassLoaderCore();
	}

	@Override
	public ClassLoader getClassLoaderLoader() {
		return cs.getClassLoaderLoader();
	}

	@Override
	public Locale getLocale() {
		return cs.getLocale();
	}

	@Override
	public boolean debug() {
		return cs.debug();
	}

	@Override
	public boolean getShowDebug() {
		return cs.getShowDebug();
	}

	@Override
	public boolean getShowDoc() {
		return cs.getShowDoc();
	}

	@Override
	public boolean getShowMetric() {
		return cs.getShowMetric();
	}

	@Override
	public boolean getShowTest() {
		return cs.getShowTest();
	}

	@Override
	public boolean debugLogOutput() {
		return cs.debugLogOutput();
	}

	@Override
	public Resource getTempDirectory() {
		return cs.getTempDirectory();
	}

	@Override
	public int getMailSpoolInterval() {
		return cs.getMailSpoolInterval();
	}

	@Override
	public TimeZone getTimeZone() {
		return cs.getTimeZone();
	}

	@Override
	@Deprecated
	public long getTimeServerOffset() {
		return cs.getTimeServerOffset();
	}

	@Override
	public Scheduler getScheduler() {
		return cs.getScheduler();
	}

	@Override
	public Password isPasswordEqual(String password) {
		return cs.isPasswordEqual(password);
	}

	@Override
	public boolean hasPassword() {
		return cs.hasPassword();
	}

	@Override
	public boolean passwordEqual(Password password) {
		return cs.passwordEqual(password);
	}

	@Override
	public Resource getConfigDir() {
		return cs.getConfigDir();
	}

	@Override
	public Resource getConfigFile() {
		return cs.getConfigFile();
	}

	@Override
	public TagLib getCoreTagLib() {
		return cs.getCoreTagLib();
	}

	@Override
	public Mapping[] getCustomTagMappings() {
		return cs.getCustomTagMappings();
	}

	@Override
	public long getLoadTime() {
		return cs.getLoadTime();
	}

	@Override
	public CFXTagPool getCFXTagPool() throws SecurityException {
		return cs.getCFXTagPool();
	}

	@Override
	public String getBaseComponentTemplate() {
		return cs.getBaseComponentTemplate();
	}

	@Override
	public PageSource getBaseComponentPageSource(PageContext pc, boolean force) {
		return cs.getBaseComponentPageSource(pc, force);
	}

	@Override
	public boolean getRestList() {
		return cs.getRestList();
	}

	@Override
	public short getClientType() {
		return cs.getClientType();
	}

	@Override
	public ClassDefinition<SearchEngine> getSearchEngineClassDefinition() {
		return cs.getSearchEngineClassDefinition();
	}

	@Override
	public ClassDefinition<lucee.runtime.util.MimeTypeDetector> getMimeTypeDetectorClassDefinition() {
		return cs.getMimeTypeDetectorClassDefinition();
	}

	@Override
	public String getSearchEngineDirectory() {
		return cs.getSearchEngineDirectory();
	}

	@Override
	public int getComponentDataMemberDefaultAccess() {
		return cs.getComponentDataMemberDefaultAccess();
	}

	@Override
	public String getTimeServer() {
		return cs.getTimeServer();
	}

	@Override
	public String getComponentDumpTemplate() {
		return cs.getComponentDumpTemplate();
	}

	@Override
	public String getDebugTemplate() {
		return cs.getDebugTemplate();
	}

	@Override
	public String getErrorTemplate(int statusCode) {
		return cs.getErrorTemplate(statusCode);
	}

	@Override
	public short getSessionType() {
		return cs.getSessionType();
	}

	@Override
	public Resource getClassDirectory() {
		return cs.getClassDirectory();
	}

	@Override
	public Resource getLibraryDirectory() {
		return cs.getLibraryDirectory();
	}

	@Override
	public Resource getEventGatewayDirectory() {
		return cs.getEventGatewayDirectory();
	}

	@Override
	public Resource getClassesDirectory() {
		return cs.getClassesDirectory();
	}

	@Override
	public boolean isSuppressWhitespace() {
		return cs.isSuppressWhitespace();
	}

	@Override
	public boolean isSuppressContent() {
		return cs.isSuppressContent();
	}

	@Override
	public String getDefaultEncoding() {
		return cs.getDefaultEncoding();
	}

	@Override
	public Charset getTemplateCharset() {
		return cs.getTemplateCharset();
	}

	@Override
	public Charset getWebCharset() {
		return cs.getWebCharset();
	}

	@Override
	public CharsetX getWebCharsetX() {
		return cs.getWebCharsetX();
	}

	@Override
	public Charset getResourceCharset() {
		return cs.getResourceCharset();
	}

	@Override
	public CharsetX getResourceCharsetX() {
		return cs.getResourceCharsetX();
	}

	@Override
	public Resource getFldFile() {
		return cs.getFldFile();
	}

	@Override
	public Resource getTldFile() {
		return cs.getTldFile();
	}

	@Override
	public DataSource[] getDataSources() {
		return cs.getDataSources();
	}

	@Override
	public Map<String, DataSource> getDataSourcesAsMap() {
		return cs.getDataSourcesAsMap();
	}

	@Override
	public Charset getMailDefaultCharset() {
		return cs.getMailDefaultCharset();
	}

	public CharsetX getMailDefaultCharsetX() {
		return cs.getMailDefaultCharsetX();
	}

	@Override
	public ResourceProvider getDefaultResourceProvider() {
		return cs.getDefaultResourceProvider();
	}

	@Override
	public Iterator<Entry<String, Class<CacheHandler>>> getCacheHandlers() {
		return cs.getCacheHandlers();
	}

	@Override
	public ResourceProvider[] getResourceProviders() {
		return cs.getResourceProviders();
	}

	@Override
	public InnerResourceProviderFactory[] getResourceProviderFactories() {
		return cs.getResourceProviderFactories();
	}

	@Override
	public boolean hasResourceProvider(String scheme) {
		return cs.hasResourceProvider(scheme);
	}

	@Override
	public Resource getResource(String path) {
		return cs.getResource(path);
	}

	@Override
	public ApplicationListener getApplicationListener() {
		return cs.getApplicationListener();
	}

	@Override
	public int getScriptProtect() {
		return cs.getScriptProtect();
	}

	@Override
	public ProxyData getProxyData() {
		return cs.getProxyData();
	}

	@Override
	public boolean isProxyEnableFor(String host) {
		return cs.isProxyEnableFor(host);
	}

	@Override
	public boolean getTriggerComponentDataMember() {
		return cs.getTriggerComponentDataMember();
	}

	@Override
	public Resource getClientScopeDir() {
		return cs.getClientScopeDir();
	}

	@Override
	public Resource getSessionScopeDir() {
		return cs.getSessionScopeDir();
	}

	@Override
	public long getClientScopeDirSize() {
		return cs.getClientScopeDirSize();
	}

	@Override
	public ClassLoader getRPCClassLoader(boolean reload) throws IOException {
		return cs.getRPCClassLoader(reload);
	}

	@Override
	public ClassLoader getRPCClassLoader(boolean reload, JavaSettings js) throws IOException {
		return cs.getRPCClassLoader(reload, js);
	}

	@Override
	public PhysicalClassLoader getDirectClassLoader(boolean reload) throws IOException {
		return cs.getDirectClassLoader(reload);
	}

	@Override
	public Resource getCacheDir() {
		return cs.getCacheDir();
	}

	@Override
	public long getCacheDirSize() {
		return cs.getCacheDirSize();
	}

	@Override
	public DumpWriter getDefaultDumpWriter(int defaultType) {
		return cs.getDefaultDumpWriter(defaultType);
	}

	@Override
	public DumpWriter getDumpWriter(String name) throws DeprecatedException {
		return cs.getDumpWriter(name);
	}

	@Override
	public DumpWriter getDumpWriter(String name, int defaultType) throws ExpressionException {
		return cs.getDumpWriter(name, defaultType);
	}

	@Override
	public boolean useComponentShadow() {
		return cs.useComponentShadow();
	}

	@Override
	public boolean useComponentPathCache() {
		return cs.useComponentPathCache();
	}

	@Override
	public boolean useCTPathCache() {
		return cs.useCTPathCache();
	}

	@Override
	public DataSource getDataSource(String datasource) throws DatabaseException {
		return cs.getDataSource(datasource);
	}

	@Override
	public DataSource getDataSource(String datasource, DataSource defaultValue) {
		return cs.getDataSource(datasource, defaultValue);
	}

	@Override
	public PrintWriter getErrWriter() {
		return cs.getErrWriter();
	}

	@Override
	public PrintWriter getOutWriter() {
		return cs.getOutWriter();
	}

	@Override
	public DatasourceConnPool getDatasourceConnectionPool(DataSource ds, String user, String pass) {
		return cs.getDatasourceConnectionPool(ds, user, pass);
	}

	@Override
	public Collection<DatasourceConnPool> getDatasourceConnectionPools() {
		return cs.getDatasourceConnectionPools();
	}

	@Override
	public boolean doLocalCustomTag() {
		return cs.doLocalCustomTag();
	}

	@Override
	public String[] getCustomTagExtensions() {
		return cs.getCustomTagExtensions();
	}

	@Override
	public boolean doComponentDeepSearch() {
		return cs.doComponentDeepSearch();
	}

	@Override
	public boolean doCustomTagDeepSearch() {
		return cs.doCustomTagDeepSearch();
	}

	@Override
	public double getVersion() {
		return cs.getVersion();
	}

	@Override
	public boolean contentLength() {
		return cs.contentLength();
	}

	@Override
	public boolean allowCompression() {
		return cs.allowCompression();
	}

	@Override
	public Struct getConstants() {
		return cs.getConstants();
	}

	@Override
	public boolean isShowVersion() {
		return cs.isShowVersion();
	}

	@Override
	public RemoteClient[] getRemoteClients() {
		return cs.getRemoteClients();
	}

	@Override
	public SpoolerEngine getSpoolerEngine() {
		return cs.getSpoolerEngine();
	}

	@Override
	public Resource getRemoteClientDirectory() {
		return cs.getRemoteClientDirectory();
	}

	@Override
	public boolean getErrorStatusCode() {
		return cs.getErrorStatusCode();
	}

	@Override
	public int getLocalMode() {
		return cs.getLocalMode();
	}

	@Override
	public Resource getVideoDirectory() {
		return cs.getVideoDirectory();
	}

	@Override
	public Resource getExtensionDirectory() {
		return cs.getExtensionDirectory();
	}

	@Override
	@Deprecated
	public ExtensionProvider[] getExtensionProviders() {
		return cs.getExtensionProviders();
	}

	@Override
	public Extension[] getExtensions() {
		return cs.getExtensions();
	}

	@Override
	public RHExtension[] getRHExtensions() {
		return cs.getRHExtensions();
	}

	@Override
	public boolean isExtensionEnabled() {
		return cs.isExtensionEnabled();
	}

	@Override
	public boolean allowRealPath() {
		return cs.allowRealPath();
	}

	@Override
	public Class getClusterClass() {
		return cs.getClusterClass();
	}

	@Override
	public Struct getRemoteClientUsage() {
		return cs.getRemoteClientUsage();
	}

	@Override
	public Class<AdminSync> getAdminSyncClass() {
		return cs.getAdminSyncClass();
	}

	@Override
	public Class getVideoExecuterClass() {
		return cs.getVideoExecuterClass();
	}

	@Override
	public Collection<Mapping> getTagMappings() {
		return cs.getTagMappings();
	}

	@Override
	public Mapping getTagMapping(String mappingName) {
		return cs.getTagMapping(mappingName);
	}

	@Override
	public Mapping getDefaultTagMapping() {
		return cs.getDefaultTagMapping();
	}

	@Override
	public Mapping getFunctionMapping(String mappingName) {
		return cs.getFunctionMapping(mappingName);
	}

	@Override
	public Mapping getDefaultFunctionMapping() {
		return cs.getDefaultFunctionMapping();
	}

	@Override
	public Collection<Mapping> getFunctionMappings() {
		return cs.getFunctionMappings();
	}

	@Override
	public String getDefaultDataSource() {
		return cs.getDefaultDataSource();
	}

	@Override
	public short getInspectTemplate() {
		return cs.getInspectTemplate();
	}

	@Override
	public boolean getTypeChecking() {
		return cs.getTypeChecking();
	}

	@Override
	public String getSerialNumber() {
		return cs.getSerialNumber();
	}

	@Override
	public Map<String, CacheConnection> getCacheConnections() {
		return cs.getCacheConnections();
	}

	@Override
	public CacheConnection getCacheDefaultConnection(int type) {
		return cs.getCacheDefaultConnection(type);
	}

	@Override
	public String getCacheDefaultConnectionName(int type) {
		return cs.getCacheDefaultConnectionName(type);
	}

	@Override
	public boolean getExecutionLogEnabled() {
		return cs.getExecutionLogEnabled();
	}

	@Override
	public ExecutionLogFactory getExecutionLogFactory() {
		return cs.getExecutionLogFactory();
	}

	@Override
	public ORMEngine resetORMEngine(PageContext pc, boolean force) throws PageException {
		return cs.resetORMEngine(pc, force);
	}

	@Override
	public ORMEngine getORMEngine(PageContext pc) throws PageException {
		return cs.getORMEngine(pc);
	}

	@Override
	public ClassDefinition<? extends ORMEngine> getORMEngineClassDefintion() {
		return cs.getORMEngineClassDefintion();
	}

	@Override
	public Mapping[] getComponentMappings() {
		return cs.getComponentMappings();
	}

	@Override
	public ORMConfiguration getORMConfig() {
		return cs.getORMConfig();
	}

	@Override
	public InitFile getCTInitFile(PageContext pc, String key) {
		return cs.getCTInitFile(pc, key);
	}

	@Override
	public void putCTInitFile(String key, InitFile initFile) {
		cs.putCTInitFile(key, initFile);
	}

	@Override
	public Struct listCTCache() {
		return cs.listCTCache();
	}

	@Override
	public void clearCTCache() {
		cs.clearCTCache();
	}

	@Override
	public void clearFunctionCache() {
		cs.clearFunctionCache();
	}

	@Override
	public UDF getFromFunctionCache(String key) {
		return cs.getFromFunctionCache(key);
	}

	@Override
	public void putToFunctionCache(String key, UDF udf) {
		cs.putToFunctionCache(key, udf);
	}

	@Override
	public void clearApplicationCache() {
		cs.clearApplicationCache();
	}

	@Override
	public ImportDefintion getComponentDefaultImport() {
		return cs.getComponentDefaultImport();
	}

	@Override
	public boolean getComponentLocalSearch() {
		return cs.getComponentLocalSearch();
	}

	@Override
	public boolean getComponentRootSearch() {
		return cs.getComponentRootSearch();
	}

	@Override
	public boolean getSessionCluster() {
		return cs.getSessionCluster();
	}

	@Override
	public boolean getClientCluster() {
		return cs.getClientCluster();
	}

	@Override
	public String getClientStorage() {
		return cs.getClientStorage();
	}

	@Override
	public String getSessionStorage() {
		return cs.getSessionStorage();
	}

	@Override
	public String getSerializationDateFormat() {
		return cs.getSerializationDateFormat();
	}

	@Override
	public DebugEntry[] getDebugEntries() {
		return cs.getDebugEntries();
	}

	@Override
	public DebugEntry getDebugEntry(String ip, DebugEntry defaultValue) {
		return cs.getDebugEntry(ip, defaultValue);
	}

	@Override
	public int getDebugMaxRecordsLogged() {
		return cs.getDebugMaxRecordsLogged();
	}

	@Override
	public boolean getDotNotationUpperCase() {
		return cs.getDotNotationUpperCase();
	}

	@Override
	public boolean preserveCase() {
		return cs.preserveCase();
	}

	@Override
	public boolean getDefaultFunctionOutput() {
		return cs.getDefaultFunctionOutput();
	}

	@Override
	public boolean getSuppressWSBeforeArg() {
		return cs.getSuppressWSBeforeArg();
	}

	@Override
	public RestSettings getRestSetting() {
		return cs.getRestSetting();
	}

	@Override
	public int getCFMLWriterType() {
		return cs.getCFMLWriterType();
	}

	@Override
	public boolean getBufferOutput() {
		return cs.getBufferOutput();
	}

	@Override
	public boolean hasDebugOptions(int debugOption) {
		return cs.hasDebugOptions(debugOption);
	}

	@Override
	public boolean checkForChangesInConfigFile() {
		return cs.checkForChangesInConfigFile();
	}

	@Override
	public int getExternalizeStringGTE() {
		return cs.getExternalizeStringGTE();
	}

	@Override
	public Map<Key, Map<Key, Object>> getTagDefaultAttributeValues() {
		return cs.getTagDefaultAttributeValues();
	}

	@Override
	public Boolean getHandleUnQuotedAttrValueAsString() {
		return cs.getHandleUnQuotedAttrValueAsString();
	}

	@Override
	public Object getCachedWithin(int type) {
		return cs.getCachedWithin(type);
	}

	@Override
	public Resource getPluginDirectory() {
		return cs.getPluginDirectory();
	}

	@Override
	public Resource getLogDirectory() {
		return cs.getLogDirectory();
	}

	@Override
	public String getSalt() {
		return cs.getSalt();
	}

	@Override
	public int getPasswordType() {
		return cs.getPasswordType();
	}

	@Override
	public String getPasswordSalt() {
		return cs.getPasswordSalt();
	}

	@Override
	public int getPasswordOrigin() {
		return cs.getPasswordOrigin();
	}

	@Override
	public Collection<BundleDefinition> getExtensionBundleDefintions() {
		return cs.getExtensionBundleDefintions();
	}

	@Override
	public JDBCDriver[] getJDBCDrivers() {
		return cs.getJDBCDrivers();
	}

	@Override
	public JDBCDriver getJDBCDriverByClassName(String className, JDBCDriver defaultValue) {
		return cs.getJDBCDriverByClassName(className, defaultValue);
	}

	@Override
	public JDBCDriver getJDBCDriverById(String id, JDBCDriver defaultValue) {
		return cs.getJDBCDriverById(id, defaultValue);
	}

	@Override
	public JDBCDriver getJDBCDriverByBundle(String bundleName, Version version, JDBCDriver defaultValue) {
		return cs.getJDBCDriverByBundle(bundleName, version, defaultValue);
	}

	@Override
	public JDBCDriver getJDBCDriverByCD(ClassDefinition cd, JDBCDriver defaultValue) {
		return cs.getJDBCDriverByCD(cd, defaultValue);
	}

	@Override
	public int getQueueMax() {
		return cs.getQueueMax();
	}

	@Override
	public long getQueueTimeout() {
		return cs.getQueueTimeout();
	}

	@Override
	public boolean getQueueEnable() {
		return cs.getQueueEnable();
	}

	@Override
	public boolean getCGIScopeReadonly() {
		return cs.getCGIScopeReadonly();
	}

	@Override
	public Resource getDeployDirectory() {
		return cs.getDeployDirectory();
	}

	@Override
	public Map<String, ClassDefinition> getCacheDefinitions() {
		return cs.getCacheDefinitions();
	}

	@Override
	public ClassDefinition getCacheDefinition(String className) {
		return cs.getCacheDefinition(className);
	}

	@Override
	public Resource getAntiSamyPolicy() {
		return cs.getAntiSamyPolicy();
	}

	@Override
	public LogEngine getLogEngine() {
		return cs.getLogEngine();
	}

	@Override
	public TimeSpan getCachedAfterTimeRange() {
		return cs.getCachedAfterTimeRange();
	}

	@Override
	public Map<String, Startup> getStartups() {
		return cs.getStartups();
	}

	@Override
	public Regex getRegex() {
		return cs.getRegex();
	}

	@Override
	public Cluster createClusterScope() throws PageException {
		return cs.createClusterScope();
	}

	@Override
	public PageSource getApplicationPageSource(PageContext pc, String path, String filename, int mode, RefBoolean isCFC) {
		return cs.getApplicationPageSource(pc, path, filename, mode, isCFC);
	}

	@Override
	public void putApplicationPageSource(String path, PageSource ps, String filename, int mode, boolean isCFC) {
		cs.putApplicationPageSource(path, ps, filename, mode, isCFC);
	}

	@Override
	public Collection<BundleDefinition> getAllExtensionBundleDefintions() {
		return cs.getAllExtensionBundleDefintions();
	}

	@Override
	public void checkPassword() throws PageException {
		cs.checkPassword();
	}

	@Override
	public List<ExtensionDefintion> loadLocalExtensions(boolean validate) {
		return cs.loadLocalExtensions(validate);
	}

	@Override
	public Collection<RHExtension> getAllRHExtensions() {
		return cs.getAllRHExtensions();
	}

	@Override
	public boolean allowRequestTimeout() {
		return cs.allowRequestTimeout();
	}

	@Override
	public boolean closeConnection() {
		return cs.closeConnection();
	}

	@Override
	public void checkPermGenSpace(boolean check) {
		cs.checkPermGenSpace(check);
	}

	@Override
	public ActionMonitor getActionMonitor(String arg0) throws PageException {
		return cs.getActionMonitor(arg0);
	}

	@Override
	public ConfigServer getConfigServer(String arg0) throws PageException {
		return cs.getConfigServer(arg0);
	}

	@Override
	public ConfigServer getConfigServer(String arg0, long arg1) throws PageException {
		return cs.getConfigServer(arg0, arg1);
	}

	@Override
	public boolean getFullNullSupport() {
		return cs.getFullNullSupport();
	}

	@Override
	public IntervallMonitor getIntervallMonitor(String arg0) throws PageException {
		return cs.getIntervallMonitor(arg0);
	}

	@Override
	public IntervallMonitor[] getIntervallMonitors() {
		return cs.getIntervallMonitors();
	}

	@Override
	public Resource getLocalExtensionProviderDirectory() {
		return cs.getLocalExtensionProviderDirectory();
	}

	@Override
	public boolean getLoginCaptcha() {
		return cs.getLoginCaptcha();
	}

	@Override
	public int getLoginDelay() {
		return cs.getLoginDelay();
	}

	@Override
	public boolean getRememberMe() {
		return cs.getRememberMe();
	}

	@Override
	public RequestMonitor getRequestMonitor(String arg0) throws PageException {
		return cs.getRequestMonitor(arg0);
	}

	@Override
	public RequestMonitor[] getRequestMonitors() {
		return cs.getRequestMonitors();
	}

	@Override
	public Resource getSecurityDirectory() {
		return cs.getSecurityDirectory();
	}

	@Override
	public ThreadQueue getThreadQueue() {
		return cs.getThreadQueue();
	}

	@Override
	public boolean hasServerPassword() {
		return cs.hasServerPassword();
	}

	@Override
	public boolean isMonitoringEnabled() {
		return cs.isMonitoringEnabled();
	}

	@Override
	public Resource getConfigServerDir() {
		return cs.getConfigDir();
	}

	/**
	 * Gets virtual directory mappings for the current request from x-vdirs header.
	 * Returns null if feature is disabled or no virtual directories in request.
	 *
	 * @param pc PageContext for current request
	 * @return Array of virtual directory Mapping objects, or null
	 */
	public Mapping[] getVirtualDirectoryMappings( PageContext pc ) {
		return virtualDirectoryManager != null ? virtualDirectoryManager.getVirtualDirectoryMappings( pc ) : null;
	}

	@Override
	public long getApplicationPathCacheTimeout() {
		return cs.getApplicationPathCacheTimeout();
	}

	@Override
	public ConfigWebHelper.ResolvedMapping resolveApplicationMappingPath(Resource source, String rawPath) {
		return helper.resolveApplicationMappingPath(source, rawPath);
	}

	@Override
	public void clearResolvedMappingPaths() {
		helper.clearResolvedMappingPaths();
	}

	@Override
	public void revalidateNegativeMappingPaths() {
		helper.revalidateNegativeMappingPaths();
	}

	@Override
	public ActionMonitorCollector getActionMonitorCollector() {
		return cs.getActionMonitorCollector();
	}

	@Override
	public void setPassword(Password pw) {
		cs.setPassword(pw);
	}

	@Override
	public void removeDatasourceConnectionPool(DataSource ds) {
		cs.removeDatasourceConnectionPool(ds);
	}

	@Override
	public void removeDatasourceConnectionPool(String name) {
		cs.removeDatasourceConnectionPool(name);
	}

	@Override
	public void cleanDatasourceConnectionPools() {
		cs.cleanDatasourceConnectionPools();
	}

	@Override
	public MockPool getDatasourceConnectionPool() {
		return cs.getDatasourceConnectionPool();
	}

	@Override
	public boolean getPreciseMath() {
		return cs.getPreciseMath();
	}

	@Override
	public short getDateParser() {
		return cs.getDateParser();
	}

	public Object[] getConsoleLayouts() throws PageException {
		return cs.getConsoleLayouts();
	}

	public int getDebugOptions() {
		return cs.getDebugOptions();
	}

	public GatewayMap getGatewayEntries() {
		return cs.getGatewayEntries();
	}

	public Mapping getScriptMapping() {
		return cs.getScriptMapping();
	}

	public void clearRPCClassLoader() {
		cs.clearRPCClassLoader();
	}

	public PageSource[] getPageSources(PageContext arg0, Mapping[] arg1, String arg2, boolean arg3, boolean arg4, boolean arg5, boolean arg6, boolean arg7) {
		return cs.getPageSources(arg0, arg1, arg2, arg3, arg4, arg5, arg6, arg7);
	}

	public Object[] getResourceLayouts() throws PageException {
		return cs.getResourceLayouts();
	}

	public void clearComponentMetadata() {
		cs.clearComponentMetadata();
	}

	public String createSecurityToken() {
		return cs.createSecurityToken();
	}

	public ComponentMetaData getComponentMetadata(String arg0) {
		return cs.getComponentMetadata(arg0);
	}

	public Cache createRAMCache(Struct arg0) throws IOException {
		return cs.createRAMCache(arg0);
	}

	public Mapping getDefaultServerFunctionMapping() {
		return cs.getDefaultFunctionMapping();
	}

	public void flushApplicationPathCache() {
		cs.flushApplicationPathCache();
	}

	public void createTag(TagLib arg0, String arg1, String arg2) {
		cs.createTag(arg0, arg1, arg2);
	}

	public CharsetX getTemplateCharsetX() {
		return cs.getTemplateCharsetX();
	}

	public void flushCTPathCache() {
		cs.flushCTPathCache();
	}

	public void putComponentMetadata(String arg0, ComponentMetaData arg1) {
		cs.putComponentMetadata(arg0, arg1);
	}

	@Override
	public String[] getLogNames() {
		return cs.getLogNames();
	}

	public long getSessionScopeDirSize() {
		return cs.getSessionScopeDirSize();
	}

	public int getMode() {
		return cs.getMode();
	}

	public ClassDefinition getORMEngineClass() {
		return cs.getORMEngineClass();
	}

	public DumpWriterEntry[] getDumpWritersEntries() {
		return cs.getDumpWritersEntries();
	}

	public Password getPassword() {
		return cs.getPassword();
	}

	@Override
	public void checkMappings() {
		cs.checkMappings();
	}

	@Override
	public String getMainLogger() {
		return cs.getMainLogger();
	}

	@Override
	public int getInspectTemplateAutoInterval(boolean slow) {
		return cs.getInspectTemplateAutoInterval(slow);
	}

	@Override
	public boolean getFormUrlAsStruct() {
		return cs.getFormUrlAsStruct();
	}

	@Override
	public int getFormMaxParameters() {
		return cs.getFormMaxParameters();
	}

	@Override
	public boolean getVariableNameExpressions() {
		return cs.getVariableNameExpressions();
	}

	@Override
	public int getReturnFormat() {
		return cs.getReturnFormat();
	}

	@Override
	public JavaSettings getJavaSettings(String id) {
		return cs.getJavaSettings(id);
	}

	@Override
	public void setJavaSettings(String id, JavaSettings js) {
		cs.setJavaSettings(id, js);
	}

	@Override
	public Resource getMavenDir() {
		return cs.getMavenDir();
	}

	@Override
	public JavaSettings getJavaSettings() {
		return cs.getJavaSettings();
	}

	@Override
	public Resource getExtensionInstalledDir() {
		return cs.getExtensionInstalledDir();
	}

	@Override
	public Resource getExtensionAvailableDir() {
		return cs.getExtensionAvailableDir();
	}

	@Override
	public Collection<String> getAIEngineNames() {
		return cs.getAIEngineNames();
	}

	@Override
	public AIEngine getAIEngine(String name) {
		return cs.getAIEngine(name);
	}

	@Override
	public Map<String, String> getAIEngineErrors() {
		return cs.getAIEngineErrors();
	}

	@Override
	public void recordAIEngineError(String name, String error) {
		cs.recordAIEngineError(name, error);
	}

	@Override
	public void recordAIEngineError(String name, String error, Exception cause) {
		cs.recordAIEngineError(name, error, cause);
	}

	@Override
	public Exception getAIEngineError(String name) {
		return cs.getAIEngineError(name);
	}

	@Override
	public AIEnginePool getAIEnginePool() {
		return cs.getAIEnginePool();
	}

	@Override
	public CFMLEngine getEngine() {
		return cs.getEngine();
	}

	@Override
	public boolean getDateCasterClassicStyle() {
		return cs.getDateCasterClassicStyle();
	}

	@Override
	public boolean hasORMEngine() {
		return cs.hasORMEngine();
	}

	@Override
	public SecretProvider getSecretProvider(String name) throws ApplicationException {
		return cs.getSecretProvider(name);
	}

	@Override
	public Map<String, SecretProvider> getSecretProviders() {
		return cs.getSecretProviders();
	}

	@Override
	public boolean isLoggingLoaded() {
		return cs.isLoggingLoaded();
	}

	@Override
	public Repository[] getMavenRepository() {
		return cs.getMavenRepository();
	}

	@Override
	public Repository[] getMavenSnapshotRepository() {
		return cs.getMavenSnapshotRepository();
	}

	@Override
	public String getDapSecret() {
		return cs.getDapSecret();
	}

	@Override
	public boolean getDapBreakpoint() {
		return cs.getDapBreakpoint();
	}

	@Override
	public List<String> getExtensionProvidersGroupIds() {
		return cs.getExtensionProvidersGroupIds();
	}

	@Override
	public int getRequestTimeoutConcurrentRequestThreshold() {
		return cs.getRequestTimeoutConcurrentRequestThreshold();
	}

	@Override
	public float getRequestTimeoutCPUThreshold() {
		return cs.getRequestTimeoutCPUThreshold();
	}

	@Override
	public float getRequestTimeoutMemoryThreshold() {
		return cs.getRequestTimeoutMemoryThreshold();
	}

	private static class SCCWIdentificationWeb implements IdentificationWeb, Serializable {

		private static final long serialVersionUID = -9020697769127921035L;

		private IdentificationServer id;

		public SCCWIdentificationWeb(IdentificationServer id) {
			this.id = id;
		}

		@Override
		public String getApiKey() {
			return id.getApiKey();
		}

		@Override
		public String getId() {
			return id.getId();
		}

		@Override
		public String getSecurityKey() {
			return id.getSecurityKey();
		}

		@Override
		public String getSecurityToken() {
			return id.getSecurityToken();
		}

		@Override
		public String toQueryString() {
			return id.toQueryString();
		}

		@Override
		public IdentificationServer getServerIdentification() {
			return id;
		}
	}
}