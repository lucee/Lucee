package lucee.runtime.config;

import java.io.IOException;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import lucee.runtime.config.maven.Version;

import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogEngine;
import lucee.commons.io.res.Resource;
import lucee.commons.io.res.ResourcesImpl.InnerResourceProviderFactory;
import lucee.commons.lang.CharsetX;
import lucee.commons.lang.PhysicalClassLoader;
import lucee.commons.lang.types.RefBoolean;
import lucee.loader.engine.CFMLEngine;
import lucee.runtime.Mapping;
import lucee.runtime.PageContext;
import lucee.runtime.PageSource;
import lucee.runtime.ai.AIEngine;
import lucee.runtime.ai.AIEnginePool;
import lucee.runtime.cache.tag.CacheHandler;
import lucee.runtime.component.ImportDefintion;
import lucee.runtime.config.maven.MavenUpdateProvider.Repository;
import lucee.runtime.customtag.InitFile;
import lucee.runtime.db.ClassDefinition;
import lucee.runtime.db.DataSource;
import lucee.runtime.db.JDBCDriver;
import lucee.runtime.engine.ExecutionLogFactory;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.PageException;
import lucee.runtime.extension.ExtensionDefintion;
import lucee.runtime.extension.RHExtension;
import lucee.runtime.listener.JavaSettings;
import lucee.runtime.orm.ORMConfiguration;
import lucee.runtime.orm.ORMEngine;
import lucee.runtime.osgi.BundleDefinition;
import lucee.runtime.regex.Regex;
import lucee.runtime.security.SecretProvider;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.Struct;
import lucee.runtime.type.UDF;
import lucee.runtime.type.dt.TimeSpan;
import lucee.runtime.type.scope.Cluster;
import lucee.transformer.library.function.FunctionLib;
import lucee.transformer.library.tag.TagLib;

// FUTURE add to Config not necessary all of them!
public interface ConfigPro extends Config {

	/**
	 * @return class definition of the mime type detector defined by an extension, or of the built-in detector
	 */
	public ClassDefinition<lucee.runtime.util.MimeTypeDetector> getMimeTypeDetectorClassDefinition();

	public static final int CLIENT_BOOLEAN_TRUE = 0;
	public static final int CLIENT_BOOLEAN_FALSE = 1;
	public static final int SERVER_BOOLEAN_FALSE = 3;

	public static final int DEBUG_DATABASE = 1;
	public static final int DEBUG_EXCEPTION = 2;
	public static final int DEBUG_TRACING = 4;
	public static final int DEBUG_TIMER = 8;
	public static final int DEBUG_IMPLICIT_ACCESS = 16;
	public static final int DEBUG_QUERY_USAGE = 32;
	public static final int DEBUG_DUMP = 64;
	public static final int DEBUG_TEMPLATE = 128;
	public static final int DEBUG_THREAD = 256;
	public static final int DEBUG_ALL = DEBUG_DATABASE + DEBUG_EXCEPTION + DEBUG_TRACING + DEBUG_TIMER + DEBUG_IMPLICIT_ACCESS + DEBUG_QUERY_USAGE + DEBUG_DUMP + DEBUG_TEMPLATE
			+ DEBUG_THREAD;

	public static final int MODE_CUSTOM = 1;
	public static final int MODE_STRICT = 2;

	public static final int CFML_WRITER_REGULAR = 1;
	public static final int CFML_WRITER_WS = 2;
	public static final int CFML_WRITER_WS_PREF = 3;
	public static final int CFML_WRITER_WS_LIGHT = 4;

	public static final String DEFAULT_STORAGE_SESSION = "memory";
	public static final String DEFAULT_STORAGE_CLIENT = "cookie";

	public static final int QUERY_VAR_USAGE_UNDEFINED = 0;
	public static final int QUERY_VAR_USAGE_IGNORE = 1;
	public static final int QUERY_VAR_USAGE_WARN = 2;
	public static final int QUERY_VAR_USAGE_ERROR = 4;

	public static final short INSPECT_AUTO = 8;

	public final static int INSPECT_INTERVAL_SLOW = 3000;
	public final static int INSPECT_INTERVAL_FAST = 100;
	public final static int INSPECT_INTERVAL_UNDEFINED = -1;

	public static final String[] STRING_CACHE_TYPES = new String[] { "function", "include", "query", "resource", "http", "file", "webservice" };
	public static final int[] CACHE_TYPES = new int[] { Config.CACHEDWITHIN_FUNCTION, Config.CACHEDWITHIN_INCLUDE, Config.CACHEDWITHIN_QUERY, Config.CACHEDWITHIN_RESOURCE,
			Config.CACHEDWITHIN_HTTP, Config.CACHEDWITHIN_FILE, Config.CACHEDWITHIN_WEBSERVICE };

	public static final String[] STRING_CACHE_TYPES_MAX = new String[] { "resource", "function", "include", "query", "template", "object", "file", "http", "webservice" };
	public static final int[] CACHE_TYPES_MAX = new int[] { ConfigPro.CACHE_TYPE_RESOURCE, ConfigPro.CACHE_TYPE_FUNCTION, ConfigPro.CACHE_TYPE_INCLUDE, ConfigPro.CACHE_TYPE_QUERY,
			ConfigPro.CACHE_TYPE_TEMPLATE, ConfigPro.CACHE_TYPE_OBJECT, ConfigPro.CACHE_TYPE_FILE, ConfigPro.CACHE_TYPE_HTTP, ConfigPro.CACHE_TYPE_WEBSERVICE };

	public static final boolean DEFAULT_ALLOW_COMPRESSION = false;
	public static final boolean DEFAULT_BUFFER_TAG_BODY_OUTPUT = false;
	public static final boolean DEFAULT_DEVELOP_MODE = false;

	public static final int MAVEN_DOWNLOAD_POLICY_ERROR = 2;
	public static final int MAVEN_DOWNLOAD_POLICY_WARN = 1;
	public static final int MAVEN_DOWNLOAD_POLICY_IGNORE = 0;

	public static final int MAVEN_SIGNATURE_VERIFICATION_OFF = 0;
	public static final int MAVEN_SIGNATURE_VERIFICATION_WARN = 1;
	public static final int MAVEN_SIGNATURE_VERIFICATION_VERIFY = 2;
	public static final int MAVEN_SIGNATURE_VERIFICATION_STRICT = 3;

	public Iterator<Entry<String, Class<CacheHandler>>> getCacheHandlers();

	public boolean getDotNotationUpperCase();

	public boolean getExecutionLogEnabled();

	public boolean getSuppressWSBeforeArg();

	public boolean getDefaultFunctionOutput();

	public TagLib getCoreTagLib();

	public TagLib[] getTLDs();

	public FunctionLib getFLDs();

	@Deprecated
	public FunctionLib[] getFLDs(int dialect); // only exists because used with the image extension

	public Collection<Mapping> getFunctionMappings();

	public Mapping getFunctionMapping(String mappingName);

	public Collection<Mapping> getTagMappings();

	public Mapping getDefaultTagMapping();

	public Mapping getTagMapping(String mappingName);

	public RHExtension[] getRHExtensions();

	public int getPasswordType();

	public String getPasswordSalt();

	public boolean preserveCase();

	public boolean hasDebugOptions(int debugOption);

	public int getDebugMaxRecordsLogged();

	public boolean getComponentLocalSearch();

	public boolean getComponentRootSearch();

	public lucee.runtime.rest.Mapping[] getRestMappings();

	public UDF getFromFunctionCache(String key);

	public void putToFunctionCache(String key, UDF udf);

	// zhis only exists for the hibernate extension that uses this
	public MockPool getDatasourceConnectionPool();

	public DatasourceConnPool getDatasourceConnectionPool(lucee.runtime.db.DataSource ds, String user, String pass);

	public Collection<DatasourceConnPool> getDatasourceConnectionPools();

	public void removeDatasourceConnectionPool(DataSource ds);

	public void removeDatasourceConnectionPool(String name);

	public void cleanDatasourceConnectionPools();

	public void clearCTCache();

	public void clearFunctionCache();

	public Resource getSessionScopeDir();

	public Regex getRegex();

	public boolean closeConnection();

	public PageSource getBaseComponentPageSource(PageContext pc, boolean force);

	public String getBaseComponentTemplate();

	public TimeSpan getCachedAfterTimeRange();

	public Log getLog(String name, boolean createIfNecessary) throws PageException;

	public boolean isSuppressContent();

	public boolean allowCompression();

	public boolean getTypeChecking();

	public ClassLoader getRPCClassLoader(boolean reload, JavaSettings js) throws IOException;

	public boolean getRestList();

	public ExecutionLogFactory getExecutionLogFactory();

	public boolean debugLogOutput();

	public int getExternalizeStringGTE();

	public Cluster createClusterScope() throws PageException;

	@Override
	public ClassLoader getClassLoaderCore();

	public Resource getLogDirectory();

	public LogEngine getLogEngine();

	public boolean useComponentPathCache();

	public ImportDefintion getComponentDefaultImport();

	public boolean doComponentDeepSearch();

	public boolean isDevelopMode();

	public boolean getCGIScopeReadonly();

	public String getSessionStorage();

	/**
	 * @return the mask serializeJSON uses to format dates ("cf", "iso", "isoms" or a custom mask)
	 */
	public String getSerializationDateFormat();

	public String getClientStorage();

	public boolean getBufferOutput();

	public int getCFMLWriterType();

	public boolean contentLength();

	public boolean getQueueEnable();

	public long getQueueTimeout();

	public int getQueueMax();

	public boolean isAllowURLRequestTimeout();

	public Resource getPluginDirectory();

	public Mapping getDefaultFunctionMapping();

	public Resource getEventGatewayDirectory();

	public void clearApplicationCache();

	public Map<String, Startup> getStartups();

	public Password isPasswordEqual(String password);

	public JDBCDriver[] getJDBCDrivers();

	/**
	 * get the extension bundle definition not only from this context, get it from all contexts,
	 * including the server context
	 * 
	 * @return
	 */
	public Collection<BundleDefinition> getAllExtensionBundleDefintions();

	public boolean useCTPathCache();

	public ORMConfiguration getORMConfig();

	public boolean hasORMEngine();

	public ClassDefinition<? extends ORMEngine> getORMEngineClassDefintion();

	public Resource getLibraryDirectory();

	public Resource getClassesDirectory();

	public List<String> getExtensionProvidersGroupIds();

	public DebugEntry[] getDebugEntries();

	public DebugEntry getDebugEntry(String ip, DebugEntry defaultValue);

	public int getQueryVarUsage();

	public void checkPassword() throws PageException;

	public String getSerialNumber();

	public ORMEngine resetORMEngine(PageContext pc, boolean force) throws PageException;

	public boolean isMailSendPartial(); // used in mail extension

	public boolean isUserset();// used in mail extension

	public CharsetX getResourceCharsetX();

	public CharsetX getWebCharsetX();

	public Map<String, ClassDefinition> getCacheDefinitions();

	public ClassDefinition getCacheDefinition(String className);

	public Resource getAntiSamyPolicy();

	public Map<Key, Map<Key, Object>> getTagDefaultAttributeValues();

	public InnerResourceProviderFactory[] getResourceProviderFactories();

	public boolean hasResourceProvider(String scheme);

	public Struct listCTCache();

	public ClassLoader getClassLoaderEnv();

	public JDBCDriver getJDBCDriverById(String id, JDBCDriver defaultValue);

	public JDBCDriver getJDBCDriverByBundle(String bundleName, Version version, JDBCDriver defaultValue);

	public JDBCDriver getJDBCDriverByCD(ClassDefinition cd, JDBCDriver defaultValue);

	public JDBCDriver getJDBCDriverByClassName(String className, JDBCDriver defaultValue);

	public InitFile getCTInitFile(PageContext pc, String key);

	public void putCTInitFile(String key, InitFile initFile);

	/**
	 * 
	 * @param validate if true Lucee checks if the file is a valid zip file
	 * @return
	 */
	public List<ExtensionDefintion> loadLocalExtensions(boolean validate);

	public int getPasswordOrigin();

	public String getSalt();

	public Collection<BundleDefinition> getExtensionBundleDefintions();

	public boolean checkForChangesInConfigFile();

	public long configLastModified();

	public Collection<RHExtension> getAllRHExtensions();

	public void setPassword(Password pw);

	public PageSource getApplicationPageSource(PageContext pc, String path, String filename, int mode, RefBoolean isCFC);

	public void putApplicationPageSource(String path, PageSource ps, String filename, int mode, boolean isCFC);

	public long getApplicationPathCacheTimeout();

	public boolean getPreciseMath();

	/**
	 * LDEV-7006 the default string-to-date parser, DateCaster.PARSER_SIMPLE or DateCaster.PARSER_LOCALE
	 */
	public short getDateParser();

	public boolean limitEvaluation();

	public String getMainLogger();

	public int getInspectTemplateAutoInterval(boolean slow);

	public boolean getFormUrlAsStruct();

	public int getFormMaxParameters();

	public boolean getVariableNameExpressions();

	public int getReturnFormat();

	public PhysicalClassLoader getDirectClassLoader(boolean reload) throws IOException;

	public boolean getShowDebug();

	public boolean getShowDoc();

	public boolean getShowMetric();

	public boolean getShowTest();

	public Resource getExtensionInstalledDir();

	public Resource getExtensionAvailableDir();

	public JavaSettings getJavaSettings();

	public JavaSettings getJavaSettings(String id);

	public void setJavaSettings(String id, JavaSettings js);

	public Resource getMavenDir();

	public Collection<String> getAIEngineNames();

	public AIEngine getAIEngine(String name);

	public Map<String, String> getAIEngineErrors();

	public void recordAIEngineError(String name, String error);

	default void recordAIEngineError(String name, String error, Exception cause) {
		recordAIEngineError(name, error);
	}

	default Exception getAIEngineError(String name) {
		return null;
	}

	public SecretProvider getSecretProvider(String name) throws ApplicationException;

	public Map<String, SecretProvider> getSecretProviders();

	public AIEnginePool getAIEnginePool();

	public CFMLEngine getEngine();

	public boolean getDateCasterClassicStyle();

	public ConfigPro resetMappings();

	public ConfigPro resetRestMappings();

	public boolean isLoggingLoaded();

	public String getId();

	public Repository[] getMavenRepository();

	public Repository[] getMavenSnapshotRepository();

	public String getDapSecret();

	public boolean getDapBreakpoint();

	public String replacePlaceHolder(String str);

	public String replacePlaceHolder(String str, Map<Key, String> customPlaceHolderData);

	public int getRequestTimeoutConcurrentRequestThreshold();

	public float getRequestTimeoutCPUThreshold();

	public float getRequestTimeoutMemoryThreshold();

}
