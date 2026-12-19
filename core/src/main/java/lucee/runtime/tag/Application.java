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
package lucee.runtime.tag;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.TimeZone;

import jakarta.servlet.jsp.tagext.DynamicAttributes;
import lucee.commons.io.CharsetUtil;
import lucee.commons.io.res.Resource;
import lucee.commons.io.res.util.ResourceUtil;
import lucee.commons.lang.CharsetX;
import lucee.commons.lang.StringUtil;
import lucee.runtime.Mapping;
import lucee.runtime.PageContextImpl;
import lucee.runtime.PageSource;
import lucee.runtime.cache.CacheConnection;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigFactoryImpl;
import lucee.runtime.config.ConfigPro;
import lucee.runtime.config.ConfigUtil;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.ExpressionException;
import lucee.runtime.exp.PageException;
import lucee.runtime.ext.tag.TagImpl;
import lucee.runtime.listener.AppListenerUtil;
import lucee.runtime.listener.ApplicationContext;
import lucee.runtime.listener.ApplicationContextSupport;
import lucee.runtime.listener.AuthCookieData;
import lucee.runtime.listener.ClassicApplicationContext;
import lucee.runtime.listener.JavaSettingsImpl;
import lucee.runtime.listener.ModernApplicationContext;
import lucee.runtime.listener.SerializationSettings;
import lucee.runtime.listener.SessionCookieData;
import lucee.runtime.net.proxy.ProxyDataImpl;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;
import lucee.runtime.op.date.DateCaster;
import lucee.runtime.orm.ORMUtil;
import lucee.runtime.regex.Regex;
import lucee.runtime.regex.RegexFactory;
import lucee.runtime.tag.listener.TagListener;
import lucee.runtime.type.Array;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.UDF;
import lucee.runtime.type.dt.TimeSpan;
import lucee.runtime.type.scope.Scope;
import lucee.runtime.type.scope.UndefinedImpl;
import lucee.runtime.type.util.KeyConstants;
import lucee.runtime.type.util.UDFUtil;

/**
 * Defines scoping for a CFML application, enables or disables storing client variables, and
 * specifies a client variable storage mechanism. By default, client variables are disabled. Also,
 * enables session variables and sets timeouts for session and application variables. Session and
 * application variables are stored in memory.
 *
 *
 *
 **/
public final class Application extends TagImpl implements DynamicAttributes {

	private static final int ACTION_CREATE = 0;
	private static final int ACTION_UPDATE = 1;

	private Boolean setClientCookies;
	private Boolean setDomainCookies;
	private Boolean setSessionManagement;
	private String clientstorage;
	private String sessionstorage;
	private Boolean setClientManagement;
	private TimeSpan applicationTimeout;
	private TimeSpan sessionTimeout;
	private TimeSpan clientTimeout;
	private TimeSpan sessionCommitInterval;
	private TimeSpan clientCommitInterval;
	private TimeSpan requestTimeout;
	private Mapping[] mappings;
	private Mapping[] customTagMappings;
	private Mapping[] componentMappings;
	private String secureJsonPrefix;
	private Boolean bufferOutput;
	private Boolean secureJson;
	private String scriptrotect;
	private Boolean typeChecking;
	private String encodeFor;
	private Object datasource;
	private Object defaultdatasource;
	private int loginstorage = Scope.SCOPE_UNDEFINED;

	// ApplicationContextImpl appContext;
	private String name = "";
	private int action = ACTION_CREATE;
	private int localMode = -1;
	private Object mailListener = null;
	private TagListener queryListener = null;
	private TagListener httpListener = null;
	private SerializationSettings serializationSettings;
	private Locale locale;
	private TimeZone timeZone;
	private Boolean nullSupport;
	private Boolean enableNULLSupport;
	private Boolean queryPSQ;
	private int queryVarUsage;
	private TimeSpan queryCachedAfter;

	private CharsetX webCharset;
	private CharsetX resourceCharset;
	private short sessionType = -1;
	private short wsType = -1;
	private Boolean sessionCluster;
	private Boolean clientCluster;
	private Boolean compression;

	private Boolean ormenabled;
	private Struct ormsettings;
	private Struct tag;
	private Struct s3;
	private Struct ftp;

	private Boolean triggerDataMember = null;
	private String cacheFunction;
	private String cacheQuery;
	private String cacheTemplate;
	private String cacheInclude;
	private String cacheObject;
	private String cacheResource;
	private String cacheHTTP;
	private String cacheFile;
	private String cacheWebservice;
	private Resource antiSamyPolicyResource;
	private Struct datasources;
	private Struct logs;
	private Array mails;
	private Struct ai;
	private Struct caches;
	private UDF onmissingtemplate;
	private short scopeCascading = -1;
	private Boolean searchQueries = null;
	private Boolean suppress;
	private Boolean cgiReadOnly = null;
	private Boolean formUrlAsStruct = null;
	private Boolean sameFormFieldsAsArray = null;
	private Boolean sameURLFieldsAsArray = null;
	private Boolean preciseMath = null;
	private short dateParser = -1;
	private Integer returnFormat = null;
	private SessionCookieData sessionCookie;
	private AuthCookieData authCookie;
	private Object functionpaths;
	private Struct proxy;
	private String blockedExtForFileUpload;
	private Struct javaSettings;
	private Struct xmlFeatures;
	private Map<Key, Object> dynAttrs;
	private Regex regex;
	private Boolean showDoc;
	private Boolean showDebug;
	private Boolean showMetric;
	private Boolean showTest;
	private Boolean show;

	private Boolean debuggingDatabase;
	private Boolean debuggingException;
	private Boolean debuggingDump;
	private Boolean debuggingTracing;
	private Boolean debuggingTimer;
	private Boolean debuggingImplicitAccess;
	private Boolean debuggingQueryUsage;
	private Boolean debuggingThread;
	private Boolean debuggingTemplate;

	@Override
	public void release() {
		super.release();
		setClientCookies = null;
		setDomainCookies = null;
		setSessionManagement = null;
		clientstorage = null;
		sessionstorage = null;
		setClientManagement = null;
		sessionTimeout = null;
		clientTimeout = null;
		sessionCommitInterval = null;
		clientCommitInterval = null;
		requestTimeout = null;
		applicationTimeout = null;
		mappings = null;
		customTagMappings = null;
		componentMappings = null;
		bufferOutput = null;
		secureJson = null;
		secureJsonPrefix = null;
		typeChecking = null;
		encodeFor = null;
		suppress = null;
		loginstorage = Scope.SCOPE_UNDEFINED;
		scriptrotect = null;
		functionpaths = null;
		proxy = null;
		datasource = null;
		defaultdatasource = null;
		datasources = null;
		logs = null;
		mails = null;
		ai = null;
		caches = null;
		this.name = "";
		action = ACTION_CREATE;
		localMode = -1;
		mailListener = null;
		queryListener = null;
		httpListener = null;
		serializationSettings = null;
		locale = null;
		timeZone = null;
		nullSupport = null;
		enableNULLSupport = null;
		queryPSQ = null;
		queryVarUsage = 0;
		queryCachedAfter = null;
		webCharset = null;
		resourceCharset = null;
		sessionType = -1;
		wsType = -1;
		sessionCluster = null;
		clientCluster = null;
		compression = null;

		ormenabled = null;
		ormsettings = null;
		tag = null;
		s3 = null;
		ftp = null;
		// appContext=null;

		triggerDataMember = null;
		cgiReadOnly = null;
		formUrlAsStruct = null;
		sameFormFieldsAsArray = null;
		sameURLFieldsAsArray = null;
		preciseMath = null;
		dateParser = -1;

		cacheFunction = null;
		cacheQuery = null;
		cacheTemplate = null;
		cacheObject = null;
		cacheResource = null;
		cacheInclude = null;
		cacheHTTP = null;
		cacheFile = null;
		cacheWebservice = null;
		antiSamyPolicyResource = null;
		onmissingtemplate = null;
		scopeCascading = -1;
		searchQueries = null;
		authCookie = null;
		sessionCookie = null;
		blockedExtForFileUpload = null;
		javaSettings = null;
		xmlFeatures = null;
		dynAttrs = null;
		regex = null;
		returnFormat = null;
		showDebug = null;
		showDoc = null;
		showMetric = null;
		showTest = null;
		show = null;

		this.debuggingDatabase = null;
		this.debuggingException = null;
		this.debuggingDump = null;
		this.debuggingTracing = null;
		this.debuggingTimer = null;
		this.debuggingImplicitAccess = null;
		this.debuggingQueryUsage = null;
		this.debuggingThread = null;
		this.debuggingTemplate = null;
	}

	@Override
	public void setDynamicAttribute(String uri, String localName, Object value) {
		setDynamicAttribute(uri, KeyImpl.init(localName), value);
	}

	public void setDynamicAttribute(String uri, Key localName, Object value) {
		if (dynAttrs == null) dynAttrs = new HashMap<Key, Object>();
		dynAttrs.put(localName, value);
	}

	/**
	 * set the value setclientcookies Yes or No. Yes enables client cookies. Default is Yes. If you set
	 * this attribute to "No", CFML does not automatically send the CFID and CFTOKEN cookies to the
	 * client browser; you must manually code CFID and CFTOKEN on the URL for every page that uses
	 * Session or Client variables.
	 * 
	 * @param setClientCookies value to set
	 **/
	public void setSetclientcookies(boolean setClientCookies) {
		this.setClientCookies = setClientCookies ? Boolean.TRUE : Boolean.FALSE;
		// getAppContext().setSetClientCookies(setClientCookies);
	}

	/**
	 * set the value setdomaincookies Yes or No. Sets the CFID and CFTOKEN cookies for a domain, not
	 * just a single host. Applications that are running on clusters must set this value to Yes. The
	 * default is No.
	 * 
	 * @param setDomainCookies value to set
	 **/
	public void setSetdomaincookies(boolean setDomainCookies) {
		this.setDomainCookies = setDomainCookies ? Boolean.TRUE : Boolean.FALSE;
		// getAppContext().setSetDomainCookies(setDomainCookies);
	}

	/**
	 * set the value sessionmanagement Yes or No. Yes enables session variables. Default is No.
	 * 
	 * @param setSessionManagement value to set
	 **/
	public void setSessionmanagement(boolean setSessionManagement) {
		this.setSessionManagement = setSessionManagement ? Boolean.TRUE : Boolean.FALSE;
		// getAppContext().setSetSessionManagement(setSessionManagement);
	}

	public void setSessioncookie(Struct data) {
		this.sessionCookie = AppListenerUtil.toSessionCookie(pageContext.getConfig(), data);
	}

	public void setAuthcookie(Struct data) {
		this.authCookie = AppListenerUtil.toAuthCookie(pageContext.getConfig(), data);
	}

	public void setBlockedextforfileupload(String blockedExt) {
		this.blockedExtForFileUpload = blockedExt;
	}

	public void setSearchresults(boolean searchQueries) {
		this.searchQueries = searchQueries;
	}

	/**
	 * @param datasource the datasource to set
	 * @throws PageException
	 */
	public void setDatasource(Object datasource) throws PageException {
		this.datasource = AppListenerUtil.toDefaultDatasource(pageContext.getConfig(), datasource, ThreadLocalPageContext.getLog(pageContext, "application"));
	}

	public void setDefaultdatasource(Object defaultdatasource) throws PageException {
		this.defaultdatasource = AppListenerUtil.toDefaultDatasource(pageContext.getConfig(), defaultdatasource, ThreadLocalPageContext.getLog(pageContext, "application"));
	}

	public void setDatasources(Struct datasources) {
		this.datasources = datasources;
	}

	public void setLogs(Struct logs) {
		this.logs = logs;
	}

	public void setMailservers(Array mails) {
		this.mails = mails;
	}

	public void setMails(Array mails) {
		this.mails = mails;
	}

	public void setAi(Struct ai) {
		this.ai = ai;
	}

	public void setCaches(Struct caches) {
		this.caches = caches;
	}

	public void setLocalmode(String strLocalMode) throws ApplicationException {
		this.localMode = AppListenerUtil.toLocalMode(strLocalMode);

	}

	public void setMaillistener(Object mailListener) {
		this.mailListener = mailListener;
	}

	public void setQuerylistener(Object listener) throws ApplicationException {
		this.queryListener = Query.toTagListener(listener);
	}

	public void setHttplistener(Object listener) throws ApplicationException {
		this.httpListener = Query.toTagListener(listener);
	}

	public void setSerializationsettings(Struct sct) {
		if (sct == null) return;
		this.serializationSettings = SerializationSettings.toSerializationSettings(sct);
	}

	public void setTimezone(TimeZone tz) {
		if (tz == null) return;
		this.timeZone = tz;

	}

	public void setNullsupport(boolean nullSupport) {
		this.nullSupport = nullSupport;
	}

	public void setEnablenullsupport(boolean enableNULLSupport) {
		this.enableNULLSupport = enableNULLSupport;
	}

	public void setVariableusage(String varUsage) throws ApplicationException {
		this.queryVarUsage = AppListenerUtil.toVariableUsage(varUsage);
	}

	public void setCachedafter(TimeSpan ts) {
		this.queryCachedAfter = ts;
	}

	public void setPsq(boolean psq) {
		this.queryPSQ = psq;
	}

	public void setScopecascading(String scopeCascading) throws ApplicationException {
		if (StringUtil.isEmpty(scopeCascading)) return;
		short NULL = -1;
		short tmp = ConfigUtil.toScopeCascading(scopeCascading, NULL);
		if (tmp == NULL) throw new ApplicationException("invalid value (" + scopeCascading + ") for attribute [ScopeCascading], valid values are [strict,small,standard]");
		this.scopeCascading = tmp;
	}

	public void setSearchQueries(boolean searchQueries) {
		this.searchQueries = searchQueries;
	}

	public void setSearchimplicitscopes(boolean searchImplicitScopes) {
		short tmp = ConfigUtil.toScopeCascading(searchImplicitScopes);
		this.scopeCascading = tmp;
	}

	public void setWebcharset(String charset) {
		if (StringUtil.isEmpty(charset)) return;
		webCharset = CharsetUtil.toCharsetX(charset);

	}

	public void setResourcecharset(String charset) {
		if (StringUtil.isEmpty(charset)) return;
		resourceCharset = CharsetUtil.toCharsetX(charset);

	}

	public void setLocale(Locale locale) {
		if (locale == null) return;
		this.locale = locale;

	}

	/**
	 * set the value clientstorage Specifies how the engine stores client variables
	 * 
	 * @param clientstorage value to set
	 **/
	public void setClientstorage(String clientstorage) {
		this.clientstorage = clientstorage;
	}

	public void setSessionstorage(String sessionstorage) {
		this.sessionstorage = sessionstorage;
	}

	/**
	 * set the value clientmanagement Yes or No. Enables client variables. Default is No.
	 * 
	 * @param setClientManagement value to set
	 **/
	public void setClientmanagement(boolean setClientManagement) {
		this.setClientManagement = setClientManagement ? Boolean.TRUE : Boolean.FALSE;
		// getAppContext().setSetClientManagement(setClientManagement);
	}

	/**
	 * set the value sessiontimeout Enter the CreateTimeSpan function and values in days, hours,
	 * minutes, and seconds, separated by commas, to specify the lifespan of session variables.
	 * 
	 * @param sessionTimeout value to set
	 **/
	public void setSessiontimeout(TimeSpan sessionTimeout) {
		this.sessionTimeout = sessionTimeout;
	}

	public void setSessiontype(String sessionType) throws ApplicationException {
		this.sessionType = AppListenerUtil.toSessionType(sessionType);
	}

	public void setWstype(String wstype) throws ApplicationException {
		this.wsType = AppListenerUtil.toWSType(wstype);
	}

	public void setClientcluster(boolean clientCluster) {
		this.clientCluster = clientCluster;
	}

	public void setSessioncluster(boolean sessionCluster) {
		this.sessionCluster = sessionCluster;
	}

	public void setClienttimeout(TimeSpan clientTimeout) {
		this.clientTimeout = clientTimeout;
	}

	public void setSessioncommitinterval(TimeSpan sessionCommitInterval) {
		this.sessionCommitInterval = sessionCommitInterval;
	}

	public void setClientcommitinterval(TimeSpan clientCommitInterval) {
		this.clientCommitInterval = clientCommitInterval;
	}

	public void setRequesttimeout(TimeSpan requestTimeout) {
		this.requestTimeout = requestTimeout;
	}

	public void setCachefunction(String cacheFunction) {
		if (StringUtil.isEmpty(cacheFunction, true)) return;
		this.cacheFunction = cacheFunction.trim();
	}

	public void setCachequery(String cacheQuery) {
		if (StringUtil.isEmpty(cacheQuery, true)) return;
		this.cacheQuery = cacheQuery.trim();
	}

	public void setCachetemplate(String cacheTemplate) {
		if (StringUtil.isEmpty(cacheTemplate, true)) return;
		this.cacheTemplate = cacheTemplate.trim();
	}

	public void setCacheinclude(String cacheInclude) {
		if (StringUtil.isEmpty(cacheInclude, true)) return;
		this.cacheInclude = cacheInclude.trim();
	}

	public void setCacheobject(String cacheObject) {
		if (StringUtil.isEmpty(cacheObject, true)) return;
		this.cacheObject = cacheObject.trim();
	}

	public void setCacheresource(String cacheResource) {
		if (StringUtil.isEmpty(cacheResource, true)) return;
		this.cacheResource = cacheResource.trim();
	}

	public void setCachehttp(String cacheHTTP) {
		if (StringUtil.isEmpty(cacheHTTP, true)) return;
		this.cacheHTTP = cacheHTTP.trim();
	}

	public void setCachefile(String cacheFile) {
		if (StringUtil.isEmpty(cacheFile, true)) return;
		this.cacheFile = cacheFile.trim();
	}

	public void setCachewebservice(String cacheWebservice) {
		if (StringUtil.isEmpty(cacheWebservice, true)) return;
		this.cacheWebservice = cacheWebservice.trim();
	}

	public void setCompression(boolean compress) {
		this.compression = compress;
	}

	public void setAntiSamyPolicyResource(String strAntiSamyPolicyResource) throws ExpressionException {
		this.antiSamyPolicyResource = ResourceUtil.toResourceExisting(pageContext, strAntiSamyPolicyResource);
	}

	public void setTriggerdatamember(boolean triggerDataMember) {
		this.triggerDataMember = triggerDataMember ? Boolean.TRUE : Boolean.FALSE;
	}

	public void setInvokeimplicitaccessor(boolean invokeimplicitaccessor) {
		setTriggerdatamember(invokeimplicitaccessor);
	}

	/**
	 * @param ormenabled the ormenabled to set
	 */
	public void setOrmenabled(boolean ormenabled) {
		this.ormenabled = ormenabled;
	}

	/**
	 * @param ormsettings the ormsettings to set
	 */
	public void setOrmsettings(Struct ormsettings) {
		this.ormsettings = ormsettings;
	}

	public void setTag(Struct tag) {
		this.tag = tag;
	}

	/**
	 * @param s3 the s3 to set
	 */
	public void setS3(Struct s3) {
		this.s3 = s3;
	}

	/**
	 * @param s3 the s3 to set
	 */
	public void setFtp(Struct ftp) {
		this.ftp = ftp;
	}

	/**
	 * set the value applicationtimeout Enter the CreateTimeSpan function and values in days, hours,
	 * minutes, and seconds, separated by commas, to specify the lifespan of application variables.
	 * 
	 * @param applicationTimeout value to set
	 **/
	public void setApplicationtimeout(TimeSpan applicationTimeout) {
		this.applicationTimeout = applicationTimeout;
		// getAppContext().setApplicationTimeout(applicationTimeout);
	}

	/**
	 * set the value name The name of your application. This name can be up to 64 characters long.
	 * Required for application and session variables, optional for client variables
	 * 
	 * @param name value to set
	 **/
	public void setName(String name) {
		this.name = name;
	}

	public void setAction(String strAction) throws ApplicationException {
		strAction = strAction.toLowerCase();
		if (strAction.equals("create")) action = ACTION_CREATE;
		else if (strAction.equals("update")) action = ACTION_UPDATE;
		else throw new ApplicationException("invalid action definition [" + strAction + "] for tag application, valid values are [create,update]");

	}

	public void setMappings(Struct mappings) throws PageException {
		this.mappings = AppListenerUtil.toMappings(pageContext.getConfig(), mappings, getSource());
		// getAppContext().setMappings(AppListenerUtil.toMappings(pageContext, mappings));
	}

	public void setCustomtagpaths(Object mappings) throws PageException {
		this.customTagMappings = AppListenerUtil.toCustomTagMappings(pageContext.getConfig(), mappings, getSource());
	}

	public void setComponentpaths(Object mappings) throws PageException {
		this.componentMappings = AppListenerUtil.toComponentMappings(pageContext.getConfig(), mappings, getSource());
	}

	public void setFunctionpaths(Object functionpaths) {
		this.functionpaths = functionpaths;
	}

	public void setJavasettings(Struct javaSettings) {
		this.javaSettings = javaSettings;
	}

	public void setSecurejsonprefix(String secureJsonPrefix) {
		this.secureJsonPrefix = secureJsonPrefix;
		// getAppContext().setSecureJsonPrefix(secureJsonPrefix);
	}

	public void setSecurejson(boolean secureJson) {
		this.secureJson = secureJson ? Boolean.TRUE : Boolean.FALSE;
		// getAppContext().setSecureJson(secureJson);
	}

	public void setBufferoutput(boolean bufferOutput) {
		this.bufferOutput = bufferOutput ? Boolean.TRUE : Boolean.FALSE;
		// getAppContext().setSecureJson(secureJson);
	}

	/**
	 * @param loginstorage The loginstorage to set.
	 * @throws ApplicationException
	 */
	public void setLoginstorage(String loginstorage) throws ApplicationException {
		loginstorage = loginstorage.toLowerCase();
		if (loginstorage.equals("session")) this.loginstorage = Scope.SCOPE_SESSION;
		else throw new ApplicationException("invalid loginStorage definition [" + loginstorage + "] for tag application, valid values are [session]");
	}

	/**
	 * @param scriptrotect the scriptrotect to set
	 */
	public void setScriptprotect(String strScriptrotect) {
		this.scriptrotect = strScriptrotect;
	}

	public void setProxy(Struct proxy) {
		this.proxy = proxy;
	}

	public void setEncodefor(String encodeFor) {
		this.encodeFor = encodeFor;
	}

	public void setTypechecking(boolean typeChecking) {
		this.typeChecking = typeChecking;
	}

	public void setSuppressremotecomponentcontent(boolean suppress) {
		this.suppress = suppress;
	}

	public void setOnmissingtemplate(Object oUDF) throws PageException {
		this.onmissingtemplate = Caster.toFunction(oUDF);
	}

	public void setCgireadonly(boolean cgiReadOnly) {
		this.cgiReadOnly = cgiReadOnly;
	}

	/**
	 * LDEV-5685: same as this.formUrlAsStruct in Application.cfc
	 */
	public void setFormurlasstruct(boolean formUrlAsStruct) {
		this.formUrlAsStruct = formUrlAsStruct;
	}

	/**
	 * LDEV-7105: same as this.sameFormFieldsAsArray in Application.cfc
	 */
	public void setSameformfieldsasarray(boolean sameFormFieldsAsArray) {
		this.sameFormFieldsAsArray = sameFormFieldsAsArray;
	}

	/**
	 * LDEV-7105: same as this.sameURLFieldsAsArray in Application.cfc
	 */
	public void setSameurlfieldsasarray(boolean sameURLFieldsAsArray) {
		this.sameURLFieldsAsArray = sameURLFieldsAsArray;
	}

	public void setPrecisemath(boolean preciseMath) {
		this.preciseMath = preciseMath;
	}

	public void setDateparser(String dateParser) throws ApplicationException {
		this.dateParser = DateCaster.toDateParser(dateParser, (short) -1);
		if (this.dateParser == -1) throw new ApplicationException("invalid value [" + dateParser + "] for the attribute [dateParser], valid values are [simple, locale]");
	}

	public void setReturnformat(String returnFormat) throws PageException {
		this.returnFormat = UDFUtil.toReturnFormat(returnFormat);
	}

	public void setXmlfeatures(Struct xmlFeatures) {
		this.xmlFeatures = xmlFeatures;
	}

	public void setShowdoc(boolean showDoc) {
		this.showDoc = showDoc;
	}

	public void setShowdebug(boolean showDebug) {
		this.showDebug = showDebug;
	}

	public void setShowmetric(boolean showMetric) {
		this.showMetric = showMetric;
	}

	public void setShowtest(boolean showTest) {
		this.showTest = showTest;
	}

	public void setShow(boolean show) {
		this.show = show;
	}

	public void setRegex(Object data) throws PageException {
		if (Decision.isSimpleValue(data)) {
			regex = RegexFactory.toRegex(pageContext.getConfig(), Caster.toString(data));
		}
		else {
			Struct sct = Caster.toStruct(data);
			Object o = sct.get(KeyConstants._type, null);
			if (o == null) o = sct.get("engine", null);
			if (o == null) o = sct.get("dialect", null);
			if (o != null) {
				regex = RegexFactory.toRegex(pageContext.getConfig(), Caster.toString(o));
			}
		}
	}

	public void setDebuggingdatabase(boolean b) {
		debuggingDatabase = b;
	}

	public void setDebuggingexception(boolean b) {
		debuggingException = b;
	}

	public void setDebuggingtemplate(boolean b) {
		debuggingTemplate = b;
	}

	public void setDebuggingdump(boolean b) {
		debuggingDump = b;
	}

	public void setDebuggingtracing(boolean b) {
		debuggingTracing = b;
	}

	public void setDebuggingtimer(boolean b) {
		debuggingTimer = b;
	}

	public void setDebuggingimplicitaccess(boolean b) {
		debuggingImplicitAccess = b;
	}

	public void setDebuggingqueryusage(boolean b) {
		debuggingQueryUsage = b;
	}

	public void setDebuggingthread(boolean b) {
		debuggingThread = b;
	}

	@Override
	public int doStartTag() throws PageException {

		ApplicationContext ac = null;
		boolean initORM = false;

		if (action == ACTION_UPDATE) {
			ac = pageContext.getApplicationContext();
			// no update because the current context has a different name
			if (!StringUtil.isEmpty(name) && !name.equalsIgnoreCase(ac.getName())) ac = null;
			else {
				initORM = set(ac, true);
				pageContext.setApplicationContext(ac); // we need to make this, so Lucee does not miss any change
			}
		}
		// if we do not update we have to create a new one
		if (ac == null) {
			PageSource ps = pageContext.getCurrentPageSource(null);
			ac = new ClassicApplicationContext(pageContext.getConfig(), name, false, ps == null ? null : ps.getResourceTranslated(pageContext));
			initORM = set(ac, false);
			pageContext.setApplicationContext(ac);
		}

		// scope cascading
		if (((UndefinedImpl) pageContext.undefinedScope()).getScopeCascadingType() != ac.getScopeCascading()) {
			pageContext.undefinedScope().initialize(pageContext);
		}

		// ORM
		if (initORM) ORMUtil.resetEngine(pageContext, false);

		return SKIP_BODY;
	}

	private Resource getSource() throws PageException {
		PageSource curr = pageContext.getCurrentPageSource();
		if (curr == null) return null;
		return ResourceUtil.getResource(pageContext, curr);
	}

	private boolean set(ApplicationContext ac, boolean update) throws PageException {
		if (dynAttrs != null && ac instanceof ClassicApplicationContext) {
			ClassicApplicationContext cac = (ClassicApplicationContext) ac;
			cac.setCustomAttributes(dynAttrs);
			dynAttrs = null;
		}

		if (applicationTimeout != null) ac.setApplicationTimeout(applicationTimeout);
		if (sessionTimeout != null) ac.setSessionTimeout(sessionTimeout);
		if (clientTimeout != null) ac.setClientTimeout(clientTimeout);
		if (ac instanceof ApplicationContextSupport) {
			ApplicationContextSupport acs = (ApplicationContextSupport) ac;
			if (sessionCommitInterval != null) acs.setSessionCommitInterval(sessionCommitInterval);
			if (clientCommitInterval != null) acs.setClientCommitInterval(clientCommitInterval);
		}
		if (requestTimeout != null) ac.setRequestTimeout(requestTimeout);
		if (clientstorage != null) {
			ac.setClientstorage(clientstorage);
		}
		if (sessionstorage != null) {
			ac.setSessionstorage(sessionstorage);
		}
		if (customTagMappings != null) ac.setCustomTagMappings(customTagMappings);
		if (componentMappings != null) ac.setComponentMappings(componentMappings);
		if (mappings != null) ac.setMappings(mappings);
		if (loginstorage != Scope.SCOPE_UNDEFINED) ac.setLoginStorage(loginstorage);
		if (!StringUtil.isEmpty(datasource)) {
			ac.setDefDataSource(datasource);
			ac.setORMDataSource(datasource);
		}
		if (!StringUtil.isEmpty(defaultdatasource)) ac.setDefDataSource(defaultdatasource);
		if (datasources != null) {
			try {
				ac.setDataSources(AppListenerUtil.toDataSources(pageContext.getConfig(), datasources, ThreadLocalPageContext.getLog(pageContext, "application")));
			}
			catch (Exception e) {
				throw Caster.toPageException(e);
			}
		}
		if (logs != null) {
			try {
				ApplicationContextSupport acs = (ApplicationContextSupport) ac;
				acs.setLoggers(ApplicationContextSupport.initLog(pageContext.getConfig(), logs));
			}
			catch (Exception e) {
				throw Caster.toPageException(e);
			}
		}
		if (mails != null) {
			ApplicationContextSupport acs = (ApplicationContextSupport) ac;
			try {
				acs.setMailServers(AppListenerUtil.toMailServers(pageContext.getConfig(), mails, null));
			}
			catch (Exception e) {
				throw Caster.toPageException(e);
			}
		}
		if (ai != null) {
			ApplicationContextSupport acs = (ApplicationContextSupport) ac;
			acs.setAIEngines(ConfigFactoryImpl._loadAIStrict(pageContext.getConfig(), ai));
		}
		if (caches != null) {
			try {
				ApplicationContextSupport acs = (ApplicationContextSupport) ac;
				Iterator<Entry<Key, Object>> it = caches.entryIterator();
				Entry<Key, Object> e;
				String name;
				Struct sct;
				while (it.hasNext()) {
					e = it.next();
					// default value by name
					if (!StringUtil.isEmpty(name = Caster.toString(e.getValue(), null))) {
						setDefault(ac, e.getKey(), name);
					}
					// cache definition
					else if ((sct = Caster.toStruct(e.getValue(), null)) != null) {
						CacheConnection cc = ModernApplicationContext.toCacheConnection(pageContext.getConfig(), e.getKey().getString(), sct);
						if (cc != null) {
							name = e.getKey().getString();
							acs.setCacheConnection(name, cc);

							// key is a cache type
							setDefault(ac, e.getKey(), name);

							// default key
							Key def = Caster.toKey(sct.get(KeyConstants._default, null), null);
							if (def != null) setDefault(ac, def, name);

						}
					}
				}
			}
			catch (Exception e) {
				throw Caster.toPageException(e);
			}
		}

		if (onmissingtemplate != null && ac instanceof ClassicApplicationContext) {
			((ClassicApplicationContext) ac).setOnMissingTemplate(onmissingtemplate);
		}

		ApplicationContextSupport acs = (ApplicationContextSupport) ac;

		if (scriptrotect != null) ac.setScriptProtect(AppListenerUtil.translateScriptProtect(scriptrotect, 0));
		if (functionpaths != null) acs.setFunctionDirectories(AppListenerUtil.loadResources(pageContext.getConfig(), ac, functionpaths, true));
		if (proxy != null) acs.setProxyData(ProxyDataImpl.toProxyData(proxy, null));
		if (bufferOutput != null) ac.setBufferOutput(bufferOutput.booleanValue());
		if (secureJson != null) ac.setSecureJson(secureJson.booleanValue());
		if (typeChecking != null) ac.setTypeChecking(typeChecking.booleanValue());
		if (encodeFor != null) acs.setEncodeFor(encodeFor);
		if (suppress != null) ac.setSuppressContent(suppress.booleanValue());
		if (secureJsonPrefix != null) ac.setSecureJsonPrefix(secureJsonPrefix);
		if (setClientCookies != null) ac.setSetClientCookies(setClientCookies.booleanValue());
		if (setClientManagement != null) ac.setSetClientManagement(setClientManagement.booleanValue());
		if (setDomainCookies != null) ac.setSetDomainCookies(setDomainCookies.booleanValue());
		if (setSessionManagement != null) ac.setSetSessionManagement(setSessionManagement.booleanValue());
		if (localMode != -1) ac.setLocalMode(localMode);
		if (mailListener != null) ac.setMailListener(mailListener);
		if (queryListener != null) ac.setQueryListener(queryListener);
		if (httpListener != null) ((ApplicationContextSupport) ac).setHttpListener(httpListener);
		if (serializationSettings != null) ac.setSerializationSettings(serializationSettings);
		if (locale != null) ac.setLocale(locale);
		if (timeZone != null) ac.setTimeZone(timeZone);
		if (nullSupport != null) ac.setFullNullSupport(nullSupport);
		if (enableNULLSupport != null) ac.setFullNullSupport(enableNULLSupport);
		if (queryPSQ != null) ac.setQueryPSQ(queryPSQ);
		if (queryVarUsage != 0) ac.setQueryVarUsage(queryVarUsage);
		if (queryCachedAfter != null) ac.setQueryCachedAfter(queryCachedAfter);
		if (webCharset != null) ac.setWebCharset(webCharset.toCharset());
		if (resourceCharset != null) ac.setResourceCharset(resourceCharset.toCharset());
		if (sessionType != -1) ac.setSessionType(sessionType);
		if (wsType != -1) ac.setWSType(wsType);
		if (triggerDataMember != null) ac.setTriggerComponentDataMember(triggerDataMember.booleanValue());
		if (compression != null) ac.setAllowCompression(compression.booleanValue());
		if (cacheFunction != null) ac.setDefaultCacheName(Config.CACHE_TYPE_FUNCTION, cacheFunction);
		if (cacheObject != null) ac.setDefaultCacheName(Config.CACHE_TYPE_OBJECT, cacheObject);
		if (cacheQuery != null) ac.setDefaultCacheName(Config.CACHE_TYPE_QUERY, cacheQuery);
		if (cacheResource != null) ac.setDefaultCacheName(Config.CACHE_TYPE_RESOURCE, cacheResource);
		if (cacheTemplate != null) ac.setDefaultCacheName(Config.CACHE_TYPE_TEMPLATE, cacheTemplate);
		if (cacheInclude != null) ac.setDefaultCacheName(Config.CACHE_TYPE_INCLUDE, cacheInclude);
		if (cacheHTTP != null) ac.setDefaultCacheName(Config.CACHE_TYPE_HTTP, cacheHTTP);
		if (cacheFile != null) ac.setDefaultCacheName(Config.CACHE_TYPE_FILE, cacheFile);
		if (cacheWebservice != null) ac.setDefaultCacheName(Config.CACHE_TYPE_WEBSERVICE, cacheWebservice);
		if (antiSamyPolicyResource != null) ac.setAntiSamyPolicyResource(antiSamyPolicyResource);
		if (sessionCookie != null) acs.setSessionCookie(sessionCookie);
		if (authCookie != null) acs.setAuthCookie(authCookie);
		if (tag != null) ac.setTagAttributeDefaultValues(pageContext, tag);
		if (clientCluster != null) ac.setClientCluster(clientCluster.booleanValue());
		if (sessionCluster != null) ac.setSessionCluster(sessionCluster.booleanValue());
		if (cgiReadOnly != null) ac.setCGIScopeReadonly(cgiReadOnly.booleanValue());
		if (preciseMath != null) {
			ac.setPreciseMath(preciseMath.booleanValue());
			if (pageContext instanceof PageContextImpl) ((PageContextImpl) pageContext).resetPreciseMath();
		}
		if (dateParser != -1) acs.setDateParser(dateParser);
		if (returnFormat != null) ac.setReturnFormat(returnFormat.intValue());
		if (s3 != null) ac.setS3(AppListenerUtil.toS3(s3));
		if (ftp != null) ac.setFTP(AppListenerUtil.toFTP(ftp));

		// Scope cascading
		if (scopeCascading != -1) ac.setScopeCascading(scopeCascading);
		// LDEV-5685
		if (formUrlAsStruct != null) {
			if (ac instanceof ClassicApplicationContext) ((ClassicApplicationContext) ac).setFormUrlAsStruct(pageContext, formUrlAsStruct.booleanValue());
			else if (ac instanceof ModernApplicationContext) ((ModernApplicationContext) ac).setFormUrlAsStruct(pageContext, formUrlAsStruct.booleanValue());
		}
		// LDEV-7105
		if (sameFormFieldsAsArray != null) {
			if (ac instanceof ClassicApplicationContext)
				((ClassicApplicationContext) ac).setSameFieldAsArray(pageContext, Scope.SCOPE_FORM, sameFormFieldsAsArray.booleanValue());
			else if (ac instanceof ModernApplicationContext)
				((ModernApplicationContext) ac).setSameFieldAsArray(pageContext, Scope.SCOPE_FORM, sameFormFieldsAsArray.booleanValue());
		}
		if (sameURLFieldsAsArray != null) {
			if (ac instanceof ClassicApplicationContext)
				((ClassicApplicationContext) ac).setSameFieldAsArray(pageContext, Scope.SCOPE_URL, sameURLFieldsAsArray.booleanValue());
			else if (ac instanceof ModernApplicationContext)
				((ModernApplicationContext) ac).setSameFieldAsArray(pageContext, Scope.SCOPE_URL, sameURLFieldsAsArray.booleanValue());
		}
		if (blockedExtForFileUpload != null) {
			if (ac instanceof ClassicApplicationContext) {
				((ClassicApplicationContext) ac).setBlockedextforfileupload(blockedExtForFileUpload);
			}
		}

		if (ac instanceof ApplicationContextSupport) {
			ApplicationContextSupport appContextSup = ((ApplicationContextSupport) ac);

			if (javaSettings != null) appContextSup.setJavaSettings(JavaSettingsImpl.getInstance(ThreadLocalPageContext.getConfigServer(pageContext), javaSettings, null));
			if (xmlFeatures != null) appContextSup.setXmlFeatures(xmlFeatures);
			if (searchQueries != null) appContextSup.setAllowImplicidQueryCall(searchQueries.booleanValue());
			if (regex != null) appContextSup.setRegex(regex);

			if (show != null) {
				appContextSup.setShowDebug(show.booleanValue());
				appContextSup.setShowDoc(show.booleanValue());
				appContextSup.setShowMetric(show.booleanValue());
				appContextSup.setShowTest(show.booleanValue());
			}
			// overrule previous with specific
			if (showDebug != null) appContextSup.setShowDebug(showDebug.booleanValue());
			if (showDoc != null) appContextSup.setShowDoc(showDoc.booleanValue());
			if (showMetric != null) appContextSup.setShowMetric(showMetric.booleanValue());
			if (showTest != null) appContextSup.setShowTest(showTest.booleanValue());

			if (debuggingDatabase != null) {
				if (debuggingDatabase.booleanValue()) appContextSup.setDebugOptions(ConfigPro.DEBUG_DATABASE);
				else appContextSup.remDebugOptions(ConfigPro.DEBUG_DATABASE);
			}
			if (debuggingDump != null) {
				if (debuggingDump.booleanValue()) appContextSup.setDebugOptions(ConfigPro.DEBUG_DUMP);
				else appContextSup.remDebugOptions(ConfigPro.DEBUG_DUMP);
			}
			if (debuggingException != null) {
				if (debuggingException.booleanValue()) appContextSup.setDebugOptions(ConfigPro.DEBUG_EXCEPTION);
				else appContextSup.remDebugOptions(ConfigPro.DEBUG_EXCEPTION);
			}
			if (debuggingImplicitAccess != null) {
				if (debuggingImplicitAccess.booleanValue()) appContextSup.setDebugOptions(ConfigPro.DEBUG_IMPLICIT_ACCESS);
				else appContextSup.remDebugOptions(ConfigPro.DEBUG_IMPLICIT_ACCESS);
			}
			if (debuggingQueryUsage != null) {
				if (debuggingQueryUsage.booleanValue()) appContextSup.setDebugOptions(ConfigPro.DEBUG_QUERY_USAGE);
				else appContextSup.remDebugOptions(ConfigPro.DEBUG_QUERY_USAGE);
			}
			if (debuggingTemplate != null) {
				if (debuggingTemplate.booleanValue()) appContextSup.setDebugOptions(ConfigPro.DEBUG_TEMPLATE);
				else appContextSup.remDebugOptions(ConfigPro.DEBUG_TEMPLATE);
			}
			if (debuggingThread != null) {
				if (debuggingThread.booleanValue()) appContextSup.setDebugOptions(ConfigPro.DEBUG_THREAD);
				else appContextSup.remDebugOptions(ConfigPro.DEBUG_THREAD);
			}
			if (debuggingTimer != null) {
				if (debuggingTimer.booleanValue()) appContextSup.setDebugOptions(ConfigPro.DEBUG_TIMER);
				else appContextSup.remDebugOptions(ConfigPro.DEBUG_TIMER);
			}
			if (debuggingTracing != null) {
				if (debuggingTracing.booleanValue()) appContextSup.setDebugOptions(ConfigPro.DEBUG_TRACING);
				else appContextSup.remDebugOptions(ConfigPro.DEBUG_TRACING);
			}
		}

		// ORM
		boolean initORM = false;
		if (!update) {
			if (ormenabled == null) ormenabled = false;
			if (ormsettings == null) ormsettings = new StructImpl();
		}
		if (ormenabled != null) ac.setORMEnabled(ormenabled);
		if (ac.isORMEnabled()) {
			initORM = true;
			if (ormsettings != null) AppListenerUtil.setORMConfiguration(pageContext, ac, ormsettings);
		}
		return initORM;
	}

	private static void setDefault(ApplicationContext ac, Key type, String cacheName) {
		if (KeyConstants._function.equals(type)) ac.setDefaultCacheName(Config.CACHE_TYPE_FUNCTION, cacheName);
		else if (KeyConstants._object.equals(type)) ac.setDefaultCacheName(Config.CACHE_TYPE_OBJECT, cacheName);
		else if (KeyConstants._query.equals(type)) ac.setDefaultCacheName(Config.CACHE_TYPE_QUERY, cacheName);
		else if (KeyConstants._resource.equals(type)) ac.setDefaultCacheName(Config.CACHE_TYPE_RESOURCE, cacheName);
		else if (KeyConstants._template.equals(type)) ac.setDefaultCacheName(Config.CACHE_TYPE_TEMPLATE, cacheName);
		else if (KeyConstants._include.equals(type)) ac.setDefaultCacheName(Config.CACHE_TYPE_INCLUDE, cacheName);
		else if (KeyConstants._http.equals(type)) ac.setDefaultCacheName(Config.CACHE_TYPE_HTTP, cacheName);
		else if (KeyConstants._file.equals(type)) ac.setDefaultCacheName(Config.CACHE_TYPE_FILE, cacheName);
		else if (KeyConstants._webservice.equals(type)) ac.setDefaultCacheName(Config.CACHE_TYPE_WEBSERVICE, cacheName);
	}

	@Override
	public int doEndTag() {
		return EVAL_PAGE;
	}
}