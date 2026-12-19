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
package lucee.runtime;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.Stack;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.el.ELContext;
import jakarta.servlet.Servlet;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.el.ExpressionEvaluator;
import jakarta.servlet.jsp.el.VariableResolver;
import jakarta.servlet.jsp.tagext.BodyContent;
import jakarta.servlet.jsp.tagext.BodyTag;
import jakarta.servlet.jsp.tagext.Tag;
import jakarta.servlet.jsp.tagext.TryCatchFinally;
import lucee.commons.db.DBUtil;
import lucee.commons.io.BodyContentStack;
import lucee.commons.io.IOUtil;
import lucee.commons.io.SystemUtil;
import lucee.commons.io.cache.exp.CacheException;
import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.commons.io.res.Resource;
import lucee.commons.lang.ClassException;
import lucee.commons.lang.ClassUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.HTMLEntities;
import lucee.commons.lang.StringUtil;
import lucee.commons.lang.mimetype.MimeType;
import lucee.commons.lang.types.RefBoolean;
import lucee.commons.lang.types.RefBooleanImpl;
import lucee.commons.lock.KeyLock;
import lucee.commons.lock.Lock;
import lucee.commons.net.HTTPUtil;
import lucee.intergral.fusiondebug.server.FDSignal;
import lucee.loader.engine.CFMLEngine;
import lucee.runtime.ai.AIEngine;
import lucee.runtime.ai.AIEngineFactory;
import lucee.runtime.ai.AISession;
import lucee.runtime.ai.Conversation;
import lucee.runtime.cache.CacheConnection;
import lucee.runtime.cache.CacheUtil;
import lucee.runtime.cache.tag.CacheHandler;
import lucee.runtime.cache.tag.CacheHandlerCollectionImpl;
import lucee.runtime.cache.tag.CacheHandlerPro;
import lucee.runtime.cache.tag.CacheItem;
import lucee.runtime.cache.tag.include.IncludeCacheItem;
import lucee.runtime.component.ComponentLoader;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigPro;
import lucee.runtime.config.ConfigUtil;
import lucee.runtime.config.ConfigWeb;
import lucee.runtime.config.ConfigWebPro;
import lucee.runtime.config.Constants;
import lucee.runtime.config.NullSupportHelper;
import lucee.runtime.config.Password;
import lucee.runtime.converter.JSONConverter;
import lucee.runtime.converter.JSONDateFormat;
import lucee.runtime.db.DataSource;
import lucee.runtime.db.DataSourceManager;
import lucee.runtime.db.DatasourceManagerImpl;
import lucee.runtime.debug.ActiveLock;
import lucee.runtime.debug.ActiveQuery;
import lucee.runtime.debug.DebugCFMLWriter;
import lucee.runtime.debug.DebugEntryTemplate;
import lucee.runtime.debug.Debugger;
import lucee.runtime.debug.DebuggerImpl;
import lucee.runtime.debug.DebuggerListener;
import lucee.runtime.debug.DebuggerRegistry;
import lucee.runtime.dump.DumpUtil;
import lucee.runtime.dump.DumpWriter;
import lucee.runtime.engine.DebuggerExecutionLog;
import lucee.runtime.engine.ExecutionLog;
import lucee.runtime.err.ErrorPage;
import lucee.runtime.err.ErrorPageImpl;
import lucee.runtime.err.ErrorPagePool;
import lucee.runtime.esapi.ESAPIUtil;
import lucee.runtime.exp.Abort;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.CasterException;
import lucee.runtime.exp.DatabaseException;
import lucee.runtime.exp.ExceptionHandler;
import lucee.runtime.exp.ExpressionException;
import lucee.runtime.exp.MissingIncludeException;
import lucee.runtime.exp.NoLongerSupported;
import lucee.runtime.exp.PageException;
import lucee.runtime.exp.PageExceptionBox;
import lucee.runtime.exp.PageExceptionImpl;
import lucee.runtime.exp.PageRuntimeException;
import lucee.runtime.exp.PageServletException;
import lucee.runtime.exp.RequestTimeoutException;
import lucee.runtime.ext.tag.TagImpl;
import lucee.runtime.functions.dynamicEvaluation.Serialize;
import lucee.runtime.interpreter.CFMLExpressionInterpreter;
import lucee.runtime.interpreter.VariableInterpreter;
import lucee.runtime.listener.ApplicationContext;
import lucee.runtime.listener.ApplicationContextSupport;
import lucee.runtime.listener.ApplicationListener;
import lucee.runtime.listener.ClassicApplicationContext;
import lucee.runtime.listener.JavaSettings;
import lucee.runtime.listener.JavaSettingsImpl;
import lucee.runtime.listener.ModernAppListenerException;
import lucee.runtime.listener.NoneAppListener;
import lucee.runtime.listener.SerializationSettings;
import lucee.runtime.listener.SessionCookieData;
import lucee.runtime.listener.SessionCookieDataImpl;
import lucee.runtime.monitor.RequestMonitor;
import lucee.runtime.monitor.RequestMonitorPro;
import lucee.runtime.net.http.HTTPServletRequestWrap;
import lucee.runtime.net.http.ReqRspUtil;
// import lucee.runtime.net.mail.ServerImpl; // removed with mail functionality
import lucee.runtime.net.proxy.ProxyData;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;
import lucee.runtime.orm.ORMConfiguration;
import lucee.runtime.orm.ORMEngine;
import lucee.runtime.orm.ORMSession;
import lucee.runtime.regex.Regex;
import lucee.runtime.rest.RestRequestListener;
import lucee.runtime.rest.RestUtil;
import lucee.runtime.security.Credential;
import lucee.runtime.security.CredentialImpl;
import lucee.runtime.security.ScriptProtect;
import lucee.runtime.tag.Login;
import lucee.runtime.tag.TagHandlerPool;
import lucee.runtime.tag.TagUtil;
import lucee.runtime.thread.ThreadsImpl;
import lucee.runtime.type.Array;
import lucee.runtime.type.Collection;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.Iterator;
import lucee.runtime.type.util.ListUtil;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.LiteralValue;
import lucee.runtime.type.Query;
import lucee.runtime.type.SVArray;
import lucee.runtime.type.Struct;
import lucee.runtime.type.ArrayImpl;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.UDF;
import lucee.runtime.type.dt.TimeSpan;
import lucee.runtime.type.it.ItAsEnum;
import lucee.runtime.type.ref.Reference;
import lucee.runtime.type.ref.VariableReference;
import lucee.runtime.type.scope.Application;
import lucee.runtime.type.scope.Argument;
import lucee.runtime.type.scope.ArgumentImpl;
import lucee.runtime.type.scope.CFThread;
import lucee.runtime.type.scope.CGI;
import lucee.runtime.type.scope.CGIImpl;
import lucee.runtime.type.scope.CGIImplReadOnly;
import lucee.runtime.type.scope.Client;
import lucee.runtime.type.scope.ClosureScope;
import lucee.runtime.type.scope.Cluster;
import lucee.runtime.type.scope.Cookie;
import lucee.runtime.type.scope.CookieImpl;
import lucee.runtime.type.scope.Form;
import lucee.runtime.type.scope.FormImpl;
import lucee.runtime.type.scope.JSession;
import lucee.runtime.type.scope.Local;
import lucee.runtime.type.scope.LocalNotSupportedScope;
import lucee.runtime.type.scope.Request;
import lucee.runtime.type.scope.RequestLinked;
import lucee.runtime.type.scope.RequestStandalone;
import lucee.runtime.type.scope.Scope;
import lucee.runtime.type.scope.ScopeContext;
import lucee.runtime.type.scope.ScopeFactory;
import lucee.runtime.type.scope.ScopeSupport;
import lucee.runtime.type.scope.Server;
import lucee.runtime.type.scope.Session;
import lucee.runtime.type.scope.Threads;
import lucee.runtime.type.scope.URL;
import lucee.runtime.type.scope.URLForm;
import lucee.runtime.type.scope.URLImpl;
import lucee.runtime.type.scope.Undefined;
import lucee.runtime.type.scope.UndefinedImpl;
import lucee.runtime.type.scope.UrlFormImpl;
import lucee.runtime.type.scope.Variables;
import lucee.runtime.type.scope.VariablesImpl;
import lucee.runtime.type.util.ArrayUtil;
import lucee.runtime.type.util.CollectionUtil;
import lucee.runtime.type.util.KeyConstants;
import lucee.runtime.util.CFIDUtil;
import lucee.runtime.util.PageContextUtil;
import lucee.runtime.util.VariableUtil;
import lucee.runtime.util.VariableUtilImpl;
import lucee.runtime.writer.BodyContentUtil;
import lucee.runtime.writer.CFMLWriter;
import lucee.runtime.writer.CFMLWriterImpl;
import lucee.runtime.writer.CFMLWriterWS;
import lucee.runtime.writer.CFMLWriterWSLight;
import lucee.runtime.writer.CFMLWriterWSPref;
import lucee.runtime.writer.DevNullBodyContent;
import lucee.runtime.writer.WriterPool;
import lucee.transformer.util.SourceCode;

/**
 * page context for every page object. the PageContext is a jsp page context expanded by CFML
 * functionality. for example you have the method getSession to get jsp combatible session object
 * (HTTPSession) and with sessionScope() you get CFML combatible session object (Struct,Scope).
 */
public final class PageContextImpl extends PageContext {

	private static final RefBoolean DUMMY_BOOL = new RefBooleanImpl(false);
	private static final boolean JAVA_SETTING_CLASSIC_MODE = false;
	private static int counter = 0;
	private static final boolean LINKED_REQUEST = Caster.toBooleanValue(SystemUtil.getSystemPropOrEnvVar("lucee.request.linked", null), true);

	/**
	 * Field <code>pathList</code>
	 */
	private final ArrayList<UDF> udfs = new ArrayList<UDF>();
	private final ArrayList<PageSource> pathList = new ArrayList<PageSource>();
	private final ArrayList<PageSource> includePathList = new ArrayList<PageSource>();
	private Map<String, String> callStackPaths;
	private final Set<PageSource> includeOnce = new HashSet<PageSource>();

	/**
	 * Field <code>executionTime</code>
	 */
	protected long executionTime = 0;

	private HTTPServletRequestWrap req;
	private HttpServletResponse rsp;
	private HttpServlet servlet;
	private String remoteAddr;

	private JspWriter writer;
	private JspWriter forceWriter;
	// whitespace management defined by the application (Application.cfc) and by the request (cfsetting),
	// 0 means not defined
	private int appWriterType;
	private int requestWriterType;
	private BodyContentStack bodyContentStack;
	private DevNullBodyContent devNull;
	// intentionally not nulled in release() — survives borrow/release cycles for reuse
	private final WriterPool writerPool = new WriterPool();

	private ConfigWebPro config;
	// private DataSourceManager manager;
	// private CFMLCompilerImpl compiler;

	// Scopes
	private ScopeContext scopeContext;
	private Variables variablesRoot = new VariablesImpl();// ScopeSupport(false,"variables",Scope.SCOPE_VARIABLES);
	private Variables variables = variablesRoot;// new ScopeSupport("variables",Scope.SCOPE_VARIABLES);
	private Undefined undefined;

	private URLImpl _url = new URLImpl();
	private FormImpl _form = new FormImpl();

	private URLForm urlForm = new UrlFormImpl(_form, _url);
	private URL url;
	private Form form;

	private Request request = LINKED_REQUEST ? new RequestLinked() : new RequestStandalone();
	private CGIImplReadOnly cgiR = new CGIImplReadOnly();
	private CGIImpl cgiRW = new CGIImpl();
	private Argument argument = new ArgumentImpl();
	private static LocalNotSupportedScope localUnsupportedScope = LocalNotSupportedScope.getInstance();
	private Local local = localUnsupportedScope;
	private Session session;
	private Server server;
	private Cluster cluster;
	private CookieImpl cookie = new CookieImpl();
	private Client client;
	private Application application;

	private final DebuggerImpl debugger = new DebuggerImpl();
	private volatile long requestTimeout = -1;
	private short enablecfoutputonly = 0;
	private int outputState;
	private String cfid;
	private String cftoken;

	private int id;
	private int requestId;

	private Boolean _psq;
	private Locale locale;
	private TimeZone timeZone;
	// cached preciseMath flag, valid as long as preciseMathAC is the current application context
	private ApplicationContextSupport preciseMathAC;
	private boolean preciseMath;

	// Pools
	private final ErrorPagePool errorPagePool = new ErrorPagePool();
	private TagHandlerPool tagHandlerPool;

	private Component activeComponent;
	private UDF activeUDF;
	private Collection.Key activeUDFCalledName;
	// private ComponentScope componentScope=new ComponentScope(this);

	private Credential remoteUser;

	protected final VariableUtilImpl variableUtil = new VariableUtilImpl();

	private PageException exception;
	private PageSource base;

	private ApplicationContextSupport applicationContext;
	private final ApplicationContextSupport initApplicationContext;

	private final ScopeFactory scopeFactory = new ScopeFactory();

	private Tag parentTag = null;
	private Tag currentTag = null;
	private volatile Thread thread;
	private volatile long startTime;
	private long startTimeNS;
	private long endTimeNS;

	private DatasourceManagerImpl manager;
	private CFThread threads;
	private Map<Key, Threads> allThreads;
	private boolean hasFamily = false;
	private PageContextImpl parent = null;
	private PageContextImpl root = null;

	private List<String> parentTags;
	private Set<PageContext> children = null;
	private lucee.runtime.concurrency.PageContextPool parallelPool = null;
	private List<Statement> lazyStats;
	private boolean fdEnabled;
	private ExecutionLog execLog;
	private boolean useSpecialMappings;

	private ORMSession ormSession;
	private boolean isChild;
	private boolean gatewayContext;
	private boolean listenerContext;
	private Password serverPassword;
	private LinkedList<DebuggerFrame> debuggerFrames;

	private PageException pe;
	// LDEV-3570 set when Application.cfc onError has completed without throwing, so the engine does not log the exception again
	private boolean errorHandledByListener;
	// private Throwable requestTimeoutException;

	private boolean ignoreScopes = false;

	private int appListenerType = ApplicationListener.TYPE_NONE;

	private ThreadsImpl currentThread = null;

	private StackTraceElement[] timeoutStacktrace;
	private volatile boolean interruptRaised;
	private volatile boolean stopRequested;

	private static final boolean READ_CFID_FROM_URL;
	private static final String READ_CFID_FROM_URL_LOG;
	private static final AtomicInteger _idCounter = new AtomicInteger(1);
	private long lastTimeoutNoAction;

	static {
		{
			Boolean tmp = Caster.toBoolean(SystemUtil.getSystemPropOrEnvVar("lucee.read.cfid.from.url", null), null);
			if (tmp == null) tmp = Caster.toBoolean(SystemUtil.getSystemPropOrEnvVar("lucee.cfid.url.allow", null), null);
			// LDEV-5664: CFID and CFTOKEN from the URL are not accepted unless explicitly enabled
			READ_CFID_FROM_URL = tmp == null ? false : tmp.booleanValue();
		}

		{
			String tmp = Caster.toString(SystemUtil.getSystemPropOrEnvVar("lucee.cfid.url.log", null), null);
			if (StringUtil.isEmpty(tmp, true)) tmp = null;
			else tmp = tmp.trim();
			READ_CFID_FROM_URL_LOG = tmp;
		}
	}

	/**
	 * default Constructor
	 * 
	 * @param scopeContext
	 * @param config Configuration of the CFML Container
	 * @param servlet
	 * @param jsr223
	 */
	public PageContextImpl(ScopeContext scopeContext, ConfigWebPro config, HttpServlet servlet, PageContextImpl template, boolean jsr223) {
		// must be first because is used after
		tagHandlerPool = config.getTagHandlerPool();
		this.servlet = servlet;
		this.initApplicationContext = template != null ? template.initApplicationContext : new ClassicApplicationContext(config, "", true, null);
		if (template != null) this.applicationContext = template.applicationContext;
		bodyContentStack = new BodyContentStack();
		devNull = bodyContentStack.getDevNullBodyContent();
		this.config = config;
		manager = new DatasourceManagerImpl(config);

		this.scopeContext = scopeContext;
		undefined = new UndefinedImpl(this, getScopeCascadingType());
		server = ScopeContext.getServerScope(this, jsr223);
		this.id = getIdCounter();
	}

	public boolean isInitialized() {
		return rsp != null;
	}

	/**
	 * return if the PageContext is from a stopped thread, if so it should no longer be used!
	 * 
	 * @return
	 */
	@Override
	public Throwable getRequestTimeoutException() {
		throw new RuntimeException("method no longer supported");
	}

	public StackTraceElement[] getTimeoutStackTrace() {
		return timeoutStacktrace;
	}

	/**
	 * Claims the right to raise the interrupt exception. Returns true only once per interrupt request,
	 * so the error handling following the exception is not interrupted again by the very same request.
	 */
	public boolean claimInterrupt() {
		if (interruptRaised) return false;
		interruptRaised = true;
		return true;
	}

	/** the thread running this request was asked to stop (cfthread terminate) */
	public void setStopRequested() {
		stopRequested = true;
	}

	public boolean isStopRequested() {
		return stopRequested;
	}

	/** a new interrupt was requested for this thread, the next interrupt check may raise again */
	public void rearmInterrupt() {
		interruptRaised = false;
	}

	public void setTimeoutStackTrace() {
		this.timeoutStacktrace = thread.getStackTrace();
	}

	public final boolean getExecutionLogEnabled() {
		// we use this because we do not wanna change our mind in mid request when the underlaying config
		// setting may change.
		return debuggerFrames != null;
	}

	@Override
	public void initialize(Servlet servlet, ServletRequest req, ServletResponse rsp, String errorPageURL, boolean needsSession, int bufferSize, boolean autoFlush)
			throws IOException, IllegalStateException, IllegalArgumentException {
		initialize((HttpServlet) servlet, (HttpServletRequest) req, (HttpServletResponse) rsp, errorPageURL, needsSession, bufferSize, autoFlush, false, false, null);
	}

	/**
	 * initialize an existing page context
	 * 
	 * @param servlet
	 * @param req
	 * @param rsp
	 * @param errorPageURL
	 * @param needsSession
	 * @param bufferSize
	 * @param autoFlush
	 * @param tmplPC
	 */
	public PageContextImpl initialize(HttpServlet servlet, HttpServletRequest req, HttpServletResponse rsp, String errorPageURL, boolean needsSession, int bufferSize,
			boolean autoFlush, boolean isChild, boolean ignoreScopes, PageContextImpl tmplPC) {
		applicationContext = initApplicationContext;
		parent = null;
		root = null;
		debuggerFrames = config.getExecutionLogEnabled() ? new LinkedList<DebuggerFrame>() : null;

		boolean clone = tmplPC != null;
		requestId = counter++;

		if (clone) {
			appListenerType = tmplPC.appListenerType;
			this.ignoreScopes = tmplPC.ignoreScopes;

			this.activeComponent = tmplPC.activeComponent;
			this.activeUDF = tmplPC.activeUDF;
			this.activeUDFCalledName = tmplPC.activeUDFCalledName;
		}
		else {
			appListenerType = ApplicationListener.TYPE_NONE;
			this.ignoreScopes = ignoreScopes;
		}

		ReqRspUtil.setContentType(rsp, "text/html; charset=" + config.getWebCharset().name());
		this.isChild = isChild;

		startTime = System.currentTimeMillis();
		startTimeNS = System.nanoTime();
		endTimeNS = 0;
		thread = Thread.currentThread();

		if (req instanceof HTTPServletRequestWrap) this.req = (HTTPServletRequestWrap) req;
		else this.req = new HTTPServletRequestWrap(req);
		this.remoteAddr = (CFMLFactoryImpl.THROTTLE_ENABLED && !isChild) ? req.getRemoteAddr() : null;

		this.rsp = rsp;
		this.servlet = servlet;

		// Writers
		{
			if (config.debugLogOutput()) {
				CFMLWriter w = config.getCFMLWriter(this, req, rsp);
				w.setAllowCompression(false);
				DebugCFMLWriter dcw = new DebugCFMLWriter(w);
				bodyContentStack.init(dcw);
				debugger.setOutputLog(dcw);
			}
			else {
				bodyContentStack.init(config.getCFMLWriter(this, req, rsp));
			}
		}

		writer = bodyContentStack.getWriter();
		forceWriter = writer;

		// Scopes
		server = ScopeContext.getServerScope(this, ignoreScopes);
		if (clone) {
			this.cfid = tmplPC.cfid;
			this.client = tmplPC.client;
			this.session = tmplPC.session;
			this.cgiR = tmplPC.cgiR;
			this.cgiRW = tmplPC.cgiRW;
			this.cookie = tmplPC.cookie;
			this.form = tmplPC.form;
			this.url = tmplPC.url;
			this.urlForm = tmplPC.urlForm;
			this._url = tmplPC._url;
			this._form = tmplPC._form;
			this.variables = tmplPC.variables;
			this.undefined = new UndefinedImpl(this, (short) tmplPC.undefined.getType());
			hasFamily = true;
		}
		else {
			if (hasFamily) {
				variablesRoot = new VariablesImpl();
				variables = variablesRoot;
				request = LINKED_REQUEST ? new RequestLinked() : new RequestStandalone();
				_url = new URLImpl();
				_form = new FormImpl();
				urlForm = new UrlFormImpl(_form, _url);
				undefined = new UndefinedImpl(this, getScopeCascadingType());
				hasFamily = false;
			}
			else if (variables == null) {
				variablesRoot = new VariablesImpl();
				variables = variablesRoot;
			}
		}

		if (clone) {
			this.request = tmplPC.request;
		}
		else {
			request.initialize(this);
			if (config.mergeFormAndURL()) {
				url = urlForm;
				form = urlForm;
			}
			else {
				url = _url;
				form = _form;
			}
		}

		// scopes
		if (clone) {
			this._psq = tmplPC._psq;
			this.gatewayContext = tmplPC.gatewayContext;
			this.listenerContext = tmplPC.listenerContext;
		}
		else {
			_psq = null;
		}
		fdEnabled = !config.allowRequestTimeout();
		if (debuggerFrames != null) this.execLog = config.getExecutionLogFactory().getInstance(this);
		if (debugger != null) debugger.init(config);
		if (clone) {
			((UndefinedImpl) undefined).initialize(this, tmplPC.getScopeCascadingType(), tmplPC.hasDebugOptions(ConfigPro.DEBUG_IMPLICIT_ACCESS));
		}
		else {
			undefined.initialize(this);
		}
		timeoutStacktrace = null;
		interruptRaised = false;
		stopRequested = false;

		if (clone) {
			if (needsSession) tmplPC.getCFID();
			this.cfid = tmplPC.cfid;
			this.cftoken = tmplPC.cftoken;

			this.requestTimeout = tmplPC.requestTimeout;
			this.locale = tmplPC.locale;
			this.timeZone = tmplPC.timeZone;
			this.fdEnabled = tmplPC.fdEnabled;
			this.useSpecialMappings = tmplPC.useSpecialMappings;
			this.serverPassword = tmplPC.serverPassword;

			tmplPC.hasFamily = true;

			this.parent = tmplPC;
			this.root = tmplPC.root == null ? tmplPC : tmplPC.root;
			this.tagName = tmplPC.tagName;
			this.parentTags = tmplPC.parentTags == null ? null : (List) ((ArrayList) tmplPC.parentTags).clone();

			if (tmplPC.children == null) {
				synchronized (tmplPC) {
					if (tmplPC.children == null) {
						tmplPC.children = ConcurrentHashMap.newKeySet();
					}
				}
			}
			tmplPC.children.add(this);
			this.applicationContext = tmplPC.applicationContext;

			// path
			this.base = tmplPC.base;
			java.util.Iterator<PageSource> it = tmplPC.includePathList.iterator();
			while (it.hasNext()) {
				this.includePathList.add(it.next());
			}
			it = tmplPC.pathList.iterator();
			while (it.hasNext()) {
				this.pathList.add(it.next());
			}
		}
		if (applicationContext == initApplicationContext) applicationContext = null;
		return this;
	}

	@Override
	public void release() {
		// safety net: a parallel iteration normally closes its pool itself, this releases any leftover
		// clones should the operation have been aborted before reaching its cleanup
		if (parallelPool != null) {
			parallelPool.close();
			parallelPool = null;
		}
		if (getExecutionLogEnabled()) {
			DebuggerListener listener = DebuggerRegistry.getListener();
			if (listener != null) {
				try {
					listener.onRequestEnd(this);
				}
				catch (Throwable t) {
					LogUtil.log(this, "application", "debugger", t, Log.LEVEL_WARN);
				}
			}
		}

		callStackPaths = null;

		config.releaseCacheHandlers(this);
		if (debuggerFrames != null) {
			debuggerFrames = null;
			if (execLog != null) {
				execLog.release();
				execLog = null;
			}
		}

		if (PageContextUtil.debug(this)) {
			boolean skipLogThread = isChild;
			if (skipLogThread && hasDebugOptions(ConfigPro.DEBUG_THREAD)) skipLogThread = false;
			if (!skipLogThread && !gatewayContext) config.getDebuggerPool().store(this, debugger);
			debugger.reset();
		}
		else debugger.resetTraces(); // traces can alo be used when debugging is off

		this.serverPassword = null;
		this.remoteAddr = null;

		parent = null;
		root = null;
		// ORM
		// if(ormSession!=null)releaseORM();

		// Scopes
		if (hasFamily) {
			boolean lastStanding = lastStanding();
			// Attention have to be before close
			if (client != null) {
				if (lastStanding) client.touchAfterRequest(this);
				client = null;
			}

			if (session != null) {
				if (lastStanding) session.touchAfterRequest(this);
				session = null;
			}

			if (hasFamily && !isChild) {
				req.disconnect(this);
			}
			close();
			base = null;
			if (children != null) children.clear();

			request = null;
			_url = null;
			_form = null;
			urlForm = null;
			undefined = null;
			variables = null;
			variablesRoot = null;
			// if(threads!=null && threads.size()>0) threads.clear();
			// nulled under the same lock that synchronises setAllThreadScope / read accessors so
			// a long-running daemon or orphan-VT can't race teardown.
			synchronized (this) {
				threads = null;
				allThreads = null;
			}
			currentThread = null;
			cgiR = null;
			cgiRW = null;
			if (lastStanding) cookie.release(this);
		}
		else {

			// Attention have to be before close
			if (client != null) {
				client.touchAfterRequest(this);
				client = null;
			}

			if (session != null) {
				session.touchAfterRequest(this);
				session = null;
			}

			close();
			base = null;
			if (variables.isBind()) {
				variables = null;
				variablesRoot = null;
			}
			else {
				variables = variablesRoot;
				variables.release(this);
			}
			undefined.release(this);
			parameterLimitKnown = false;
			urlForm.release(this);
			request.release(this);
			cgiR.release(this);
			cgiRW.release(this);
			cookie.release(this);
		}
		argument.release(this);
		local = localUnsupportedScope;

		application = null;// not needed at the moment -> application.releaseAfterRequest();
		applicationContext = null;// do not release may used by child threads

		// Properties
		requestTimeout = -1;
		enablecfoutputonly = 0;
		outputState = 0;
		cfid = null;
		cftoken = null;
		locale = null;
		timeZone = null;
		url = null;
		form = null;

		// Pools
		errorPagePool.clear();

		// lazy statements
		if (lazyStats != null && !lazyStats.isEmpty()) {
			java.util.Iterator<Statement> it = lazyStats.iterator();
			while (it.hasNext()) {
				DBUtil.closeEL(it.next());
			}
			lazyStats.clear();
			lazyStats = null;
		}

		pathList.clear();
		includePathList.clear();
		// Only clear UDF stack if empty - active UDFs will clean themselves up
		if (udfs.isEmpty()) udfs.clear();
		executionTime = 0;

		bodyContentStack.release();

		// activeComponent=null;
		remoteUser = null;
		exception = null;
		parentTag = null;
		currentTag = null;

		// Req/Rsp
		if (req != null) req.close();
		req = null;
		rsp = null;
		servlet = null;

		// Writer
		writer = null;
		forceWriter = null;
		appWriterType = 0;
		requestWriterType = 0;
		if (pagesUsed.size() > 0) pagesUsed.clear();
		writerPool.release();

		activeComponent = null;
		activeUDF = null;
		activeUDFCalledName = null;
		if (!activeQueries.isEmpty()) activeQueries.clear();
		if (!activeLocks.isEmpty()) activeLocks.clear();

		gatewayContext = false;
		listenerContext = false;

		try {
			manager.release();
		}
		catch (Exception e) {
			LogUtil.log(this, "datasource", PageContextImpl.class.getName(), e);
		}
		includeOnce.clear();
		pe = null;
		errorHandledByListener = false;
		this.literalTimestampWithTSOffset = false;
		thread = null;
		tagName = null;
		parentTags = null;
		_psq = null;
		dummy = false;
		listenSettings = false;
		if (lastTimeoutNoAction != 0) lastTimeoutNoAction = 0L;
		if (ormSession != null) {
			try {
				releaseORM();
			}
			catch (Exception e) {}
		}
		startTime = 0L;
	}

	private boolean lastStanding() {
		if (!hasFamily()) return true;
		// active childern?
		Set<PageContext> tmp = this.children;
		if (tmp != null) {
			for (PageContext p: tmp) {
				if (p.getStartTime() > 0) return false;
			}
		}
		// active parent?
		PageContext p = this;
		while ((p = p.getParentPageContext()) != null) {
			if (p.getStartTime() > 0) return false;
		}
		if (getParentPageContext() == null && (tmp != null && tmp.size() == 0)) return true; // TODO nested children?
		return false;
	}

	private void releaseORM() throws PageException {
		try {
			// flush orm session
			ORMEngine engine = ormSession.getEngine();
			ORMConfiguration config = engine.getConfiguration(this);
			if (config == null || (config.flushAtRequestEnd() && config.autoManageSession())) {
				ormSession.flushAll(this);
			}
		}
		finally {
			try {
				ormSession.closeAll(this);
				manager.releaseORM();
			}
			finally {
				ormSession = null;
			}
		}
	}

	@Override
	public void write(String str) throws IOException {
		writer.write(str);
	}

	@Override
	public void forceWrite(String str) throws IOException {
		forceWriter.write(str);
	}

	@Override
	public void writePSQ(Object o) throws IOException, PageException {
		// is var usage allowed?
		if ((applicationContext == null ? config.getQueryVarUsage() : getApplicationContext().getQueryVarUsage()) != ConfigPro.QUERY_VAR_USAGE_IGNORE) {
			// Warning
			if ((applicationContext == null ? config.getQueryVarUsage() : getApplicationContext().getQueryVarUsage()) == ConfigPro.QUERY_VAR_USAGE_WARN) {
				DebuggerImpl.deprecated(this, "query.variableUsage",
						"Please do not use variables within the cfquery tag, instead use the tag \"cfqueryparam\" or the attribute \"params\"");
			}
			// Error
			else if ((applicationContext == null ? config.getQueryVarUsage() : getApplicationContext().getQueryVarUsage()) == ConfigPro.QUERY_VAR_USAGE_ERROR) {
				throw new ApplicationException("Variables are not allowed within cfquery, please use the tag <cfqueryparam> or the attribute \"params\" instead.");
			}
		}

		// preserve single quote
		if (o instanceof Date || Decision.isDate(o, false)) {
			writer.write(Caster.toString(o));
		}
		else {
			writer.write(getPsq() ? Caster.toString(o) : StringUtil.replace(Caster.toString(o), "'", "''", false));
		}
	}

	@Override
	public void writeEncodeFor(String value, String encodeType) throws IOException, PageException {
		// encodeFor="none" (or empty) is no encoding, in that case the default of the application is not used
		if (ESAPIUtil.isNoEncoding(encodeType)) write(value);
		else write(ESAPIUtil.esapiEncode(this, encodeType, value));
	}

	/**
	 * writes the value encoded with the default encoding defined for the application (this.encodeFor),
	 * if there is no such default the value is written as it is. Used for the output of a cfoutput tag
	 * without encodeFor attribute.
	 */
	public void writeEncodeForDefault(String value) throws IOException, PageException {
		ApplicationContextSupport ac = applicationContext;
		if (ac == null) ac = getApplicationContext();
		String encodeForDefault = ac.getEncodeFor();
		// getEncodeFor never returns "none", this is the same as not set
		if (encodeForDefault == null) write(value);
		else write(ESAPIUtil.esapiEncode(this, encodeForDefault, value));
	}

	@Override
	public void flush() {
		try {
			getOut().flush();
		}
		catch (IOException e) {}
	}

	@Override
	public void close() {
		IOUtil.closeEL(getOut());
	}

	public PageSource getRelativePageSource(String realPath) {
		LogUtil.log(this, Log.LEVEL_INFO, PageContextImpl.class.getName(), "method getRelativePageSource is deprecated");
		if (StringUtil.startsWith(realPath, '/')) return PageSourceImpl.best(getPageSources(realPath));
		if (pathList.size() == 0) return null;
		return ((PageSourceImpl) pathList.get(pathList.size() - 1)).getRealPageSource(this, realPath);
	}

	public PageSource getRelativePageSourceExisting(String realPath) {
		if (StringUtil.startsWith(realPath, '/')) return getPageSourceExisting(realPath);
		if (pathList.size() == 0) return null;
		PageSource ps = ((PageSourceImpl) pathList.get(pathList.size() - 1)).getRealPageSource(this, realPath);
		if (PageSourceImpl.pageExist(ps)) return ps;
		return null;
	}

	/**
	 * 
	 * @param realPath
	 * @param previous relative not to the caller, relative to the callers caller
	 * @return
	 */
	public PageSource getRelativePageSourceExisting(String realPath, boolean previous) {
		if (StringUtil.startsWith(realPath, '/')) return getPageSourceExisting(realPath);
		if (pathList.size() == 0) return null;

		PageSource ps = null, tmp = null;
		if (previous) {
			boolean valid = false;
			ps = pathList.get(pathList.size() - 1);
			for (int i = pathList.size() - 2; i >= 0; i--) {
				tmp = pathList.get(i);
				if (tmp != ps) {
					ps = tmp;
					valid = true;
					break;
				}
			}
			if (!valid) return null;
		}
		else ps = pathList.get(pathList.size() - 1);

		ps = ((PageSourceImpl) ps).getRealPageSource(this, realPath);
		if (PageSourceImpl.pageExist(ps)) return ps;
		return null;
	}

	public PageSource[] getRelativePageSources(String realPath) {
		if (StringUtil.startsWith(realPath, '/')) {
			PageSource[] sources = getPageSources(realPath);
			// cfinclude of a real file that is not a virtual page. Web requests call getPageSources directly
			// and must 404 instead of executing that file from outside the webroot.
			if (!pageSourceExists(sources)) {
				PageSource direct = absoluteFilePageSource(realPath);
				if (direct != null) return new PageSource[] { direct };
			}
			return sources;
		}
		PageSource ps = pathList.isEmpty() ? null : pathList.get(pathList.size() - 1);
		if (ps == null) return null;
		return new PageSource[] { ((PageSourceImpl) ps).getRealPageSource(this, realPath) };
	}

	/**
	 * LDEV-3580: a relative include without a current template (for example code run via JSR-223 /
	 * the script engine) is resolved from the webroot, instead of failing with a NullPointerException
	 */
	private PageSource[] getIncludePageSources(String realPath) {
		PageSource[] sources = getRelativePageSources(realPath);
		if (sources == null && !StringUtil.isEmpty(realPath)) return getRelativePageSources("/" + realPath);
		return sources;
	}

	private static boolean pageSourceExists(PageSource[] sources) {
		PageSource best = PageSourceImpl.best(sources);
		return best != null && PageSourceImpl.pageExist(best);
	}

	private PageSource absoluteFilePageSource(String realPath) {
		try {
			Resource res = config.getResource(realPath);
			if (res != null && res.isAbsolute() && res.isFile()) return toPageSource(res, null);
		}
		catch (PageRuntimeException e) {
			return null;
		}
		return null;
	}

	public PageSource getPageSource(String realPath) {
		return PageSourceImpl.best(
				config.getPageSources(this, applicationContext == null ? config.getMappings() : getApplicationContext().getMappings(), realPath, false, useSpecialMappings, true));
	}

	public PageSource[] getPageSources(String realPath) { // to not change, this is used in the flex extension
		return config.getPageSources(this, applicationContext == null ? config.getMappings() : getApplicationContext().getMappings(), realPath, false, useSpecialMappings, true,
				false);
	}

	public PageSource getPageSourceExisting(String realPath) { // do not change, this method is used in flex extension
		return config.getPageSourceExisting(this, applicationContext == null ? config.getMappings() : getApplicationContext().getMappings(), realPath, false, useSpecialMappings,
				true, false);
	}

	public boolean useSpecialMappings(boolean useTagMappings) {
		boolean b = this.useSpecialMappings;
		this.useSpecialMappings = useTagMappings;
		return b;
	}

	public boolean useSpecialMappings() {
		return useSpecialMappings;
	}

	@Override
	public PageSource toPageSource(Resource res, PageSource defaultValue) {
		return config.toPageSource(applicationContext == null ? config.getMappings() : getApplicationContext().getMappings(), res, defaultValue);
	}

	@Override
	public void doInclude(String realPath) throws PageException {
		_doInclude(getIncludePageSources(realPath), false, getCachedWithin(ConfigWeb.CACHEDWITHIN_INCLUDE));
	}

	@Override
	public void doInclude(String realPath, boolean runOnce) throws PageException {
		_doInclude(getIncludePageSources(realPath), runOnce, getCachedWithin(ConfigWeb.CACHEDWITHIN_INCLUDE));
	}

	// used by the transformer
	public void doInclude(String realPath, boolean runOnce, Object cachedWithin) throws PageException {
		if (cachedWithin == null) cachedWithin = getCachedWithin(ConfigWeb.CACHEDWITHIN_INCLUDE);
		_doInclude(getIncludePageSources(realPath), runOnce, cachedWithin);
	}

	@Override
	public void doInclude(PageSource[] sources, boolean runOnce) throws PageException {
		_doInclude(sources, runOnce, getCachedWithin(ConfigWeb.CACHEDWITHIN_INCLUDE));
	}

	// IMPORTANT!!! we do not getCachedWithin in this method, because Modern|ClassicAppListener is
	// calling this method and in this case it should not be used
	public void _doInclude(PageSource[] sources, boolean runOnce, Object cachedWithin) throws PageException {
		PageContextUtil.checkRequestTimeout(this);
		if (cachedWithin == null) {
			_doInclude(sources, runOnce);
			return;
		}

		// ignore call when runonce an it is not first call
		if (runOnce) {
			Page currentPage = PageSourceImpl.loadPage(this, sources);
			if (runOnce && includeOnce.contains(currentPage.getPageSource())) return;
		}

		// get cached data
		String cacheId = CacheHandlerCollectionImpl.createId(sources);
		CacheHandler cacheHandler = config.getCacheHandlerCollection(Config.CACHE_TYPE_INCLUDE, null).getInstanceMatchingObject(cachedWithin, null);

		if (cacheHandler instanceof CacheHandlerPro) {

			CacheItem cacheItem = ((CacheHandlerPro) cacheHandler).get(this, cacheId, cachedWithin);

			if (cacheItem instanceof IncludeCacheItem) {
				try {
					write(((IncludeCacheItem) cacheItem).getOutput());
					return;
				}
				catch (IOException e) {
					throw Caster.toPageException(e);
				}
			}
		}
		else if (cacheHandler != null) {

			CacheItem cacheItem = cacheHandler.get(this, cacheId);

			if (cacheItem instanceof IncludeCacheItem) {
				try {
					write(((IncludeCacheItem) cacheItem).getOutput());
					return;
				}
				catch (IOException e) {
					throw Caster.toPageException(e);
				}
			}
		}

		// cached item not found, process and cache result if needed
		long start = System.nanoTime();
		BodyContent bc = pushBody();

		try {
			_doInclude(sources, runOnce);
			String out = bc.getString();

			if (cacheHandler != null) {
				CacheItem cacheItem = new IncludeCacheItem(out, ArrayUtil.isEmpty(sources) ? null : sources[0], System.nanoTime() - start);
				cacheHandler.set(this, cacheId, cachedWithin, cacheItem);
				return;
			}
		}
		finally {
			BodyContentUtil.flushAndPop(this, bc);
		}
	}

	private void _doInclude(PageSource[] sources, boolean runOnce) throws PageException {
		// debug
		if (hasDebugOptions(ConfigPro.DEBUG_TEMPLATE) && !gatewayContext) {
			long currTime = executionTime;
			long exeTime = 0;
			long time = System.nanoTime();

			Page currentPage = PageSourceImpl.loadPage(this, sources);
			if (runOnce && includeOnce.contains(currentPage.getPageSource())) return;
			DebugEntryTemplate debugEntry = debugger.getEntry(this, currentPage.getPageSource());
			try {
				addPageSource(currentPage.getPageSource(), true);
				if (getExecutionLogEnabled()) {
					debuggerFrames.add(new DebuggerFrame(getTopmostDebuggerFrame(), currentPage.getPageSource(), variablesScope()));
				}
				debugEntry.updateFileLoadTime((System.nanoTime() - time));
				exeTime = System.nanoTime();
				currentPage.call(this);
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
				PageException pe = Caster.toPageException(t);
				if (Abort.isAbort(pe)) {
					if (Abort.isAbort(pe, Abort.SCOPE_REQUEST)) throw pe;
				}
				else {
					if (fdEnabled) {
						FDSignal.signal(pe, false);
					}
					pe.addContext(currentPage.getPageSource(), -187, -187, null);// TODO was soll das 187
					if (getExecutionLogEnabled() && !debuggerFrames.isEmpty()) debuggerNotifyThrow(pe);

					throw pe;
				}
			}
			finally {
				includeOnce.add(currentPage.getPageSource());
				long diff = ((System.nanoTime() - exeTime) - (executionTime - currTime));
				executionTime += (System.nanoTime() - time);
				debugEntry.updateExeTime(diff);
				if (getExecutionLogEnabled() && !debuggerFrames.isEmpty()) {
					debuggerFrames.removeLast();
				}
				removeLastPageSource(true);
			}
		}
		// no debug
		else {
			Page currentPage = PageSourceImpl.loadPage(this, sources);
			if (runOnce && includeOnce.contains(currentPage.getPageSource())) return;
			try {
				addPageSource(currentPage.getPageSource(), true);
				if (getExecutionLogEnabled()) {
					debuggerFrames.add(new DebuggerFrame(getTopmostDebuggerFrame(), currentPage.getPageSource(), variablesScope()));
				}
				currentPage.call(this);
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
				PageException pe = Caster.toPageException(t);
				if (Abort.isAbort(pe)) {
					if (Abort.isAbort(pe, Abort.SCOPE_REQUEST)) throw pe;
				}
				else {
					pe.addContext(currentPage.getPageSource(), -187, -187, null);
					if (getExecutionLogEnabled() && !debuggerFrames.isEmpty()) debuggerNotifyThrow(pe);
					throw pe;
				}
			}
			finally {
				includeOnce.add(currentPage.getPageSource());
				if (getExecutionLogEnabled() && !debuggerFrames.isEmpty()) {
					debuggerFrames.removeLast();
				}
				removeLastPageSource(true);
			}
		}
	}

	public static void notSupported() throws ApplicationException {
		throw new ApplicationException("The Lucee dialect is is no longer available!");
	}

	@Override
	public Array getTemplatePath() throws PageException {
		int len = includePathList.size();
		SVArray sva = new SVArray();
		PageSource ps, bps;
		for (int i = 0; i < len; i++) {
			ps = includePathList.get(i);
			if (i == 0) {
				bps = getBasePageSource();
				if (bps != null && !ps.equals(bps)) sva.append(bps.getResourceTranslated(this).getAbsolutePath());
			}
			sva.append(ps.getResourceTranslated(this).getAbsolutePath());
		}
		return sva;
	}

	/**
	 * if index is less than 1 it start from the rights
	 */
	public PageSource getPageSource(int index) {
		if (index <= 0) index = includePathList.size() - index;
		return includePathList.get(index - 1);
	}

	@Override
	public int getCurrentLevel() {
		return includePathList.size() + 1;
	}

	@Override
	public PageSource getCurrentPageSource() {
		return pathList.isEmpty() ? null : pathList.get(pathList.size() - 1);
	}

	@Override
	public PageSource getCurrentPageSource(PageSource defaultvalue) {
		PageSource ps = pathList.isEmpty() ? null : pathList.get(pathList.size() - 1);
		return ps != null ? ps : defaultvalue;
	}

	/**
	 * @return the current template PageSource
	 */
	@Override
	public PageSource getCurrentTemplatePageSource() {
		return includePathList.isEmpty() ? null : includePathList.get(includePathList.size() - 1);
	}

	/**
	 * @return base template file
	 */
	@Override
	public PageSource getBasePageSource() {
		return base;
	}

	@Override
	public Resource getRootTemplateDirectory() {
		return config.getResource(ReqRspUtil.getRootPath(servlet.getServletContext()));
	}

	@Override
	public Scope scope(int type) throws PageException {
		switch (type) {
		case Scope.SCOPE_UNDEFINED:
			return undefinedScope();
		case Scope.SCOPE_URL:
			return urlScope();
		case Scope.SCOPE_FORM:
			return formScope();
		case Scope.SCOPE_VARIABLES:
			return variablesScope();
		case Scope.SCOPE_REQUEST:
			return requestScope();
		case Scope.SCOPE_CGI:
			return cgiScope();
		case Scope.SCOPE_APPLICATION:
			return applicationScope();
		case Scope.SCOPE_ARGUMENTS:
			return argumentsScope();
		case Scope.SCOPE_SESSION:
			return sessionScope();
		case Scope.SCOPE_SERVER:
			return serverScope();
		case Scope.SCOPE_COOKIE:
			return cookieScope();
		case Scope.SCOPE_CLIENT:
			return clientScope();
		case Scope.SCOPE_LOCAL:
		case ScopeSupport.SCOPE_VAR:
			return localScope();
		case Scope.SCOPE_CLUSTER:
			return getCurrentThreadScope();
		}
		return variables;
	}

	public Scope scope(String strScope, Scope defaultValue) throws PageException {
		if (strScope == null) return defaultValue;
		if (ignoreScopes()) {
			if ("arguments".equals(strScope)) return argumentsScope();
			if ("local".equals(strScope)) return localScope();
			if ("request".equals(strScope)) return requestScope();
			if ("variables".equals(strScope)) return variablesScope();
			if ("server".equals(strScope)) return serverScope();
			return defaultValue;
		}

		strScope = strScope.toLowerCase().trim();
		if ("variables".equals(strScope)) return variablesScope();
		if ("url".equals(strScope)) return urlScope();
		if ("form".equals(strScope)) return formScope();
		if ("request".equals(strScope)) return requestScope();
		if ("cgi".equals(strScope)) return cgiScope();
		if ("application".equals(strScope)) return applicationScope();
		if ("arguments".equals(strScope)) return argumentsScope();
		if ("session".equals(strScope)) return sessionScope();
		if ("server".equals(strScope)) return serverScope();
		if ("cookie".equals(strScope)) return cookieScope();
		if ("client".equals(strScope)) return clientScope();
		if ("local".equals(strScope)) return localScope();

		return defaultValue;
	}

	@Override
	public Undefined undefinedScope() {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return undefined;
	}

	/**
	 * @return undefined scope, undefined scope is a placeholder for the scopecascading
	 */
	@Override
	public Undefined us() {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return undefined;
	}

	public Object us(Collection.Key key) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return undefined.get(key);
	}

	public Object us(Collection.Key key1, Collection.Key key2) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return variableUtil.get(this, undefined.getCollection(key1), key2);
	}

	public Object us(Collection.Key key1, Collection.Key key2, Collection.Key key3) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return variableUtil.get(this, variableUtil.getCollection(this, undefined.getCollection(key1), key2), key3);
	}

	public Object us(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return variableUtil.get(this, variableUtil.getCollection(this, variableUtil.getCollection(this, undefined.getCollection(key1), key2), key3), key4);
	}

	public Object us(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4, Collection.Key key5) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return variableUtil.get(this,
				variableUtil.getCollection(this, variableUtil.getCollection(this, variableUtil.getCollection(this, undefined.getCollection(key1), key2), key3), key4), key5);
	}

	public Object usc(Collection.Key key1, Collection.Key key2) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return variableUtil.getCollection(this, undefined.getCollection(key1), key2);
	}

	public Object usc(Collection.Key key1, Collection.Key key2, Collection.Key key3) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return variableUtil.getCollection(this, variableUtil.getCollection(this, undefined.getCollection(key1), key2), key3);
	}

	public Object usc(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return variableUtil.getCollection(this, variableUtil.getCollection(this, variableUtil.getCollection(this, undefined.getCollection(key1), key2), key3), key4);
	}

	public Object usc(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4, Collection.Key key5) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		return variableUtil.getCollection(this,
				variableUtil.getCollection(this, variableUtil.getCollection(this, variableUtil.getCollection(this, undefined.getCollection(key1), key2), key3), key4), key5);
	}

	public Object us(Collection.Key key, Object value) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		undefined.set(key, value);
		return value;
	}

	public Object us(Collection.Key key1, Collection.Key key2, Object value) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);

		Object o = undefined.get(key1, null);
		if (o == null) {
			o = undefined.set(key1, new StructImpl());
		}
		return set(o, key2, value);
	}

	public Object us(Collection.Key key1, Collection.Key key2, Collection.Key key3, Object value) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		// key 1
		Object o = undefined.get(key1, null);
		if (o == null) {
			o = undefined.set(key1, new StructImpl());
		}
		return set(touch(o, key2), key3, value);
	}

	public Object us(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4, Object value) throws PageException {
		if (!undefined.isInitalized()) undefined.initialize(this);
		// key 1
		Object o = undefined.get(key1, null);
		if (o == null) {
			o = undefined.set(key1, new StructImpl());
		}
		return set(touch(touch(o, key2), key3), key4, value);
	}

	public Scope usl() {

		if (!undefined.isInitalized()) undefined.initialize(this);
		if (undefined.getCheckArguments()) return undefined.localScope();
		return undefined;
	}

	@Override
	public Variables variablesScope() {
		return variables;
	}

	public Object vs(Collection.Key key) throws PageException {
		return variables.get(this, key);
	}

	public Object vs(Collection.Key key1, Collection.Key key2) throws PageException {
		return variableUtil.get(this, variables.get(this, key1), key2);
	}

	public Object vs(Collection.Key key1, Collection.Key key2, Collection.Key key3) throws PageException {
		return variableUtil.get(this, variableUtil.getCollection(this, variables.get(this, key1), key2), key3);
	}

	public Object vs(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4) throws PageException {
		return variableUtil.get(this, variableUtil.getCollection(this, variableUtil.getCollection(this, variables.get(this, key1), key2), key3), key4);
	}

	public Object vsc(Collection.Key key1, Collection.Key key2) throws PageException {
		return variableUtil.getCollection(this, variables.get(this, key1), key2);
	}

	public Object vsc(Collection.Key key1, Collection.Key key2, Collection.Key key3) throws PageException {
		return variableUtil.getCollection(this, variableUtil.getCollection(this, variables.get(this, key1), key2), key3);
	}

	public Object vsc(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4) throws PageException {
		return variableUtil.getCollection(this, variableUtil.getCollection(this, variableUtil.getCollection(this, variables.get(this, key1), key2), key3), key4);
	}

	public Object vs(Collection.Key key, Object value) throws PageException {
		variables.set(this, key, value);
		return value;
	}

	public Object vs(Collection.Key key1, Collection.Key key2, Object value) throws PageException {
		Object o = variables.get(this, key1, null);
		if (o == null) {
			o = variables.set(this, key1, new StructImpl());
		}
		return set(o, key2, value);
	}

	public Object vs(Collection.Key key1, Collection.Key key2, Collection.Key key3, Object value) throws PageException {
		Object o = variables.get(this, key1, null);
		if (o == null) {
			o = variables.set(this, key1, new StructImpl());
		}
		return set(touch(o, key2), key3, value);
	}

	public Object vs(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4, Object value) throws PageException {
		Object o = variables.get(this, key1, null);
		if (o == null) {
			o = variables.set(this, key1, new StructImpl());
		}
		return set(touch(touch(o, key2), key3), key4, value);
	}

	@Override
	public URL urlScope() {
		if (!url.isInitalized()) {
			url.initialize(this);
			if (parameterLimitKnown && url instanceof ScopeSupport) ((ScopeSupport) url).checkParameterLimit(applicationContext);
		}
		return url;
	}

	@Override
	public Form formScope() {
		if (!form.isInitalized()) {
			form.initialize(this);
			if (parameterLimitKnown && form instanceof ScopeSupport) ((ScopeSupport) form).checkParameterLimit(applicationContext);
		}
		return form;
	}

	@Override
	public URLForm urlFormScope() {
		if (!urlForm.isInitalized()) {
			urlForm.initialize(this);
			if (parameterLimitKnown && form instanceof ScopeSupport) ((ScopeSupport) form).checkParameterLimit(applicationContext);
		}
		return urlForm;
	}

	@Override
	public Request requestScope() {
		return request;
	}

	@Override
	public CGI cgiScope() {
		CGI cgi = (applicationContext == null ? config.getCGIScopeReadonly() : getApplicationContext().getCGIScopeReadonly()) ? cgiR : cgiRW;
		if (!cgi.isInitalized()) cgi.initialize(this);
		return cgi;
	}

	@Override
	public Application applicationScope() throws PageException {
		if (application == null) {
			if (!getApplicationContext().hasName())
				throw new ExpressionException("there is no application context defined for this application", hintAplication("you can define an application context"));
			application = scopeContext.getApplicationScope(this, true, DUMMY_BOOL);
		}
		return application;
	}

	private String hintAplication(String prefix) {
		return prefix + " with the tag " + (lucee.runtime.config.Constants.CFML_APPLICATION_TAG_NAME) + " or with the "
				+ (lucee.runtime.config.Constants.CFML_APPLICATION_EVENT_HANDLER);

	}

	@Override
	public Argument argumentsScope() {
		return argument;
	}

	@Override
	public Argument argumentsScope(boolean bind) {
		// Argument a=argumentsScope();
		if (bind) argument.setBind(true);
		return argument;
	}

	@Override
	public Local localScope() {
		return local;
	}

	public Object ls(Collection.Key key) throws PageException {
		if (!undefined.getCheckArguments()) return us(KeyConstants._local, key);
		return local.get(key);
	}

	public Object ls(Collection.Key key1, Collection.Key key2) throws PageException {
		if (!undefined.getCheckArguments()) return us(KeyConstants._local, key1, key2);
		return variableUtil.get(this, local.get(key1), key2);
	}

	public Object ls(Collection.Key key1, Collection.Key key2, Collection.Key key3) throws PageException {
		if (!undefined.getCheckArguments()) return us(KeyConstants._local, key1, key2, key3);
		return variableUtil.get(this, variableUtil.getCollection(this, local.get(key1), key2), key3);
	}

	public Object ls(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4) throws PageException {
		if (!undefined.getCheckArguments()) return us(KeyConstants._local, key1, key2, key3, key4);
		return variableUtil.get(this, variableUtil.getCollection(this, variableUtil.getCollection(this, local.get(key1), key2), key3), key4);
	}

	public Object lsc(Collection.Key key1, Collection.Key key2) throws PageException {
		if (!undefined.getCheckArguments()) return usc(KeyConstants._local, key1, key2);
		return variableUtil.getCollection(this, local.get(key1), key2);
	}

	public Object lsc(Collection.Key key1, Collection.Key key2, Collection.Key key3) throws PageException {
		if (!undefined.getCheckArguments()) return usc(KeyConstants._local, key1, key2, key3);
		return variableUtil.getCollection(this, variableUtil.getCollection(this, local.get(key1), key2), key3);
	}

	public Object lsc(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4) throws PageException {
		if (!undefined.getCheckArguments()) return usc(KeyConstants._local, key1, key2, key3, key4);
		return variableUtil.getCollection(this, variableUtil.getCollection(this, variableUtil.getCollection(this, local.get(key1), key2), key3), key4);
	}

	public Object ls(Collection.Key key, Object value) throws PageException {
		if (!undefined.getCheckArguments()) return us(KeyConstants._local, key, value);

		local.set(key, value);
		return value;
	}

	public Object ls(Collection.Key key1, Collection.Key key2, Object value) throws PageException {
		if (!undefined.getCheckArguments()) return us(KeyConstants._local, key1, key2, value);

		Object o = local.get(key1, null);
		if (o == null) {
			o = local.set(key1, new StructImpl());
		}
		return set(o, key2, value);
	}

	public Object ls(Collection.Key key1, Collection.Key key2, Collection.Key key3, Object value) throws PageException {
		if (!undefined.getCheckArguments()) return us(KeyConstants._local, key1, key2, key3, value);

		Object o = local.get(key1, null);
		if (o == null) {
			o = local.set(key1, new StructImpl());
		}
		return set(touch(o, key2), key3, value);
	}

	public Object ls(Collection.Key key1, Collection.Key key2, Collection.Key key3, Collection.Key key4, Object value) throws PageException {
		LiteralValue.toNumber(this, 1L);

		if (!undefined.getCheckArguments()) {
			if (!undefined.isInitalized()) undefined.initialize(this);
			Object o = undefined.get(KeyConstants._local, null);
			if (o == null) {
				o = undefined.set(KeyConstants._local, new StructImpl());
			}
			return set(touch(touch(touch(o, key1), key2), key3), key4, value);
		}

		Object o = local.get(key1, null);
		if (o == null) {
			o = local.set(key1, new StructImpl());
		}
		return set(touch(touch(o, key2), key3), key4, value);
	}

	@Override
	public Local localScope(boolean bind) {
		if (bind) local.setBind(true);
		// if(local==localUnsupportedScope)
		// throw new PageRuntimeException(new ExpressionException("Unsupported Context for Local Scope"));
		return local;
	}

	@Override
	public Object localGet() throws PageException {
		return localGet(false);
	}

	public Object localGet(boolean bind, Object defaultValue) {
		if (undefined.getCheckArguments()) {
			return localScope(bind);
		}
		return undefinedScope().get(KeyConstants._local, defaultValue);
	}

	@Override
	public Object localGet(boolean bind) throws PageException {
		// inside a local supported block
		if (undefined.getCheckArguments()) {
			return localScope(bind);
		}
		return undefinedScope().get(KeyConstants._local);
	}

	@Override
	public Object localTouch() throws PageException {
		return localTouch(false);
	}

	@Override
	public Object localTouch(boolean bind) throws PageException {
		// inside a local supported block
		if (undefined.getCheckArguments()) {
			return localScope(bind);
		}
		return touch(undefinedScope(), KeyConstants._local);
		// return undefinedScope().get(LOCAL);
	}

	public Object thisGet() throws PageException {
		return thisTouch();
	}

	public Object thisTouch() throws PageException {
		// inside a component
		if (undefined.variablesScope() instanceof ComponentScope) {
			return ((ComponentScope) undefined.variablesScope()).getComponent();
		}
		return undefinedScope().get(KeyConstants._THIS);
	}

	public Object thisGet(Object defaultValue) {
		return thisTouch(defaultValue);
	}

	public Object thisTouch(Object defaultValue) {
		// inside a component
		if (undefined.variablesScope() instanceof ComponentScope) {
			return ((ComponentScope) undefined.variablesScope()).getComponent();
		}
		return undefinedScope().get(KeyConstants._THIS, defaultValue);
	}

	public Object staticGet() throws PageException {
		return staticTouch();
	}

	public Object staticTouch() throws PageException {
		// inside a component
		if (undefined.variablesScope() instanceof ComponentScope) {
			return getStatic(undefined);
		}
		return undefinedScope().get(KeyConstants._STATIC);
	}

	public Object staticGet(Object defaultValue) {
		return staticTouch(defaultValue);
	}

	public Object staticTouch(Object defaultValue) {
		// inside a component
		if (undefined.variablesScope() instanceof ComponentScope) {
			return getStatic(undefined);
		}
		return undefinedScope().get(KeyConstants._STATIC, defaultValue);
	}

	private Scope getStatic(Undefined undefined) {
		return ((ComponentScope) undefined.variablesScope()).getComponent().staticScope();
	}

	/**
	 * @param local sets the current local scope
	 * @param argument sets the current argument scope
	 */
	@Override
	public void setFunctionScopes(Local local, Argument argument) {
		this.argument = argument;
		this.local = local;
		undefined.setFunctionScopes(local, argument);
	}

	@Override
	public Session sessionScope() throws PageException {
		return sessionScope(true);
	}

	public Session sessionScope(boolean checkExpires) throws PageException {
		if (session == null) {
			checkSessionContext();
			session = scopeContext.getSessionScope(this);
		}
		return session;
	}

	public boolean hasCFSession() {
		if (session != null) return true;
		if (!getApplicationContext().hasName() || !getApplicationContext().isSetSessionManagement()) return false;
		Object tmp = scopeContext.getExistingSessionScope(this);
		if (tmp instanceof Session) {
			session = (Session) tmp;
			return true;
		}
		return false;
	}

	public void invalidateUserScopes(boolean migrateSessionData, boolean migrateClientData) throws PageException {
		checkSessionContext();
		scopeContext.invalidateUserScope(this, migrateSessionData, migrateClientData);
	}

	private void checkSessionContext() throws ExpressionException {
		if (!getApplicationContext().hasName())
			throw new ExpressionException("there is no session context defined for this application", hintAplication("you can define a session context"));
		if (!getApplicationContext().isSetSessionManagement()) throw new ExpressionException("session scope is not enabled", hintAplication("you can enable session scope"));
	}

	@Override
	public Server serverScope() {
		// if(!server.isInitalized()) server.initialize(this);
		return server;
	}

	public void reset() {
		server = ScopeContext.getServerScope(this, ignoreScopes());
	}

	public Object threadGet() throws PageException {
		if (hasFamily && currentThread != null) {
			return currentThread;
		}
		return undefinedScope().get(KeyConstants._thread);
	}

	public Object threadTouch() throws PageException {
		if (hasFamily && currentThread != null) {
			return currentThread;
		}
		Collection coll = Caster.toCollection(touch(undefinedScope(), KeyConstants._thread), null);
		if (coll == null) {
			coll = new StructImpl();
			set(undefinedScope(), KeyConstants._thread, coll);
		}
		return coll;
	}

	@Override
	public Cookie cookieScope() {
		if (!cookie.isInitalized()) cookie.initialize(this);
		return cookie;
	}

	@Override
	public Client clientScope() throws PageException {
		if (client == null) {
			if (!getApplicationContext().hasName())
				throw new ExpressionException("there is no client context defined for this application", hintAplication("you can define a client context"));
			if (!getApplicationContext().isSetClientManagement()) throw new ExpressionException("client scope is not enabled", hintAplication("you can enable client scope"));

			client = scopeContext.getClientScope(this, true);
		}
		return client;
	}

	@Override
	public Client clientScopeEL() {
		if (client == null) {
			if (!getApplicationContext().hasName()) return null;
			if (!getApplicationContext().isSetClientManagement()) return null;

			try {
				return client = scopeContext.getClientScope(this, true);
			}
			catch (PageException pe) {
				throw new PageRuntimeException(pe);
			}
		}
		return client;
	}

	public Object set(Object coll, String key, Object value) {
		throw new NoLongerSupported();
		// return variableUtil.set(this,coll,key,value);
	}

	@Override
	public Object set(Object coll, Collection.Key key, Object value) throws PageException {
		return variableUtil.set(this, coll, key, value);
	}

	public Object set(Object coll, Collection.Key key, Object value, int access, int modifier) throws PageException {
		return variableUtil.set(this, coll, key, value, access, modifier);
	}

	@Override
	public Object touch(Object coll, Collection.Key key) throws PageException {
		Object o = getCollection(coll, key, null);
		if (o != null) return o;
		return set(coll, key, new StructImpl());
	}

	/**
	 * LDEV-1329: same as touch, but if the collection is created it is an array, used for a[1] = x when a does not exist
	 */
	public Object touchArray(Object coll, Collection.Key key) throws PageException {
		Object o = getCollection(coll, key, null);
		if (o != null) return o;
		return set(coll, key, new ArrayImpl());
	}

	public Object touch(Object coll, Collection.Key key, int access, int modifier) throws PageException {
		Object o = getCollection(coll, key, null);
		if (o != null) return o;
		return set(coll, key, new StructImpl(), access, modifier);
	}

	@Override
	public Object getCollection(Object coll, String key) throws PageException {
		return variableUtil.getCollection(this, coll, key);
	}

	@Override
	public Object getCollection(Object coll, Collection.Key key) throws PageException {
		return variableUtil.getCollection(this, coll, key);
	}

	@Override
	public Object getCollection(Object coll, String key, Object defaultValue) {
		return variableUtil.getCollection(this, coll, key, defaultValue);
	}

	@Override
	public Object getCollection(Object coll, Collection.Key key, Object defaultValue) {
		return variableUtil.getCollection(this, coll, key, defaultValue);
	}

	@Override
	public Object get(Object coll, String key) throws PageException {
		return variableUtil.get(this, coll, key);
	}

	@Override
	public Object get(Object coll, Collection.Key key) throws PageException {
		return variableUtil.get(this, coll, key);
	}

	@Override
	public Reference getReference(Object coll, String key) throws PageException {
		return new VariableReference(coll, key);
	}

	@Override
	public Reference getReference(Object coll, Collection.Key key) throws PageException {
		return new VariableReference(coll, key);
	}

	@Override
	public Object get(Object coll, String key, Object defaultValue) {
		return variableUtil.get(this, coll, key, defaultValue);
	}

	@Override
	public Object get(Object coll, Collection.Key key, Object defaultValue) {
		return variableUtil.get(this, coll, key, defaultValue);
	}

	@Override
	public Object setVariable(String var, Object value) throws PageException {
		// return new CFMLExprInterpreter().interpretReference(this,new ParserString(var)).set(value);
		return VariableInterpreter.setVariable(this, var, value);
	}

	@Override
	public Object getVariable(String var) throws PageException {
		return VariableInterpreter.getVariable(this, var);
	}

	@Override
	public void param(String type, String name, Object defaultValue, String regex) throws PageException {
		_param(type, name, defaultValue, Double.NaN, Double.NaN, regex, -1);
	}

	@Override
	public void param(String type, String name, Object defaultValue, double min, double max) throws PageException {
		_param(type, name, defaultValue, min, max, null, -1);
	}

	@Override
	public void param(String type, String name, Object defaultValue, int maxLength) throws PageException {
		_param(type, name, defaultValue, Double.NaN, Double.NaN, null, maxLength);
	}

	@Override
	public void param(String type, String name, Object defaultValue) throws PageException {
		_param(type, name, defaultValue, Double.NaN, Double.NaN, null, -1);
	}

	@Override
	public void subparam(String type, String name, final Object value, double min, double max, String strPattern, int maxLength, final boolean isNew) throws PageException {
		subparam(type, name, value, min, max, strPattern, maxLength, isNew, null);
	}

	/**
	 * @param set (LDEV-2938) optional set of allowed values, a list (comma separated) or an array, null
	 *            for no check. The value is compared case sensitive, as string.
	 */
	public void subparam(String type, String name, final Object value, double min, double max, String strPattern, int maxLength, final boolean isNew, Object set)
			throws PageException {
		_subparam(type, name, value, min, max, strPattern, maxLength, isNew);
		if (set != null) checkParamSet(name, value, set);
	}

	private static void checkParamSet(String name, Object value, Object set) throws PageException {
		// the allowed values
		java.util.List<String> allowed = new java.util.ArrayList<String>();
		if (Decision.isArray(set)) {
			Object[] arr = Caster.toArray(set).toArray();
			for (Object o: arr) {
				String str = Caster.toString(o, null);
				if (str == null) throw new ExpressionException("The attribute [set] of the tag [param] must only contain simple values");
				allowed.add(str);
			}
		}
		else {
			String str = Caster.toString(set, null);
			if (str == null) throw new ExpressionException("The attribute [set] of the tag [param] must be a list or an array");
			for (String item: ListUtil.trimItems(ListUtil.listToStringArray(str, ','))) {
				if (!item.isEmpty()) allowed.add(item);
			}
		}
		if (allowed.isEmpty()) throw new ExpressionException("The attribute [set] of the tag [param] must contain at least one value");

		String str = Caster.toString(value, null);
		if (str == null) throw new ExpressionException("The parameter [" + name + "] must be a simple value, because the attribute [set] is defined");
		if (allowed.contains(str)) return;

		throw new ExpressionException("The value [" + str + "] of the parameter [" + name + "] is not one of the allowed values [" + ListUtil.listToList(allowed, ", ") + "]");
	}

	private void _subparam(String type, String name, final Object value, double min, double max, String strPattern, int maxLength, final boolean isNew) throws PageException {

		// check attributes type
		if (type == null) type = "any";
		else type = type.trim().toLowerCase();

		// cast and set value
		if (!"any".equals(type)) {
			// range
			if ("range".equals(type)) {
				boolean hasMin = Decision.isValid(min);
				boolean hasMax = Decision.isValid(max);
				double number = Caster.toDoubleValue(value);

				if (!hasMin && !hasMax) throw new ExpressionException("you need to define one of the following attributes [min,max], when type is set to [range]");

				if (hasMin && number < min)
					throw new ExpressionException("The number [" + Caster.toString(number) + "] is to small, the number must be at least [" + Caster.toString(min) + "]");

				if (hasMax && number > max)
					throw new ExpressionException("The number [" + Caster.toString(number) + "] is to big, the number cannot be bigger than [" + Caster.toString(max) + "]");

				setVariable(name, Caster.toDouble(number));
			}
			// regex
			else if ("regex".equals(type) || "regular_expression".equals(type)) {
				String str = Caster.toString(value);

				if (strPattern == null) throw new ExpressionException("Missing attribute [pattern]");

				if (!getRegex().matches(strPattern, str)) throw new ExpressionException("The value [" + str + "] doesn't match the provided pattern [" + strPattern + "]");
				setVariable(name, str);
			}
			else if (type.equals("int") || type.equals("integer")) {

				if (!Decision.isInteger(value)) throw new ExpressionException("The value [" + value + "] is not a valid integer");

				setVariable(name, value);
			}
			else {
				if (!Decision.isCastableTo(null, type, value, true, true, maxLength)) {
					if (maxLength > -1 && ("email".equalsIgnoreCase(type) || "url".equalsIgnoreCase(type) || "string".equalsIgnoreCase(type))) {
						StringBuilder msg = new StringBuilder(CasterException.createMessage(value, type));
						msg.append(" with a maximum length of " + maxLength + " characters");
						throw new CasterException(msg.toString());
					}
					throw new CasterException(value, type);
				}

				setVariable(name, value);
				// REALCAST setVariable(name,Caster.castTo(this,type,value,true));
			}
		}
		else if (isNew) setVariable(name, value);
	}

	private void _param(String type, String name, Object defaultValue, double min, double max, String strPattern, int maxLength) throws PageException {

		// check attributes name
		if (StringUtil.isEmpty(name)) throw new ExpressionException("The attribute [name] is required");

		Object value = null;
		boolean isNew = false;

		Object _null = NullSupportHelper.NULL(this);
		// get value
		value = VariableInterpreter.getVariableEL(this, name, _null);
		if (_null == value) {
			if (defaultValue == null) throw new ExpressionException("The required parameter [" + name + "] was not provided.");
			value = defaultValue;
			isNew = true;
		}

		subparam(type, name, value, min, max, strPattern, maxLength, isNew);

	}

	@Override
	public Object removeVariable(String var) throws PageException {
		return VariableInterpreter.removeVariable(this, var);
	}

	/**
	 * a variable reference, references to variable, to modifed it, with global effect.
	 * 
	 * @param var variable name to get
	 * @return return a variable reference by string syntax ("scopename.key.key" -> "url.name")
	 * @throws PageException
	 */
	public VariableReference getVariableReference(String var) throws PageException {
		return VariableInterpreter.getVariableReference(this, var);
	}

	@Override
	public Object getFunction(Object coll, String key, Object[] args) throws PageException {
		return variableUtil.callFunctionWithoutNamedValues(this, coll, key, args);
	}

	@Override
	public Object getFunction(Object coll, Key key, Object[] args) throws PageException {
		if (hasDebugOptions(ConfigPro.DEBUG_TEMPLATE) && !gatewayContext) {
			DebugEntryTemplate debugEntry = debugger.getEntry(this, getCurrentTemplatePageSource(), key.toString());
			long currTime = getExecutionTime();
			long time = System.nanoTime();
			Object result = variableUtil.callFunctionWithoutNamedValues(this, coll, key, args);
			long diff = ((System.nanoTime() - time) - (getExecutionTime() - currTime));
			setExecutionTime(getExecutionTime() + diff);
			debugEntry.updateExeTime(diff);
			return result;
		}
		return variableUtil.callFunctionWithoutNamedValues(this, coll, key, args);
	}

	@Override
	public Object getFunction(Object coll, Key key, Object[] args, Object defaultValue) {
		return variableUtil.callFunctionWithoutNamedValues(this, coll, key, args, false, defaultValue);
	}

	public Object getFunction2(Object coll, Key key, Object[] args, Object defaultValue) {
		return variableUtil.callFunctionWithoutNamedValues(this, coll, key, args, true, defaultValue);
	}

	@Override
	public Object getFunctionWithNamedValues(Object coll, String key, Object[] args) throws PageException {
		return variableUtil.callFunctionWithNamedValues(this, coll, key, args);
	}

	@Override
	public Object getFunctionWithNamedValues(Object coll, Key key, Object[] args) throws PageException {
		if (hasDebugOptions(ConfigPro.DEBUG_TEMPLATE) && !gatewayContext) {
			DebugEntryTemplate debugEntry = debugger.getEntry(this, getCurrentTemplatePageSource(), key.toString());
			long currTime = getExecutionTime();
			long time = System.nanoTime();

			Object result = variableUtil.callFunctionWithNamedValues(this, coll, key, args);

			long diff = ((System.nanoTime() - time) - (getExecutionTime() - currTime));
			setExecutionTime(getExecutionTime() + diff);
			debugEntry.updateExeTime(diff);

			return result;
		}
		return variableUtil.callFunctionWithNamedValues(this, coll, key, args);
	}

	@Override
	public Object getFunctionWithNamedValues(Object coll, Key key, Object[] args, Object defaultValue) {
		return variableUtil.callFunctionWithNamedValues(this, coll, key, args, false, defaultValue);
	}

	public Object getFunctionWithNamedValues2(Object coll, Key key, Object[] args, Object defaultValue) {
		return variableUtil.callFunctionWithNamedValues(this, coll, key, args, true, defaultValue);
	}

	@Override
	public ConfigWeb getConfig() {
		return config;
	}

	@Override
	public Iterator getIterator(String key) throws PageException {
		Object o = VariableInterpreter.getVariable(this, key);
		if (o instanceof Iterator) return (Iterator) o;
		throw new ExpressionException("[" + key + "] is not an iterator object");
	}

	@Override
	public Query getQuery(String key) throws PageException {
		Object value = VariableInterpreter.getVariable(this, key);
		if (Decision.isQuery(value)) return Caster.toQuery(value);
		throw new CasterException(value, Query.class);/// ("["+key+"] is not a query object, object is from type ");
	}

	@Override
	public Query getQuery(Object value) throws PageException {
		if (Decision.isQuery(value)) return Caster.toQuery(value);
		value = VariableInterpreter.getVariable(this, Caster.toString(value));
		if (Decision.isQuery(value)) return Caster.toQuery(value);
		throw new CasterException(value, Query.class);
	}

	@Override
	public void setAttribute(String name, Object value) {
		try {
			if (value == null) removeVariable(name);
			else setVariable(name, value);
		}
		catch (PageException e) {}
	}

	@Override
	public void setAttribute(String name, Object value, int scope) {
		switch (scope) {
		case PageContext.APPLICATION_SCOPE:
			if (value == null) getServletContext().removeAttribute(name);
			else getServletContext().setAttribute(name, value);
			break;
		case PageContext.PAGE_SCOPE:
			setAttribute(name, value);
			break;
		case PageContext.REQUEST_SCOPE:
			if (value == null) req.removeAttribute(name);
			else setAttribute(name, value);
			break;
		case PageContext.SESSION_SCOPE:
			HttpSession s = req.getSession(true);
			if (value == null) s.removeAttribute(name);
			else s.setAttribute(name, value);
			break;
		}
	}

	@Override
	public Object getAttribute(String name) {
		try {
			return getVariable(name);
		}
		catch (PageException e) {
			return null;
		}
	}

	@Override
	public Object getAttribute(String name, int scope) {
		switch (scope) {
		case PageContext.APPLICATION_SCOPE:
			return getServletContext().getAttribute(name);
		case PageContext.PAGE_SCOPE:
			return getAttribute(name);
		case PageContext.REQUEST_SCOPE:
			return req.getAttribute(name);
		case PageContext.SESSION_SCOPE:
			HttpSession s = req.getSession();
			if (s != null) return s.getAttribute(name);
			break;
		}
		return null;
	}

	@Override
	public Object findAttribute(String name) {
		// page
		Object value = getAttribute(name);
		if (value != null) return value;
		// request
		value = req.getAttribute(name);
		if (value != null) return value;
		// session
		HttpSession s = req.getSession();
		value = s != null ? s.getAttribute(name) : null;
		if (value != null) return value;
		// application
		value = getServletContext().getAttribute(name);
		if (value != null) return value;

		return null;
	}

	@Override
	public void removeAttribute(String name) {
		setAttribute(name, null);
	}

	@Override
	public void removeAttribute(String name, int scope) {
		setAttribute(name, null, scope);
	}

	@Override
	public int getAttributesScope(String name) {
		// page
		if (getAttribute(name) != null) return PageContext.PAGE_SCOPE;
		// request
		if (req.getAttribute(name) != null) return PageContext.REQUEST_SCOPE;
		// session
		HttpSession s = req.getSession();
		if (s != null && s.getAttribute(name) != null) return PageContext.SESSION_SCOPE;
		// application
		if (getServletContext().getAttribute(name) != null) return PageContext.APPLICATION_SCOPE;

		return 0;
	}

	@Override
	public Enumeration<String> getAttributeNamesInScope(int scope) {

		switch (scope) {
		case PageContext.APPLICATION_SCOPE:
			return getServletContext().getAttributeNames();
		case PageContext.PAGE_SCOPE:
			return ItAsEnum.toStringEnumeration(variablesScope().keyIterator());
		case PageContext.REQUEST_SCOPE:
			return req.getAttributeNames();
		case PageContext.SESSION_SCOPE:
			return req.getSession(true).getAttributeNames();
		}
		return null;
	}

	@Override
	public JspWriter getOut() {
		return forceWriter;
	}

	public WriterPool getWriterPool() {
		return writerPool;
	}

	public boolean isChild() {
		return isChild;
	}

	@Override
	public HttpSession getSession() {
		return getHttpServletRequest().getSession();
	}

	@Override
	public Object getPage() {
		return variablesScope();
	}

	@Override
	public ServletRequest getRequest() {
		return getHttpServletRequest();
	}

	@Override
	public HttpServletRequest getHttpServletRequest() {
		return req;
	}

	/**
	 * Returns the remote address captured at request initialization. Read by
	 * the request-throttle iteration over runningPcs in CFMLFactoryImpl, which
	 * counts same-IP concurrent requests. Stashing it on the PageContext
	 * avoids the recycled-request race when iterating from another thread
	 * (Tomcat may recycle a finished request's facade mid-iteration).
	 * <p>
	 * Only populated when the throttle is enabled (CFMLFactoryImpl.THROTTLE_ENABLED)
	 * and the PageContext is not a child. Returns null otherwise — the iteration's
	 * null-check then skips this PageContext naturally. Cleared in release() so
	 * pooled PageContexts can't leak stale addresses.
	 */
	public String getRemoteAddr() {
		return remoteAddr;
	}

	@Override
	public ServletResponse getResponse() {
		return rsp;
	}

	@Override
	public HttpServletResponse getHttpServletResponse() {
		return rsp;
	}

	@Override
	public OutputStream getResponseStream() throws IOException {
		return getRootOut().getResponseStream();
	}

	@Override
	public Exception getException() {
		// TODO impl
		return exception;
	}

	@Override
	public ServletConfig getServletConfig() {
		return config;
	}

	@Override
	public ServletContext getServletContext() {
		return servlet.getServletContext();
	}

	private static String repl(String haystack, String needle, String replacement) {
		StringBuilder regex = new StringBuilder("#[\\s]*error[\\s]*\\.[\\s]*");

		char[] carr = needle.toCharArray();
		for (int i = 0; i < carr.length; i++) {
			regex.append("[");
			regex.append(Character.toLowerCase(carr[i]));
			regex.append(Character.toUpperCase(carr[i]));
			regex.append("]");
		}

		regex.append("[\\s]*#");
		// print.o(regex);

		haystack = haystack.replaceAll(regex.toString(), replacement);
		// print.o(haystack);
		return haystack;
	}

	@Override
	public void handlePageException(PageException pe) {
		handlePageException(pe, true);
	}

	public void handlePageException(final PageException pe, boolean setHeader) {
		if (!Abort.isSilentAbort(pe)) {
			// Note: Debugger exception notification now happens in _setCatch() where frames are still intact

			// if(requestTimeoutException!=null)
			// pe=Caster.toPageException(requestTimeoutException);

			int statusCode = getStatusCode(pe);

			// prepare response
			if (rsp != null) {
				// content-type
				Charset cs = ReqRspUtil.getCharacterEncoding(this, rsp);
				if (cs == null) ReqRspUtil.setContentType(rsp, "text/html");
				else ReqRspUtil.setContentType(rsp, "text/html; charset=" + cs.name());

				// expose error message in header
				if (rsp != null && pe.getExposeMessage()) rsp.setHeader("exception-message", StringUtil.emptyIfNull(pe.getMessage()).replace('\n', ' '));

				// status code
				if (getConfig().getErrorStatusCode()) rsp.setStatus(statusCode);
			}

			ErrorPage ep = errorPagePool.getErrorPage(pe, ErrorPageImpl.TYPE_EXCEPTION);

			// ExceptionHandler.printStackTrace(this,pe);
			ExceptionHandler.log(getConfig(), pe);

			PageException errorTemplateExp = null;
			// error page exception
			if (ep != null) {
				try {
					Struct sct = pe.getErrorBlock(this, ep);
					variablesScope().setEL(KeyConstants._error, sct);
					variablesScope().setEL(KeyConstants._cferror, sct);

					doInclude(new PageSource[] { ep.getTemplate() }, false);
					return;
				}
				catch (Throwable t) {
					ExceptionUtil.rethrowIfNecessary(t);
					if (Abort.isSilentAbort(t)) return;
					errorTemplateExp = Caster.toPageException(t);
				}
			}
			// error page request
			ep = errorPagePool.getErrorPage(pe, ErrorPageImpl.TYPE_REQUEST);
			if (ep != null) {
				PageSource ps = ep.getTemplate();
				if (ps.physcalExists()) {
					Resource res = ps.getResource();
					try {
						String content = IOUtil.toString(res, getConfig().getTemplateCharset());
						Struct sct = pe.getErrorBlock(this, ep);
						java.util.Iterator<Entry<Key, Object>> it = sct.entryIterator();
						Entry<Key, Object> e;
						String v;
						while (it.hasNext()) {
							e = it.next();
							v = Caster.toString(e.getValue(), null);
							if (v != null) content = repl(content, e.getKey().getString(), v);
						}

						write(content);
						return;
					}
					catch (Throwable t) {
						ExceptionUtil.rethrowIfNecessary(t);
						if (Abort.isSilentAbort(t)) return;
						errorTemplateExp = Caster.toPageException(t);
					}
				}
				else errorTemplateExp = new ApplicationException(
						"The error page template for type request only works if the actual source file also exists. If the exception file is in an " + Constants.NAME
								+ " archive (.lar), you need to use type exception instead.");
			}

			try {

				String template = getConfig().getErrorTemplate(statusCode);
				if (!StringUtil.isEmpty(template)) {
					try {
						Struct catchBlock = pe.getCatchBlock(getConfig());
						variablesScope().setEL(KeyConstants._cfcatch, catchBlock);
						variablesScope().setEL(KeyConstants._catch, catchBlock);
						variablesScope().setEL(KeyConstants._error, pe.getErrorBlock(this, new ErrorPageImpl()));
						doIncludeErrorTemplate(template);
						return;
					}
					catch (PageException e) {
						errorTemplateExp = e;
					}
				}
				if (!Abort.isSilentAbort(pe)) {
					forceWrite(getConfig().getDefaultDumpWriter(DumpWriter.DEFAULT_RICH).toString(this, pe.toDumpData(this, 9999, DumpUtil.toDumpProperties()), true));
					if (errorTemplateExp != null) {
						LogUtil.log(Log.LEVEL_INFO, "errortemplate", "error template failed to render, original exception is exposed directly " + errorTemplateExp.getMessage());
					}
				}
			}
			catch (Exception e) {}
		}
	}

	/**
	 * include the configured error template. The template is usually a virtual path, but it can also
	 * be the absolute path to a file, in that case the virtual lookup finds nothing and we fall back to
	 * the file itself.
	 */
	private void doIncludeErrorTemplate(String template) throws PageException {
		PageSource[] sources = getRelativePageSources(template);
		PageSource best = PageSourceImpl.best(sources);
		if (best == null || !PageSourceImpl.pageExist(best)) {
			Resource res = config.getResource(template);
			if (res.isAbsolute() && res.isFile()) {
				PageSource ps = toPageSource(res, null);
				if (ps != null) sources = new PageSource[] { ps };
			}
		}
		_doInclude(sources, false, getCachedWithin(ConfigWeb.CACHEDWITHIN_INCLUDE));
	}

	private int getStatusCode(PageException pe) {
		int statusCode = 500;
		int maxDeepFor404 = 0;
		if (pe instanceof ModernAppListenerException) {
			pe = ((ModernAppListenerException) pe).getPageException();
			maxDeepFor404 = 1;
		}
		else if (pe instanceof PageExceptionBox) pe = ((PageExceptionBox) pe).getPageException();

		if (pe instanceof MissingIncludeException) {
			MissingIncludeException mie = (MissingIncludeException) pe;
			if (mie.getPageDeep() <= maxDeepFor404) statusCode = 404;
		}
		return statusCode;
	}

	@Override
	public void handlePageException(Exception e) {
		handlePageException(Caster.toPageException(e));
	}

	@Override
	public void handlePageException(Throwable t) {
		handlePageException(Caster.toPageException(t));
	}

	@Override
	public void setHeader(String name, String value) {
		rsp.setHeader(name, value);
	}

	@Override
	public BodyContent pushBody() {
		forceWriter = bodyContentStack.push();
		if (enablecfoutputonly > 0 && outputState == 0) {
			writer = devNull;
		}
		else writer = forceWriter;
		return (BodyContent) forceWriter;
	}

	@Override
	public JspWriter popBody() {
		forceWriter = bodyContentStack.pop();
		if (enablecfoutputonly > 0 && outputState == 0) {
			writer = devNull;
		}
		else writer = forceWriter;
		return forceWriter;
	}

	@Override
	public void outputStart() {
		outputState++;
		if (enablecfoutputonly > 0 && outputState == 1) writer = forceWriter;
		// if(enablecfoutputonly && outputState>0) unsetDevNull();
	}

	@Override
	public void outputEnd() {
		outputState--;
		if (enablecfoutputonly > 0 && outputState == 0) writer = devNull;
	}

	@Override
	public void setCFOutputOnly(boolean boolEnablecfoutputonly) {
		if (boolEnablecfoutputonly) this.enablecfoutputonly++;
		else if (this.enablecfoutputonly > 0) this.enablecfoutputonly--;
		setCFOutputOnly(enablecfoutputonly);
		// if(!boolEnablecfoutputonly)setCFOutputOnly(enablecfoutputonly=0);
	}

	@Override
	public void setCFOutputOnly(short enablecfoutputonly) {
		this.enablecfoutputonly = enablecfoutputonly;
		if (enablecfoutputonly > 0) {
			if (outputState == 0) writer = devNull;
		}
		else {
			writer = forceWriter;
		}
	}

	public short getCFOutputOnly() {
		return enablecfoutputonly;
	}

	@Override
	public boolean isSilent() {
		return bodyContentStack.getDevNull();
	}

	@Override
	public boolean setSilent() {
		boolean before = bodyContentStack.getDevNull();
		bodyContentStack.setDevNull(true);

		forceWriter = bodyContentStack.getWriter();
		writer = forceWriter;
		return before;
	}

	@Override
	public boolean unsetSilent() {
		boolean before = bodyContentStack.getDevNull();
		bodyContentStack.setDevNull(false);

		forceWriter = bodyContentStack.getWriter();
		if (enablecfoutputonly > 0 && outputState == 0) {
			writer = devNull;
		}
		else writer = forceWriter;
		return before;
	}

	@Override
	public Debugger getDebugger() {
		return debugger;
	}

	@Override
	public void executeRest(String realPath, boolean throwExcpetion) throws PageException {
		ApplicationListener listener = null;// config.get ApplicationListener();
		try {
			initallog();
			String pathInfo = req.getPathInfo();

			// charset
			try {
				String charset = HTTPUtil.splitMimeTypeAndCharset(req.getContentType(), new String[] { "", "" })[1];
				if (StringUtil.isEmpty(charset)) charset = getWebCharset().name();
				java.net.URL reqURL = new java.net.URL(req.getRequestURL().toString());
				String path = ReqRspUtil.decode(reqURL.getPath(), charset, true);
				String srvPath = req.getServletPath();
				if (path.startsWith(srvPath)) {
					pathInfo = path.substring(srvPath.length());
				}
			}
			catch (Exception e) {
				LogUtil.log("rest", e);
			}

			// Service mapping
			if (StringUtil.isEmpty(pathInfo) || pathInfo.equals("/")) {// ToDo
				// list available services (if enabled in admin)
				if (config.getRestList()) {
					try {
						HttpServletRequest _req = getHttpServletRequest();
						write("Available sevice mappings are:<ul>");
						lucee.runtime.rest.Mapping[] mappings = config.getRestMappings();
						lucee.runtime.rest.Mapping _mapping;
						String path;
						for (int i = 0; i < mappings.length; i++) {
							_mapping = mappings[i];
							Resource p = _mapping.getPhysical();
							path = _req.getContextPath() + ReqRspUtil.getScriptName(this, _req) + _mapping.getVirtual();
							write("<li " + (p == null || !p.isDirectory() ? " style=\"color:red\"" : "") + ">" + path + "</li>");

						}
						write("</ul>");

					}
					catch (IOException e) {
						throw Caster.toPageException(e);
					}
				}
				else RestUtil.setStatus(this, 404, null, false);
				return;
			}

			// check for matrix
			int index;
			String entry;
			Struct matrix = new StructImpl();
			while ((index = pathInfo.lastIndexOf(';')) != -1) {
				entry = pathInfo.substring(index + 1);
				pathInfo = pathInfo.substring(0, index);
				if (StringUtil.isEmpty(entry, true)) continue;

				index = entry.indexOf('=');
				if (index != -1) matrix.setEL(KeyImpl.init(entry.substring(0, index).trim()), entry.substring(index + 1).trim());
				else matrix.setEL(KeyImpl.init(entry.trim()), "");
			}

			// get accept
			List<MimeType> accept = ReqRspUtil.getAccept(this);
			MimeType contentType = ReqRspUtil.getContentType(this);

			// check for format extension
			// int format = getApplicationContext().getRestSettings().getReturnFormat();
			int format;
			boolean hasFormatExtension = false;
			if (StringUtil.endsWithIgnoreCase(pathInfo, ".json")) {
				pathInfo = pathInfo.substring(0, pathInfo.length() - 5);
				format = UDF.RETURN_FORMAT_JSON;
				accept.clear();
				accept.add(MimeType.APPLICATION_JSON);
				hasFormatExtension = true;
			}
			else if (StringUtil.endsWithIgnoreCase(pathInfo, ".wddx")) {
				pathInfo = pathInfo.substring(0, pathInfo.length() - 5);
				format = UDF.RETURN_FORMAT_WDDX;
				accept.clear();
				accept.add(MimeType.APPLICATION_WDDX);
				hasFormatExtension = true;
			}
			else if (StringUtil.endsWithIgnoreCase(pathInfo, ".cfml")) {
				pathInfo = pathInfo.substring(0, pathInfo.length() - 5);
				format = UDF.RETURN_FORMAT_SERIALIZE;
				accept.clear();
				accept.add(MimeType.APPLICATION_CFML);
				hasFormatExtension = true;
			}
			else if (StringUtil.endsWithIgnoreCase(pathInfo, ".serialize")) {
				pathInfo = pathInfo.substring(0, pathInfo.length() - 10);
				format = UDF.RETURN_FORMAT_SERIALIZE;
				accept.clear();
				accept.add(MimeType.APPLICATION_CFML);
				hasFormatExtension = true;
			}
			else if (StringUtil.endsWithIgnoreCase(pathInfo, ".xml")) {
				pathInfo = pathInfo.substring(0, pathInfo.length() - 4);
				format = UDF.RETURN_FORMAT_XML;
				accept.clear();
				accept.add(MimeType.APPLICATION_XML);
				hasFormatExtension = true;
			}
			else if (StringUtil.endsWithIgnoreCase(pathInfo, ".java")) {
				pathInfo = pathInfo.substring(0, pathInfo.length() - 5);
				format = UDF.RETURN_FORMAT_JAVA;
				accept.clear();
				accept.add(MimeType.APPLICATION_JAVA);
				hasFormatExtension = true;
			}
			else {
				format = getApplicationContext() == null ? null : getApplicationContext().getRestSettings().getReturnFormat();
				// MimeType mt=MimeType.toMimetype(format);
				// if(mt!=null)accept.add(mt);
			}

			if (accept.size() == 0) accept.add(MimeType.ALL);

			// loop all mappings
			// lucee.runtime.rest.Result result = null;//config.getRestSource(pathInfo, null);
			RestRequestListener rl = null;
			lucee.runtime.rest.Mapping[] restMappings = config.getRestMappings();
			lucee.runtime.rest.Mapping m, mapping = null, defaultMapping = null;
			// String callerPath=null;
			if (restMappings != null) {
				for (int i = 0; i < restMappings.length; i++) {
					m = restMappings[i];
					if (m.isDefault()) defaultMapping = m;
					if (pathInfo.startsWith(m.getVirtualWithSlash(), 0) && m.getPhysical() != null) {
						mapping = m;
						// result =
						// m.getResult(this,callerPath=pathInfo.substring(m.getVirtual().length()),format,matrix,null);
						rl = new RestRequestListener(m, pathInfo.substring(m.getVirtual().length()), matrix, format, hasFormatExtension, accept, contentType, null);
						break;
					}
				}
			}

			// default mapping
			if (mapping == null && defaultMapping != null && defaultMapping.getPhysical() != null) {
				mapping = defaultMapping;
				// result = mapping.getResult(this,callerPath=pathInfo,format,matrix,null);
				rl = new RestRequestListener(mapping, pathInfo, matrix, format, hasFormatExtension, accept, contentType, null);
			}

			// base = PageSourceImpl.best(config.getPageSources(this,null,realPath,true,false,true));

			if (mapping == null || mapping.getPhysical() == null) {
				RestUtil.setStatus(this, 404, "no rest service for [" + HTMLEntities.escapeHTML(pathInfo) + "] found", false);
				getLog("rest").error("REST", "no rest service for [" + pathInfo + "] found");
			}
			else {
				base = mapping.getBase(config);

				listener = ((MappingImpl) base.getMapping()).getApplicationListener();
				listener.onRequest(this, base, rl);
			}

		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			PageException pe = Caster.toPageException(t);
			if (!Abort.isSilentAbort(pe)) {
				log(true);
				if (fdEnabled) {
					FDSignal.signal(pe, false);
				}
				if (listener == null) {
					if (base == null) listener = config.getApplicationListener();
					else listener = ((MappingImpl) base.getMapping()).getApplicationListener();
				}
				listener.onError(this, pe);
			}
			else log(false);

			if (throwExcpetion) throw pe;
		}
		finally {
			if (enablecfoutputonly > 0) {
				setCFOutputOnly((short) 0);
			}
			base = null;
		}
	}

	@Override
	public final void execute(String realPath, boolean throwExcpetion, boolean onlyTopLevel) throws PageException {
		_execute(realPath, throwExcpetion, onlyTopLevel);
	}

	@Override
	public final void executeCFML(String realPath, boolean throwExcpetion, boolean onlyTopLevel) throws PageException {
		_execute(realPath, throwExcpetion, onlyTopLevel);
	}

	private final void _execute(String realPath, boolean throwExcpetion, boolean onlyTopLevel) throws PageException {
		if ((config.getScriptProtect() & ApplicationContext.SCRIPT_PROTECT_URL) > 0) {
			realPath = ScriptProtect.translate(realPath);
		}
		// we do not allow /../ within the real path
		if (realPath.indexOf("/../") != -1) {
			throw new ApplicationException("invalid path [" + realPath + "]");
		}

		// convert realpath to a PageSource
		// onlyTopLevel is true for incoming HTTP requests; /mapping-tag and /mapping-customtag
		// stay available for internal includes (onlyTopLevel false)
		if (!onlyTopLevel && realPath.startsWith("/mapping-")) {
			base = null;
			int index = realPath.indexOf('/', 9);
			if (index > -1) {
				String type = realPath.substring(9, index);
				if (type.equalsIgnoreCase("tag")) {
					base = getPageSource(new Mapping[] { config.getDefaultTagMapping(), ConfigUtil.getConfigServerImpl(config).getDefaultTagMapping() }, realPath.substring(index));
				}
				else if (type.equalsIgnoreCase("customtag")) {
					base = getPageSource(config.getCustomTagMappings(), realPath.substring(index));
				}
			}
			if (base == null) base = PageSourceImpl.best(config.getPageSources(this, null, realPath, onlyTopLevel, false, true, false));
		}
		else base = PageSourceImpl.best(config.getPageSources(this, null, realPath, onlyTopLevel, false, true, false));

		execute(base, throwExcpetion, onlyTopLevel);
	}

	private static boolean isApplicationTemplate(PageSource ps) {
		if (ps == null) return false;
		String fileName = ps.getFileName();
		if (fileName == null) return false;
		return fileName.equalsIgnoreCase(Constants.CFML_APPLICATION_EVENT_HANDLER)
				|| fileName.equalsIgnoreCase(Constants.CFML_CLASSIC_APPLICATION_EVENT_HANDLER)
				|| fileName.equalsIgnoreCase(Constants.CFML_CLASSIC_APPLICATION_END_EVENT_HANDLER);
	}

	private final void execute(PageSource ps, boolean throwExcpetion, boolean onlyTopLevel) throws PageException {
		ApplicationListener listener;
		// if a listener is called (Web.cfc/Server.cfc we don't wanna any Application.cfc to be executed)
		if (listenerContext) listener = new NoneAppListener();
		else if (gatewayContext) listener = config.getApplicationListener();
		else listener = ((MappingImpl) ps.getMapping()).getApplicationListener();

		Throwable _t = null;
		try {
			initallog();
			if (!listenerContext && !gatewayContext && isApplicationTemplate(ps)) {
				throw new MissingIncludeException(ps);
			}
			listener.onRequest(this, ps, null);
			if (ormSession != null) {
				releaseORM();
				removeLastPageSource(true);
			}
			log(false);
		}
		catch (Throwable t) {
			if (ormSession != null) {
				try {
					releaseORM();
					removeLastPageSource(true);
				}
				catch (Exception e) {}
			}
			PageException pe;
			if (ExceptionUtil.isThreadDeath(t) && getTimeoutStackTrace() != null) {
				t = pe = new RequestTimeoutException(this, (Error) t);
			}
			else pe = Caster.toPageException(t, false);
			_t = t;
			if (!Abort.isSilentAbort(pe)) {
				this.pe = pe;
				log(true);
				if (fdEnabled) {
					FDSignal.signal(pe, false);
				}
				// External debugger extension - uncaught exception.
				// Skip if no live CFML frame (top-level 404/compile error); throw-site hooks dedup the rest.
				if (getExecutionLogEnabled() && !debuggerFrames.isEmpty()) {
					DebuggerListener debugListener = DebuggerRegistry.getListener();
					debuggerNotifyException(debugListener, pe, false);
				}
				listener.onError(this, pe); // call Application.onError()
			}
			else log(false);

			if (throwExcpetion) {
				ExceptionUtil.rethrowIfNecessary(t);
				throw pe;
			}
		}
		finally {
			endTimeNS = System.nanoTime();
			if (enablecfoutputonly > 0) {
				setCFOutputOnly((short) 0);
			}
			if (!gatewayContext) {
				if (show()) {
					try {
						listener.onDebug(this);
					}
					catch (Exception e) {
						pe = Caster.toPageException(e);
						if (!Abort.isSilentAbort(pe)) listener.onError(this, pe);
						ExceptionUtil.rethrowIfNecessary(e);
					}
				}
			}
			ps = null;
			if (_t != null) ExceptionUtil.rethrowIfNecessary(_t);
		}
	}

	/**
	 * LDEV-3570: Application.cfc onError has handled the current error (completed without throwing).
	 * The exception is still handed back to the caller of execute, but must not be logged again as an error.
	 */
	public void setErrorHandledByListener(boolean errorHandledByListener) {
		this.errorHandledByListener = errorHandledByListener;
	}

	public boolean isErrorHandledByListener() {
		return errorHandledByListener;
	}

	public boolean show() {
		if (isGatewayContext()) return false;
		ApplicationContextSupport ac = applicationContext;
		if (ac == null) {
			return config.getShowDoc() || config.getShowMetric() || config.getShowTest() || (config.getShowDebug() /* && DebuggerImpl.getDebugEntry(this) != null */);
		}
		return ac.getShowDoc() || ac.getShowMetric() || ac.getShowTest() || (ac.getShowDebug() /* && DebuggerImpl.getDebugEntry(this) != null */);

	}

	public boolean showDebug() {
		if (isGatewayContext()) return false;
		return applicationContext == null ? config.getShowDebug() : getApplicationContext().getShowDebug();
	}

	public boolean showDoc() {
		if (isGatewayContext()) return false;
		return applicationContext == null ? config.getShowDoc() : getApplicationContext().getShowDoc();
	}

	public boolean showMetric() {
		if (isGatewayContext()) return false;
		return applicationContext == null ? config.getShowMetric() : getApplicationContext().getShowMetric();
	}

	public boolean showTest() {
		if (isGatewayContext()) return false;
		return applicationContext == null ? config.getShowTest() : getApplicationContext().getShowTest();
	}

	public boolean hasDebugOptions(int option) {
		return applicationContext == null ? config.hasDebugOptions(option) : getApplicationContext().hasDebugOptions(option);
	}

	public int getDebugOptions() {
		return getApplicationContext().getDebugOptions();
	}

	private void initallog() throws PageException {
		if (!isGatewayContext() && config.isMonitoringEnabled()) {
			RequestMonitor[] monitors = config.getRequestMonitors();
			if (monitors != null) for (int i = 0; i < monitors.length; i++) {
				if (monitors[i].isLogEnabled()) {
					try {
						((RequestMonitorPro) monitors[i]).init(this);
					}
					catch (Throwable e) {
						ExceptionUtil.rethrowIfNecessary(e);
						// LDEV-3792 a request monitor can abort the request from init(PageContext)
						if (Abort.isSilentAbort(e)) throw Caster.toPageException(e);
					}
				}
			}
		}
	}

	private void log(boolean error) {
		if (!isGatewayContext() && config.isMonitoringEnabled()) {
			RequestMonitor[] monitors = config.getRequestMonitors();
			if (monitors != null) for (int i = 0; i < monitors.length; i++) {
				if (monitors[i].isLogEnabled()) {
					try {
						monitors[i].log(this, error);
					}
					catch (Throwable e) {
						ExceptionUtil.rethrowIfNecessary(e);
					}
				}
			}
		}
	}

	private PageSource getPageSource(Mapping[] mappings, String realPath) {
		PageSource ps;
		// print.err(mappings.length);
		for (int i = 0; i < mappings.length; i++) {
			ps = mappings[i].getPageSource(realPath);
			// print.err(ps.getDisplayPath());
			if (ps.exists()) return ps;

		}
		return null;
	}

	@Override
	public void include(String realPath) throws PageServletException, IOException {
		HTTPUtil.include(this, realPath);
	}

	@Override
	public void forward(String realPath) throws PageServletException, IOException {
		HTTPUtil.forward(this, realPath);
	}

	@Override
	public void clear() {
		try {
			// print.o(getOut().getClass().getName());
			getOut().clear();
		}
		catch (IOException e) {}
	}

	@Override
	public long getRequestTimeout() {
		if (requestTimeout == -1) {
			return applicationContext == null ? config.getRequestTimeout().getMillis() : getApplicationContext().getRequestTimeout().getMillis();
		}
		return requestTimeout;
	}

	@Override
	public void setRequestTimeout(long requestTimeout) {
		this.requestTimeout = requestTimeout;
	}

	@Override
	public String getCFID() {
		if (cfid == null) initIdAndToken(true);
		return cfid;
	}

	/**
	 * this method returns true if the client did provide a CFID, if no it returns false
	 * 
	 * @return
	 */
	public boolean hasCFID() {
		if (cfid != null) return true;
		initIdAndToken(false);
		return cfid != null;
	}

	@Override
	public String getCFToken() {
		if (cftoken == null) initIdAndToken(true);
		return cftoken;
	}

	@Override
	public String getURLToken() {
		if (getSessionType() == Config.SESSION_TYPE_JEE) {
			HttpSession s = getSession();
			return "CFID=" + getCFID() + "&CFTOKEN=" + getCFToken() + "&jsessionid=" + (s != null ? getSession().getId() : "");
		}
		return "CFID=" + getCFID() + "&CFTOKEN=" + getCFToken();
	}

	@Override
	public String getJSessionId() {
		if (getSessionType() == Config.SESSION_TYPE_JEE) {
			return getSession().getId();
		}
		return null;
	}

	/**
	 * initialize the cfid and the cftoken
	 */
	private void initIdAndToken(boolean createIfNeeded) {
		boolean setCookie = true;
		// From URL
		Object oCfid = READ_CFID_FROM_URL ? urlScope().get(KeyConstants._cfid, null) : null;
		Object oCftoken = READ_CFID_FROM_URL ? urlScope().get(KeyConstants._cftoken, null) : null;
		// if CFID comes from URL, we only accept if already exists
		if (oCfid != null) {
			if (oCftoken == null) oCftoken = "0";
			if (CFIDUtil.isCFID(this, oCfid)) {
				// log in case CFID is used from URL
				if (READ_CFID_FROM_URL_LOG != null) {
					Struct logData = new StructImpl();
					logData.setEL(KeyConstants._message, "Lucee did detect and will use a CFID defined in the URL");
					logData.setEL(KeyConstants._url, ReqRspUtil.getRequestURL(req, true));
					logData.setEL(KeyConstants._ip, req.getRemoteAddr());

					String userAgent = req.getHeader("User-Agent");
					if (userAgent != null) {
						logData.setEL("userAgent", userAgent);
					}

					String referrer = req.getHeader("Referer");
					if (referrer != null) {
						logData.setEL("referrer", referrer);
					}

					logData.setEL(KeyConstants._stacktrace, ExceptionUtil.getStacktrace(Thread.currentThread().getStackTrace()));
					// Convert to JSON string
					String jsonMessage;
					try {
						JSONConverter json = new JSONConverter(true, StandardCharsets.UTF_8, JSONDateFormat.PATTERN_CF, true);
						jsonMessage = json.serialize(null, logData, SerializationSettings.SERIALIZE_AS_COLUMN, null);
					}
					catch (Exception e) {
						jsonMessage = logData.toString();
					}

					LogUtil.log(Log.LEVEL_INFO, READ_CFID_FROM_URL_LOG, "create-token", jsonMessage);
				}
			}
			else {
				oCfid = null;
				oCftoken = null;
			}
		}

		// Cookie
		if (oCfid == null) {
			setCookie = false;
			oCfid = cookieScope().get(KeyConstants._cfid, null);
			oCftoken = cookieScope().get(KeyConstants._cftoken, null);
		}

		// check cookie value
		if (oCfid != null) {

			if (oCftoken == null) oCftoken = "0";
			// cookie value is invalid, maybe from ACF

			if (!CFIDUtil.isCFID(this, oCfid)) {
				oCfid = null;
				oCftoken = null;
				Charset charset = getWebCharset();

				// check if we have multiple cookies with the name "cfid" and another one is valid
				jakarta.servlet.http.Cookie[] cookies = getHttpServletRequest().getCookies();/* JAVJAK */
				String name, value;
				if (cookies != null) {
					for (int i = 0; i < cookies.length; i++) {
						name = ReqRspUtil.decode(cookies[i].getName(), charset.name(), false);
						// CFID
						if ("cfid".equalsIgnoreCase(name)) {
							value = ReqRspUtil.decode(cookies[i].getValue(), charset.name(), false);
							if (CFIDUtil.isCFID(this, value)) oCfid = value;
							ReqRspUtil.removeCookie(getHttpServletResponse(), name);
						}
						// CFToken
						else if ("cftoken".equalsIgnoreCase(name)) {
							value = ReqRspUtil.decode(cookies[i].getValue(), charset.name(), false);
							if (CFIDUtil.isCFToken(this, value)) oCftoken = value;
							ReqRspUtil.removeCookie(getHttpServletResponse(), name);
						}
					}
				}

				if (oCfid != null) {
					setCookie = true;
					if (oCftoken == null) oCftoken = "0";
				}
			}
		}
		// New One
		if (oCfid == null || oCftoken == null) {
			if (createIfNeeded) {
				setCookie = true;
				cfid = CFIDUtil.createCFID(this);
				cftoken = CFIDUtil.createCFToken(this);
			}
		}
		else {
			cfid = Caster.toString(oCfid, null);
			cftoken = Caster.toString(oCftoken, "0");
		}

		if (setCookie && getApplicationContext().isSetClientCookies()) setClientCookies();
	}

	public void resetIdAndToken() {
		cfid = CFIDUtil.createCFID(this);
		cftoken = CFIDUtil.createCFToken(this);

		if (getApplicationContext().isSetClientCookies()) setClientCookies();
	}

	private void setClientCookies() {
		TimeSpan tsExpires = SessionCookieDataImpl.DEFAULT.getTimeout();
		String domain = PageContextUtil.getCookieDomain(this);
		boolean httpOnly = SessionCookieDataImpl.DEFAULT.isHttpOnly();
		boolean secure = SessionCookieDataImpl.DEFAULT.isSecure();
		short samesite = SessionCookieDataImpl.DEFAULT.getSamesite();
		String path = SessionCookieDataImpl.DEFAULT.getPath();
		boolean partitioned = SessionCookieDataImpl.DEFAULT.isPartitioned();

		ApplicationContext ac = getApplicationContext();

		if (ac instanceof ApplicationContextSupport) {
			ApplicationContextSupport acs = (ApplicationContextSupport) ac;
			SessionCookieData data = acs.getSessionCookie();
			if (data != null) {
				// expires
				TimeSpan ts = data.getTimeout();
				if (ts != null) tsExpires = ts;
				// httpOnly
				httpOnly = data.isHttpOnly();
				// secure
				secure = data.isSecure();
				// domain
				String tmp = data.getDomain();
				if (!StringUtil.isEmpty(tmp, true)) domain = tmp.trim();
				// samesite
				samesite = data.getSamesite();
				// path
				String tmp2 = data.getPath();
				if (!StringUtil.isEmpty(tmp2, true)) path = tmp2.trim();
				// partitioned
				partitioned = data.isPartitioned();
			}
		}
		int expires;
		long tmp = tsExpires.getSeconds();
		if (Integer.MAX_VALUE < tmp) expires = Integer.MAX_VALUE;
		else expires = (int) tmp;

		((CookieImpl) cookieScope()).setCookieEL(KeyConstants._cfid, cfid, expires, secure, path, domain, httpOnly, true, false, samesite, partitioned);
		((CookieImpl) cookieScope()).setCookieEL(KeyConstants._cftoken, cftoken, expires, secure, path, domain, httpOnly, true, false, samesite, partitioned);

	}

	@Override
	public int getId() {
		return id;
	}

	/**
	 * @return returns the root JSP Writer
	 * 
	 */
	public CFMLWriter getRootOut() {// used in extension PDF
		return bodyContentStack.getBase();
	}

	@Override
	public JspWriter getRootWriter() {
		return bodyContentStack.getBase();
	}

	@Override
	public void setPsq(boolean psq) {
		this._psq = psq;
	}

	@Override
	public boolean getPsq() {
		if (_psq != null) return _psq.booleanValue();
		return getApplicationContext().getQueryPSQ();
	}

	@Override
	public Locale getLocale() {
		Locale l = applicationContext == null ? null : getApplicationContext().getLocale();
		if (l != null) return l;
		if (locale != null) return locale;
		return config.getLocale();
	}

	@Override
	public void setLocale(Locale locale) {
		if (applicationContext != null) getApplicationContext().setLocale(locale);
		this.locale = locale;
		HttpServletResponse rsp = getHttpServletResponse();

		Charset charEnc = ReqRspUtil.getCharacterEncoding(this, rsp);
		rsp.setLocale(locale);
		if (charEnc.equals(StandardCharsets.UTF_8)) {
			ReqRspUtil.setContentType(rsp, "text/html; charset=UTF-8");
		}
		else if (!charEnc.equals(ReqRspUtil.getCharacterEncoding(this, rsp))) {
			ReqRspUtil.setContentType(rsp, "text/html; charset=" + charEnc);
		}
	}

	@Override
	public void setLocale(String strLocale) throws ExpressionException {
		setLocale(Caster.toLocale(strLocale));
	}

	@Override
	public void setErrorPage(ErrorPage ep) {
		errorPagePool.setErrorPage(ep);
	}

	// called by generated bytecode
	public Tag use(String tagClassName, String fullname, int attrType) throws PageException {
		return use(tagClassName, null, null, fullname, attrType, null);
	}

	// called by generated bytecode
	public Tag use(String tagClassName, String fullname, int attrType, String template) throws PageException {
		return use(tagClassName, null, null, fullname, attrType, template);
	}

	// called by generated bytecode
	public Tag use(String tagClassName, String maven, String fullname, int attrType) throws PageException {
		return use(tagClassName, maven, fullname, attrType, null);
	}

	// called by generated bytecode
	public Tag use(String tagClassName, String tagBundleName, String tagBundleVersion, String fullname, int attrType) throws PageException {
		return use(tagClassName, tagBundleName, tagBundleVersion, fullname, attrType, null);
	}

	public Tag use(String tagClassName, String maven, String fullname, int attrType, String template) throws PageException {
		parentTag = currentTag;
		currentTag = tagHandlerPool.use(tagClassName, maven);
		return setup(currentTag, tagClassName, fullname, attrType, template);
	}

	public Tag use(String tagClassName, String tagBundleName, String tagBundleVersion, String fullname, int attrType, String template) throws PageException {
		parentTag = currentTag;
		currentTag = tagHandlerPool.use(tagClassName, tagBundleName, tagBundleVersion, getConfig().getIdentification());
		return setup(currentTag, tagClassName, fullname, attrType, template);
	}

	private Tag setup(Tag currentTag, String tagClassName, String fullname, int attrType, String template) throws PageException {
		if (currentTag == parentTag) throw new ApplicationException("");
		currentTag.setPageContext(this);
		currentTag.setParent(parentTag);
		if (currentTag instanceof TagImpl) ((TagImpl) currentTag).setSourceTemplate(template);

		if (attrType >= 0 && fullname != null) {
			Map<Collection.Key, Object> attrs = getApplicationContext().getTagAttributeDefaultValues(this, fullname);
			if (attrs != null) {
				TagUtil.setAttributes(this, currentTag, attrs, attrType);
			}
		}
		return currentTag;
	}

	public Object useJavaFunction(Page page, String className) throws ClassException, ClassNotFoundException, IOException {
		JF jf = (JF) ClassUtil.loadInstance(page.getPageSource().getMapping().getPhysicalClass(className));
		jf.setPageSource(page.getPageSource());
		return jf;
	}

	public void reuse(Tag tag) {
		currentTag = tag.getParent();
		tagHandlerPool.reuse(tag);
	}

	public void reuse(Tag tag, String maven) {
		currentTag = tag.getParent();
		tagHandlerPool.reuse(tag, maven);
	}

	public void reuse(Tag tag, String tagBundleName, String tagBundleVersion) {
		currentTag = tag.getParent();
		tagHandlerPool.reuse(tag, tagBundleName, tagBundleVersion);
	}

	@Override
	public void initBody(BodyTag bodyTag, int state) throws PageException {
		if (state != Tag.EVAL_BODY_INCLUDE) {
			bodyTag.setBodyContent(pushBody());
			try {
				bodyTag.doInitBody();
			}
			catch (Exception e) {
				throw Caster.toPageException(e);
			}
		}
	}

	@Override
	public void releaseBody(BodyTag bodyTag, int state) {
		if (bodyTag instanceof TryCatchFinally) {
			((TryCatchFinally) bodyTag).doFinally();
		}
		if (state != Tag.EVAL_BODY_INCLUDE) popBody();
	}

	@Override
	public void setVariablesScope(Variables variables) {
		this.variables = variables;
		undefinedScope().setVariableScope(variables);

		// we have a while here for closures in closures
		while (variables instanceof ClosureScope) {
			variables = ((ClosureScope) variables).getVariables();
		}

		if (variables instanceof StaticScope) {
			activeComponent = ((StaticScope) variables).getComponent();
		}
		else if (variables instanceof ComponentScope) {
			activeComponent = ((ComponentScope) variables).getComponent();
		}
		else {
			activeComponent = null;
		}
	}

	@Override
	public Component getActiveComponent() {
		return activeComponent;
	}

	@Override
	public Credential getRemoteUser() throws PageException {
		if (remoteUser == null) {
			Key name = KeyImpl.init(Login.getApplicationName(getApplicationContext()));
			Resource roles = config.getConfigDir().getRealResource("roles");

			if (getApplicationContext().getLoginStorage() == Scope.SCOPE_SESSION) {
				if (hasCFSession()) {
					Object auth = sessionScope().get(name, null);
					if (auth != null) {
						remoteUser = CredentialImpl.decode(auth, roles, true);
					}
				}
			}
			else if (getApplicationContext().getLoginStorage() == Scope.SCOPE_COOKIE) {
				throw new ApplicationException("invalid loginStorage definition, cookie no longer supported");
			}
		}
		return remoteUser;
	}

	@Override
	public void clearRemoteUser() {
		if (remoteUser != null) remoteUser = null;
		String name = Login.getApplicationName(getApplicationContext());

		cookieScope().removeEL(KeyImpl.init(name));
		try {
			sessionScope().removeEL(KeyImpl.init(name));
		}
		catch (PageException e) {}

	}

	@Override
	public void setRemoteUser(Credential remoteUser) {
		this.remoteUser = remoteUser;
	}

	@Override
	public VariableUtil getVariableUtil() {
		return variableUtil;
	}

	@Override
	public void throwCatch() throws PageException {
		if (exception != null) throw exception;
		throw new ApplicationException("invalid context for tag/script expression rethow");
	}

	@Override
	public PageException setCatch(Throwable t) {
		PageException pe = t == null ? null : Caster.toPageException(t);
		_setCatch(pe, null, false, true, false);
		return pe;
	}

	@Override
	public void setCatch(PageException pe) {
		_setCatch(pe, null, false, true, false);
	}

	@Override
	public void setCatch(PageException pe, boolean caught, boolean store) {
		_setCatch(pe, null, caught, store, true);
	}

	public void setCatch(PageException pe, String name, boolean caught, boolean store) {
		_setCatch(pe, name, caught, store, true);
	}

	public void _setCatch(PageException pe, String name, boolean caught, boolean store, boolean signal) {
		if (signal && pe != null) {
			// FusionDebug support
			if (fdEnabled) {
				FDSignal.signal(pe, caught);
			}
			// External debugger extension - frames are still intact at this point
			if (debuggerFrames != null) {
				DebuggerListener listener = DebuggerRegistry.getListener();
				debuggerNotifyException(listener, pe, caught);
			}
		}
		// boolean outer = exception != null && exception == pe;
		exception = pe;
		if (store) {
			Undefined u = undefinedScope();
			if (pe == null) {
				(u.getCheckArguments() ? u.localScope() : u).removeEL(KeyConstants._cfcatch);
				if (name != null && !StringUtil.isEmpty(name, true)) removeCatchVariable(u, name.trim());
			}
			else {
				(u.getCheckArguments() ? u.localScope() : u).setEL(KeyConstants._cfcatch, pe.getCatchBlock(config));
				if (name != null && !StringUtil.isEmpty(name, true)) setCatchVariable(u, name.trim(), pe.getCatchBlock(config));
				if (hasDebugOptions(ConfigPro.DEBUG_EXCEPTION) && !gatewayContext) {
					/*
					 * print.e("-----------------------"); print.e("msg:" + pe.getMessage()); print.e("caught:" +
					 * caught); print.e("store:" + store); print.e("signal:" + signal); print.e("outer:" + outer);
					 */
					debugger.addException(config, exception);
				}
			}
		}
	}

	/**
	 * the name of a catch block can be a plain name, which is stored in the (local) scope, or a scoped
	 * variable name like "variables.err" or "local.err" (LDEV-2659)
	 */
	private void setCatchVariable(Undefined u, String name, Object value) {
		if (name.indexOf('.') == -1 && name.indexOf('[') == -1) {
			(u.getCheckArguments() ? u.localScope() : u).setEL(KeyImpl.init(name), value);
			return;
		}
		try {
			VariableInterpreter.setVariable(this, name, value);
		}
		catch (PageException pe) {
			throw new PageRuntimeException(pe);
		}
	}

	private void removeCatchVariable(Undefined u, String name) {
		if (name.indexOf('.') == -1 && name.indexOf('[') == -1) {
			(u.getCheckArguments() ? u.localScope() : u).removeEL(KeyImpl.init(name));
			return;
		}
		try {
			VariableInterpreter.removeVariable(this, name);
		}
		catch (PageException pe) {
			throw new PageRuntimeException(pe);
		}
	}

	/**
	 * @return return current catch
	 */
	@Override
	public PageException getCatch() {
		return exception;
	}

	@Override
	public void clearCatch() {
		exception = null;

		Undefined u = undefinedScope();
		(u.getCheckArguments() ? u.localScope() : u).removeEL(KeyConstants._cfcatch);
	}

	@Override
	public void addPageSource(PageSource ps, boolean alsoInclude) {
		pathList.add(ps);
		if (alsoInclude) includePathList.add(ps);
	}

	public void addPageSource(PageSource ps, PageSource psInc) {
		pathList.add(ps);
		if (psInc != null) includePathList.add(psInc);
	}

	@Override
	public void removeLastPageSource(boolean alsoInclude) {
		if (!pathList.isEmpty()) pathList.remove(pathList.size() - 1);
		if (alsoInclude && !includePathList.isEmpty()) includePathList.remove(includePathList.size() - 1);
	}

	/**
	 * cache used by CallStackGet to remember the resolved template paths for the duration of the
	 * request, see LDEV-3697
	 */
	public Map<String, String> getCallStackPaths() {
		if (callStackPaths == null) callStackPaths = new HashMap<String, String>();
		return callStackPaths;
	}

	public UDF[] getUDFs() {
		return udfs.toArray(new UDF[0]);
	}

	public void addUDF(UDF udf) {
		udfs.add(udf);
	}

	public void removeUDF() {
		if (!udfs.isEmpty()) udfs.remove(udfs.size() - 1);
	}

	// ==================== Debugger Stack Frame Support ====================

	/**
	 * Represents a captured CFML stack frame for external debugger inspection. Stores references to
	 * scopes at the time of function entry so debuggers can inspect variables in any frame, not just
	 * the current one.
	 */
	public static final class DebuggerFrame {
		public enum Kind {
			UDF, INCLUDE
		}

		public final Kind kind;
		public final Local local;
		public final Argument arguments;
		public final Variables variables;
		public final PageSource pageSource;
		public final String functionName;
		private volatile int line;

		DebuggerFrame(Local local, Argument arguments, Variables variables, PageSource pageSource, String functionName) {
			this.kind = Kind.UDF;
			this.local = local;
			this.arguments = arguments;
			this.variables = variables;
			this.pageSource = pageSource;
			this.functionName = functionName;
			this.line = 0;
		}

		DebuggerFrame(DebuggerFrame enclosing, PageSource pageSource, Variables currentVariables) {
			this.kind = Kind.INCLUDE;
			this.local = enclosing != null ? enclosing.local : null;
			this.arguments = enclosing != null ? enclosing.arguments : null;
			// not inherited: cfmodule/customtag swaps in a fresh variables scope
			this.variables = currentVariables;
			this.pageSource = pageSource;
			this.functionName = null;
			this.line = 0;
		}

		public Kind getKind() {
			return kind;
		}

		public int getLine() {
			return line;
		}

		public void setLine(int line) {
			this.line = line;
		}

		public String getFile() {
			return pageSource != null ? pageSource.getDisplayPath() : null;
		}

	}

	/**
	 * Push a new debugger frame onto the stack. Called on UDF entry when DEBUGGER is enabled.
	 */
	public void pushDebuggerFrame(Local local, Argument arguments, Variables variables, PageSource pageSource, String functionName, int startLine) {
		if (debuggerFrames != null) {
			debuggerFrames.add(new DebuggerFrame(local, arguments, variables, pageSource, functionName));

			// Notify debugger listener of function entry (for function breakpoints)
			DebuggerListener listener = DebuggerRegistry.getListener();
			if (listener != null && listener.isClientConnected()) {
				String file = pageSource != null ? pageSource.getDisplayPath() : null;
				String componentName = (variables instanceof ComponentScope) ? ((ComponentScope) variables).getComponent().getName() : null;
				if (listener.onFunctionEntry(this, functionName, componentName, file, startLine)) {
					debuggerSuspend(file, startLine, "function breakpoint: " + functionName);
				}
			}
		}
	}

	/**
	 * Pop the topmost debugger frame. Called on UDF exit when DEBUGGER is enabled.
	 */
	public void popDebuggerFrame() {
		if (debuggerFrames != null && !debuggerFrames.isEmpty()) {
			debuggerFrames.removeLast();
		}
	}

	/**
	 * Get all debugger frames for the current call stack. Returns null if debugger is not enabled.
	 * Called via reflection by the debugger extension.
	 */
	public DebuggerFrame[] getDebuggerFrames() {
		if (debuggerFrames == null) return null;
		return debuggerFrames.toArray(new DebuggerFrame[0]);
	}

	/**
	 * Get the topmost debugger frame, or null if none.
	 */
	public DebuggerFrame getTopmostDebuggerFrame() {
		if (debuggerFrames == null || debuggerFrames.isEmpty()) return null;
		return debuggerFrames.getLast();
	}

	/**
	 * Notify the debugger listener of an exception and suspend if requested.
	 */
	private void debuggerNotifyException(DebuggerListener listener, PageException pe, boolean caught) {
		// LDEV-6282: skip uncaught path if throw-site already notified; caught path always fires.
		if (!caught && pe instanceof PageExceptionImpl && !((PageExceptionImpl) pe).markDebuggerNotified()) return;
		if (listener == null || !listener.isClientConnected() || !listener.onException(this, pe, caught)) return;
		String file = null;
		int line = 0;
		if (pe instanceof PageExceptionImpl) {
			PageExceptionImpl pei = (PageExceptionImpl) pe;
			file = pei.getFile(getConfig());
			try {
				String lineStr = pei.getLine(getConfig());
				if (lineStr != null && !lineStr.isEmpty()) {
					line = Integer.parseInt(lineStr);
				}
			}
			catch (NumberFormatException ignored) {}
		}
		String label = caught ? "Caught exception: " : "Uncaught exception: ";
		debuggerSuspend(file, line, label + pe.getClass().getSimpleName());
	}

	// LDEV-6282: notify at throw site while frames are still live; marker dedups later notify paths.
	public void debuggerNotifyThrow(PageException pe) {
		if (!getExecutionLogEnabled()) return;
		DebuggerListener listener = DebuggerRegistry.getListener();
		if (listener == null || !listener.isClientConnected()) return;
		if (pe instanceof PageExceptionImpl && !((PageExceptionImpl) pe).markDebuggerNotified()) return;
		if (!listener.onException(this, pe, false)) return;
		String file = null;
		int line = 0;
		if (pe instanceof PageExceptionImpl) {
			PageExceptionImpl pei = (PageExceptionImpl) pe;
			file = pei.getFile(getConfig());
			try {
				String lineStr = pei.getLine(getConfig());
				if (lineStr != null && !lineStr.isEmpty()) {
					line = Integer.parseInt(lineStr);
				}
			}
			catch (NumberFormatException ignored) {}
		}
		debuggerSuspend(file, line, "Uncaught exception: " + pe.getClass().getSimpleName());
	}

	// Debugger suspension support
	private volatile boolean debuggerSuspended = false;
	private volatile String debuggerSuspendLabel = null;
	private final Object debuggerSuspendLock = new Object();
	private long debuggerSuspendStartNano = 0;
	private long debuggerTotalSuspendedNanos = 0;

	/**
	 * Suspend execution for debugger. Call from breakpoint() BIF or when hitting a breakpoint. Thread
	 * will wait until debuggerResume() is called.
	 * 
	 * @param label Optional label to identify the breakpoint in debugger UI
	 */
	public void debuggerSuspend(String label) {
		if (debuggerFrames == null) return;

		// Get current file/line for listener callback
		DebuggerFrame frame = getTopmostDebuggerFrame();
		String file = null;
		int line = 0;
		if (frame != null) {
			file = frame.getFile();
			line = frame.getLine();
		}
		else {
			// Top-level code (outside functions) - try ExecutionLog's thread-local first
			file = DebuggerExecutionLog.getCurrentFile();
			line = DebuggerExecutionLog.getCurrentLine();

			// Fall back to page source for file if thread-local not set
			if (file == null) {
				PageSource ps = getCurrentPageSource(null);
				if (ps != null) {
					Resource res = ps.getPhyscalFile();
					if (res != null) {
						file = res.getAbsolutePath();
					}
				}
			}
		}

		debuggerSuspendImpl(file, line, label);
	}

	/**
	 * Suspend execution for debugger with explicit file and line. Used by DebuggerExecutionLog which
	 * already knows the current location.
	 * 
	 * @param file Source file path
	 * @param line Line number
	 * @param label Optional label to identify the breakpoint in debugger UI
	 */
	public void debuggerSuspend(String file, int line, String label) {
		if (debuggerFrames == null) return;
		debuggerSuspendImpl(file, line, label);
	}

	private void debuggerSuspendImpl(String file, int line, String label) {
		debuggerSuspendLabel = label;
		debuggerSuspended = true;
		debuggerSuspendStartNano = System.nanoTime();

		// Notify listener before blocking
		DebuggerListener listener = DebuggerRegistry.getListener();
		if (listener != null) {
			listener.onSuspend(this, file, line, label);
		}

		synchronized (debuggerSuspendLock) {
			while (debuggerSuspended) {
				try {
					debuggerSuspendLock.wait(5000);
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					LogUtil.log(this, "application", "debugger", e, Log.LEVEL_WARN);
					break;
				}
				// Auto-resume if debugger disconnected while suspended
				if (debuggerSuspended && !DebuggerRegistry.isClientConnected()) {
					LogUtil.log(Log.LEVEL_WARN, "application", "Debugger disconnected while thread suspended - auto-resuming");
					debuggerSuspended = false;
				}
			}
		}
		debuggerTotalSuspendedNanos += System.nanoTime() - debuggerSuspendStartNano;
		debuggerSuspendLabel = null;

		// Notify listener after resuming
		if (listener != null) {
			listener.onResume(this);
		}
	}

	/**
	 * Resume execution after debugger suspension. Called via reflection by the debugger extension.
	 */
	public void debuggerResume() {
		debuggerSuspended = false;
		synchronized (debuggerSuspendLock) {
			debuggerSuspendLock.notify();
		}
	}

	/**
	 * Check if this PageContext is currently suspended. Available for debugger extensions via
	 * reflection.
	 */
	public boolean isDebuggerSuspended() {
		return debuggerSuspended;
	}

	/**
	 * Get the label of the current suspension point, or null. Available for debugger extensions via
	 * reflection.
	 */
	public String getDebuggerSuspendLabel() {
		return debuggerSuspendLabel;
	}

	/**
	 * Get total time spent suspended in milliseconds, including current suspend if active. Used for
	 * adjusting request timeout calculations.
	 */
	public long getDebuggerTotalSuspendedMillis() {
		long total = debuggerTotalSuspendedNanos;
		// If currently suspended, add the time since suspend started
		if (debuggerSuspended && debuggerSuspendStartNano > 0) {
			total += System.nanoTime() - debuggerSuspendStartNano;
		}
		return total / 1_000_000; // Convert nanos to millis
	}

	// ==================== End Debugger Stack Frame Support ====================

	/*
	 * *
	 * 
	 * @return Returns the manager. / public DataSourceManager getManager() { return manager; }
	 */

	@Override
	public ApplicationContextSupport getApplicationContext() {
		if (applicationContext == null) {
			synchronized (scopeFactory) {
				if (applicationContext == null) {
					applicationContext = new ClassicApplicationContext(config, "", true, null);
				}
			}
		}
		return applicationContext;
	}

	/**
	 * Returns the preciseMath setting of the current application context. The value is cached on the
	 * PageContext and refreshed whenever the application context instance changes or
	 * {@link #resetPreciseMath()} is called.
	 */
	public boolean getPreciseMath() {
		ApplicationContextSupport ac = applicationContext;
		if (ac == null) ac = getApplicationContext();
		if (ac != preciseMathAC) {
			preciseMath = ac.getPreciseMath();
			preciseMathAC = ac;
		}
		return preciseMath;
	}

	/**
	 * invalidates the cached preciseMath flag, call this when the preciseMath setting of the current
	 * application context (or the server default) changed
	 */
	public void resetPreciseMath() {
		preciseMathAC = null;
	}

	public ApplicationContextSupport getApplicationContext(boolean createIfNecessary) {
		if (createIfNecessary && applicationContext == null) {
			synchronized (scopeFactory) {
				if (applicationContext == null) {
					applicationContext = new ClassicApplicationContext(config, "", true, null);
				}
			}
		}
		return applicationContext;
	}

	/**
	 * the whitespace management that is effective for this request: the one set for the request
	 * (cfsetting), the one of the application (Application.cfc) or the one of the configuration, in
	 * that order.
	 * 
	 * @return one of ConfigPro.CFML_WRITER_*
	 */
	public int getCFMLWriterType() {
		if (requestWriterType > 0) return requestWriterType;
		if (appWriterType > 0) return appWriterType;
		return config.getCFMLWriterType();
	}

	/**
	 * set the whitespace management for the current request (cfsetting), this overrides the setting of
	 * the application and the configuration. Output written before that call is not changed.
	 * 
	 * @param writerType one of ConfigPro.CFML_WRITER_*
	 * @throws IOException
	 */
	public void setRequestWriterType(int writerType) throws IOException {
		requestWriterType = writerType;
		applyWriterType();
	}

	private static int writerTypeOf(CFMLWriter w) {
		if (w instanceof CFMLWriterWS) return ConfigPro.CFML_WRITER_WS;
		if (w instanceof CFMLWriterWSPref) return ConfigPro.CFML_WRITER_WS_PREF;
		if (w instanceof CFMLWriterWSLight) return ConfigPro.CFML_WRITER_WS_LIGHT;
		return ConfigPro.CFML_WRITER_REGULAR;
	}

	/**
	 * make sure the root writer is of the type that is effective for this request, if not the root
	 * writer gets replaced by one of the effective type, taking over what was written so far.
	 */
	private void applyWriterType() {
		CFMLWriter base = bodyContentStack.getBase();
		// not a plain writer (for example when debug output logging is enabled), nothing to replace
		if (!(base instanceof CFMLWriterImpl)) return;
		int type = getCFMLWriterType();
		if (writerTypeOf(base) == type) return;
		try {
			CFMLWriterImpl nw = (CFMLWriterImpl) config.getCFMLWriter(this, req, rsp, type);
			nw.adoptState((CFMLWriterImpl) base);
			bodyContentStack.replaceBase(nw);
			if (writer == base) writer = nw;
			if (forceWriter == base) forceWriter = nw;
		}
		catch (IOException e) {
			throw new PageRuntimeException(Caster.toPageException(e));
		}
	}

	@Override
	public void setApplicationContext(ApplicationContext ac) {

		session = null;
		application = null;
		client = null;
		preciseMathAC = null;

		if (ac != null) this.applicationContext = (ApplicationContextSupport) ac;
		else return;

		// whitespace management of the application
		appWriterType = applicationContext.getWhitespaceManagement();
		applyWriterType();

		int scriptProtect = applicationContext.getScriptProtect();

		// ScriptProtecting
		if (config.mergeFormAndURL()) {
			form.setScriptProtecting(applicationContext,
					(scriptProtect & ApplicationContext.SCRIPT_PROTECT_FORM) > 0 || (scriptProtect & ApplicationContext.SCRIPT_PROTECT_URL) > 0);
		}
		else {
			form.setScriptProtecting(applicationContext, (scriptProtect & ApplicationContext.SCRIPT_PROTECT_FORM) > 0);
			url.setScriptProtecting(applicationContext, (scriptProtect & ApplicationContext.SCRIPT_PROTECT_URL) > 0);
		}
		cookie.setScriptProtecting(applicationContext, (scriptProtect & ApplicationContext.SCRIPT_PROTECT_COOKIE) > 0);
		// CGI
		cgiR.setScriptProtecting(applicationContext, (scriptProtect & ApplicationContext.SCRIPT_PROTECT_CGI) > 0);
		cgiRW.setScriptProtecting(applicationContext, (scriptProtect & ApplicationContext.SCRIPT_PROTECT_CGI) > 0);
		undefined.reinitialize(this);

		checkParameterLimit();
	}

	private boolean parameterLimitKnown;

	/**
	 * Enforce the form/URL parameter limit of the current application context. The form and URL scope are
	 * filled before Application.cfc is applied (and without throwing), so this is called as soon as the
	 * application context is known: when it is set, or when the request has no Application.cfc. Scopes
	 * initialized after that are checked right after their fill.
	 */
	public void checkParameterLimit() {
		parameterLimitKnown = true;
		ApplicationContext ac = getApplicationContext();
		if (form instanceof ScopeSupport) ((ScopeSupport) form).checkParameterLimit(ac);
		if (url instanceof ScopeSupport) ((ScopeSupport) url).checkParameterLimit(ac);
	}

	/**
	 * @return return value of method "onApplicationStart" or true
	 * @throws PageException
	 */
	public boolean initApplicationContext(ApplicationListener listener) throws PageException {
		boolean initSession = false;
		// AppListenerSupport listener = (AppListenerSupport) config.get ApplicationListener();
		KeyLock<String> lock = config.getContextLock();
		String name = StringUtil.emptyIfNull(getApplicationContext().getName());

		// Application
		application = scopeContext.getApplicationScope(this, false, null);// this is needed that the
		// application scope is initilized
		if (application == null || !application.isInitalized()) {
			// because we had no lock so far, it could be that we more than one thread here at the same time
			Lock nameLock = lock.lock(name, getRequestTimeout());
			try {
				RefBoolean isNew = new RefBooleanImpl(false);
				application = scopeContext.getApplicationScope(this, true, isNew);
				// now within the lock, we get the application
				// LDEV-3883: the scope can already exist without being started, when something (for example an ORM
				// event handler pseudo constructor during ORM init) accessed the application scope before this gate.
				// nameLock is null for a nested call from the thread already running onApplicationStart (e.g. an
				// internalRequest inside onApplicationStart), that one must not start the application again
				if (isNew.toBooleanValue() || (nameLock != null && !application.isInitalized())) {

					try {
						if (!listener.onApplicationStart(this, application)) {
							scopeContext.removeApplicationScope(this);
							return false;
						}
					}
					catch (PageException pe) {
						scopeContext.removeApplicationScope(this);
						throw pe;
					}
					finally {
						if (application != null) application.initialize(this);
					}
				}
			}
			finally {
				// print.o("inner-unlock:"+token);
				lock.unlock(nameLock);
			}
		}

		// Session
		initSession = getApplicationContext().isSetSessionManagement() && listener.hasOnSessionStart(this);
		if (initSession) {
			Object tmp = scopeContext.getExistingSessionScope(this);
			if (tmp != null) {
				initSession = false;
				if (session == null && tmp instanceof Session) session = (Session) tmp;
			}
		}

		if (initSession) {
			synchronized (SystemUtil.createToken("PageContext", name + ":" + getCFID())) {

				// we need to check it again within the lock, to make sure the call is exclusive
				initSession = getApplicationContext().isSetSessionManagement() && listener.hasOnSessionStart(this);

				if (initSession) {
					Object tmp = scopeContext.getExistingSessionScope(this);
					if (tmp != null) {
						initSession = false;
						if (session == null && tmp instanceof Session) session = (Session) tmp;
					}
				}

				// init session
				if (initSession) {
					// session must be initlaized here
					listener.onSessionStart(this, sessionScope());

				}
			}
		}
		return true;
	}

	/**
	 * @return the scope factory
	 */
	public ScopeFactory getScopeFactory() {
		return scopeFactory;
	}

	@Override
	public Tag getCurrentTag() {
		return currentTag;
	}

	@Override
	public long getStartTime() {
		return startTime;
	}

	public long getStartTimeNS() {
		return startTimeNS;
	}

	public long getEndTimeNS() {
		return endTimeNS;
	}

	public void setEndTimeNS(long endTimeNS) {
		this.endTimeNS = endTimeNS;
	}

	@Override
	public Thread getThread() {
		return thread;
	}

	public void setThread(Thread thread) {
		this.thread = thread;
	}

	/**
	 * @return the pool of reusable PageContext clones for the parallel iteration currently running on
	 *         this context, or null when no parallel iteration is active
	 */
	public lucee.runtime.concurrency.PageContextPool getParallelPool() {
		return parallelPool;
	}

	public void setParallelPool(lucee.runtime.concurrency.PageContextPool parallelPool) {
		this.parallelPool = parallelPool;
	}

	@Override
	public long getExecutionTime() {
		return executionTime;
	}

	@Override
	public void setExecutionTime(long executionTime) {
		this.executionTime = executionTime;
	}

	@Override
	public void compile(PageSource pageSource) throws PageException {
		Resource classRootDir = pageSource.getMapping().getClassRootDirectory();
		try {
			config.getCompiler().compile(config, pageSource, config.getTLDs(), config.getFLDs(), classRootDir, false, ignoreScopes());
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	public Struct transform(PageSource pageSource) throws PageException {
		try {
			return config.getCompiler().ast(config, pageSource, ignoreScopes());
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	public Struct transform(SourceCode sc, Boolean script) throws PageException {
		try {
			return config.getCompiler().ast(config, sc, ignoreScopes(), script);
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	public Struct transform(String realPath) throws PageException {
		return transform(PageSourceImpl.best(getRelativePageSources(realPath)));
	}

	@Override
	public void compile(String realPath) throws PageException {
		LogUtil.log(this, Log.LEVEL_INFO, PageContextImpl.class.getName(), "method PageContext.compile(String) should no longer be used!");
		compile(PageSourceImpl.best(getRelativePageSources(realPath)));
	}

	public HttpServlet getServlet() {
		return servlet;
	}

	@Override
	public lucee.runtime.Component loadComponent(String compPath) throws PageException {
		return ComponentLoader.searchComponent(this, null, compPath, null, null, false);
	}

	/**
	 * @return the base
	 */
	public PageSource getBase() {
		return base;
	}

	/**
	 * @param base the base to set
	 */
	public void setBase(PageSource base) {
		this.base = base;
	}

	@Override
	public DataSourceManager getDataSourceManager() {
		return manager;
	}

	@Override
	public Object evaluate(String expression) throws PageException {
		return new CFMLExpressionInterpreter(false).interpret(this, expression);
	}

	@Override
	public String serialize(Object expression) throws PageException {
		return Serialize.call(this, expression);
	}

	/**
	 * @return the activeUDF
	 */
	@Override
	public UDF getActiveUDF() {
		return activeUDF;
	}

	/**
	 * @param activeUDF the activeUDF to set
	 */
	public void setActiveUDF(UDF activeUDF) {
		this.activeUDF = activeUDF;
	}

	public Collection.Key getActiveUDFCalledName() {
		return activeUDFCalledName;
	}

	public void setActiveUDFCalledName(Collection.Key activeUDFCalledName) {
		this.activeUDFCalledName = activeUDFCalledName;
	}

	@Override
	public CFMLFactory getCFMLFactory() {
		return config.getFactory();
	}

	@Override
	public PageContext getParentPageContext() {
		// DebuggerImpl.deprecated(this, "PageContext.getParentPageContext", "the method
		// PageContext.getParentPageContext should no longer be used");

		return parent;
	}

	public PageContext getRootPageContext() {
		return root;
	}

	public Set<PageContext> getChildPageContexts() {
		return children;
	}

	public boolean removeChildPageContext(PageContext pc) {
		return children.remove(pc);
	}

	@Override
	public String[] getThreadScopeNames() {
		if (threads == null) return new String[0];
		return CollectionUtil.keysAsString(threads);
	}

	@Override
	public Threads getThreadScope(String name) {
		return getThreadScope(KeyImpl.init(name));
	}

	@Override
	public Threads getThreadScope(Collection.Key name) {// MUST who uses this? is cfthread/thread handling necessary
		if (threads == null) threads = new CFThread();
		Object obj = threads.get(name, null);
		if (obj instanceof Threads) return (Threads) obj;
		return null;
	}

	public Object getThreadScope(Collection.Key name, Object defaultValue) {
		if (threads == null) threads = new CFThread();
		if (name.equalsIgnoreCase(KeyConstants._cfthread)) return threads; // do not change this, this is used!
		/*
		 * if (name.equalsIgnoreCase(KeyConstants._thread)) { ThreadsImpl curr = getCurrentThreadScope(); if
		 * (curr != null) return curr; }
		 */
		return threads.get(name, defaultValue);
	}

	public Struct getCFThreadScope() {
		if (threads == null) threads = new CFThread();
		return threads;
	}

	public boolean isThreads(Object obj) {
		return threads == obj;
	}

	public void setCurrentThreadScope(ThreadsImpl thread) {
		currentThread = thread;
	}

	public ThreadsImpl getCurrentThreadScope() {
		return currentThread;
	}

	@Override
	public void setThreadScope(String name, Threads ct) {
		setThreadScope(KeyImpl.init(name), ct);
	}

	@Override
	public void setThreadScope(Collection.Key name, Threads ct) {
		hasFamily = true;
		if (threads == null) threads = new CFThread();
		else if (threads.size() >= CFThread.getThreadLimit()) threads.removeOldest();
		threads.setEL(name, ct);
	}

	/**
	 * Parallel iteration closures (arrayMap/each/filter with parallel=true) spawn cfthread
	 * from concurrent worker PCs that all share this.root, so writes here must be synchronised
	 * against the new safe-read accessors below.
	 */
	public void setAllThreadScope(Collection.Key name, Threads ct) {
		hasFamily = true;
		synchronized (this) {
			if (allThreads == null) allThreads = new LinkedHashMap<Collection.Key, Threads>();
			else if (allThreads.size() >= CFThread.getThreadLimit()) {
				CFThread.removeOldest(allThreads);
			}
			allThreads.put(name, ct);
		}
	}

	public Threads getAllThreadScope(Collection.Key name) {
		synchronized (this) {
			return allThreads == null ? null : allThreads.get(name);
		}
	}

	public Map<Collection.Key, Threads> snapshotAllThreadScope() {
		synchronized (this) {
			return allThreads == null ? null : new LinkedHashMap<Collection.Key, Threads>(allThreads);
		}
	}

	/**
	 * Returns a defensive snapshot so external callers can iterate without racing
	 * concurrent cfthread spawns from parallel iteration. Use the (Key) overload
	 * for single-name lookups to avoid the copy.
	 */
	public Map<Collection.Key, Threads> getAllThreadScope() {
		return snapshotAllThreadScope();
	}

	@Override
	public boolean hasFamily() {
		return hasFamily;
	}

	@Override
	public TimeZone getTimeZone() {
		if (timeZone != null) return timeZone;
		TimeZone tz = applicationContext == null ? null : getApplicationContext().getTimeZone();
		if (tz != null) return tz;
		return config.getTimeZone();
	}

	@Override
	public void setTimeZone(TimeZone timeZone) {
		this.timeZone = timeZone;
	}

	public void clearTimeZone() {
		this.timeZone = null;
	}

	// a pooled clone is reused by the next parallel element, restore the settings a fresh clone would inherit
	public void resetSettingsFrom(PageContextImpl tmplPC) {
		this.requestTimeout = tmplPC.requestTimeout;
		this.locale = tmplPC.locale;
		this.timeZone = tmplPC.timeZone;
		this.applicationContext = tmplPC.applicationContext == initApplicationContext ? null : tmplPC.applicationContext;
		if (enablecfoutputonly != 0) setCFOutputOnly((short) 0);
	}

	/**
	 * @return the requestId
	 */
	public int getRequestId() {
		return requestId;
	}

	private Set<String> pagesUsed = new HashSet<String>();

	private Stack<ActiveQuery> activeQueries = new Stack<ActiveQuery>();
	private Stack<ActiveLock> activeLocks = new Stack<ActiveLock>();

	private boolean literalTimestampWithTSOffset;

	private String tagName;

	private boolean dummy;
	private boolean listenSettings;

	public boolean isTrusted(Page page) {
		if (page == null) return false;

		short it = ((MappingImpl) page.getPageSource().getMapping()).getInspectTemplate();
		if (it == ConfigPro.INSPECT_NEVER) return true;
		if (it == ConfigPro.INSPECT_AUTO) return true;
		if (it == ConfigPro.INSPECT_ALWAYS) return false;

		return pagesUsed.contains("" + page.hashCode());
	}

	public void setPageUsed(Page page) {
		pagesUsed.add("" + page.hashCode());
	}

	@Override
	public void exeLogStart(int position, String id) {
		if (execLog != null) execLog.start(position, id);
	}

	@Override
	public void exeLogEnd(int position, String id) {
		if (execLog != null) execLog.end(position, id);
	}

	public ExecutionLog getExecutionLog() {
		return execLog;
	}

	@Override
	public ORMSession getORMSession(boolean create) throws PageException {
		if (ormSession == null || !ormSession.isValid()) {
			if (!create) return null;
			ormSession = config.getORMEngine(this).createSession(this);
		}
		DatasourceManagerImpl manager = (DatasourceManagerImpl) getDataSourceManager();
		manager.add(this, ormSession);

		return ormSession;
	}

	public boolean hasComponentCustomClassloading() {
		Component ac = getActiveComponent();
		if (ac instanceof ComponentImpl) {
			return ((ComponentImpl) ac).hasJavaSettings(this);
		}
		return false;
	}

	public ClassLoader getRPCClassLoader() throws IOException {
		return getRPCClassLoader(false, (JavaSettings) null);
	}

	public ClassLoader getRPCClassLoader(boolean reload) throws IOException {
		return getRPCClassLoader(reload, (JavaSettings) null);
	}

	public ClassLoader getRPCClassLoader(JavaSettings customJS) throws IOException {
		return getRPCClassLoader(false, customJS);
	}

	public ClassLoader getRPCClassLoader(boolean reload, JavaSettings customJS) throws IOException {
		ClassLoader cl = null;
		JavaSettings js = null;
		Component ac = getActiveComponent();
		if (ac instanceof ComponentImpl) {
			js = ((ComponentImpl) ac).getJavaSettings(this);
			if (js != null) {
				cl = config.getRPCClassLoader(reload, js);
			}
		}
		if (cl == null) {
			cl = config.getRPCClassLoader(reload, js = getApplicationContext().getJavaSettings());
		}

		if (customJS != null) {
			js = JavaSettingsImpl.merge(ConfigUtil.getConfigServerImpl(config), customJS, js);
			cl = config.getRPCClassLoader(reload, js);
		}
		return cl;
	}

	public void resetSession() {
		if (this.session != null && this.session instanceof JSession) {
			HttpSession httpSession = getHttpServletRequest().getSession(false);
			if (httpSession != null) httpSession.invalidate();
		}
		this.session = null;
	}

	public void resetClient() {
		this.client = null;
	}

	/**
	 * @return the gatewayContext
	 */
	public boolean isGatewayContext() {
		return gatewayContext;
	}

	/**
	 * @param gatewayContext the gatewayContext to set
	 */
	public void setGatewayContext(boolean gatewayContext) {
		this.gatewayContext = gatewayContext;
	}

	public void setListenerContext(boolean listenerContext) {
		this.listenerContext = listenerContext;
	}

	public void setServerPassword(Password serverPassword) {
		this.serverPassword = serverPassword;
	}

	public Password getServerPassword() {
		return serverPassword;
	}

	@Override
	public short getSessionType() {
		if (isGatewayContext()) return Config.SESSION_TYPE_APPLICATION;
		return applicationContext == null ? config.getSessionType() : getApplicationContext().getSessionType();
	}

	// this is just a wrapper method for ACF
	public Scope SymTab_findBuiltinScope(String name) throws PageException {
		return scope(name, null);
	}

	@Override
	public DataSource getDataSource(String datasource) throws PageException {

		DataSource ds = applicationContext == null ? null : getApplicationContext().getDataSource(datasource, null);
		if (ds != null) return ds;
		ds = getConfig().getDataSource(datasource, null);
		if (ds != null) return ds;

		throw DatabaseException.notFoundException(this, datasource);
	}

	@Override
	public DataSource getDataSource(String datasource, DataSource defaultValue) {
		DataSource ds = applicationContext == null ? null : getApplicationContext().getDataSource(datasource, null);
		if (ds == null) ds = getConfig().getDataSource(datasource, defaultValue);
		return ds;
	}

	public CacheConnection getCacheConnection(String cacheName, CacheConnection defaultValue) {
		cacheName = cacheName.toLowerCase().trim();

		CacheConnection cc = null;
		if (applicationContext != null) cc = getApplicationContext().getCacheConnection(cacheName, null);
		if (cc == null) cc = config.getCacheConnections().get(cacheName);
		if (cc == null) return defaultValue;

		return cc;
	}

	public CacheConnection getCacheConnection(String cacheName) throws CacheException {
		cacheName = cacheName.toLowerCase().trim();

		CacheConnection cc = null;
		if (applicationContext != null) cc = getApplicationContext().getCacheConnection(cacheName, null);
		if (cc == null) cc = config.getCacheConnections().get(cacheName);
		if (cc == null) throw CacheUtil.noCache(config, cacheName);

		return cc;
	}

	public void setActiveQuery(ActiveQuery activeQuery) {
		this.activeQueries.add(activeQuery);
	}

	public ActiveQuery[] getActiveQueries() {
		return activeQueries.toArray(new ActiveQuery[activeQueries.size()]);
	}

	public ActiveQuery releaseActiveQuery() {
		return activeQueries.pop();
	}

	public void setActiveLock(ActiveLock activeLock) {
		this.activeLocks.add(activeLock);
	}

	public ActiveLock[] getActiveLocks() {
		return activeLocks.toArray(new ActiveLock[activeLocks.size()]);
	}

	public ActiveLock releaseActiveLock() {
		return activeLocks.pop();
	}

	public PageException getPageException() {
		return pe;
	}

	@Override
	public Charset getResourceCharset() {
		Charset cs = applicationContext == null ? null : getApplicationContext().getResourceCharset();
		if (cs != null) return cs;
		return config.getResourceCharset();
	}

	@Override
	public Charset getWebCharset() {
		Charset cs = applicationContext == null ? null : getApplicationContext().getWebCharset();
		if (cs != null) return cs;
		return config.getWebCharset();
	}

	public short getScopeCascadingType() {
		return getApplicationContext().getScopeCascading();
	}

	public boolean getTypeChecking() {
		return applicationContext == null ? config.getTypeChecking() : getApplicationContext().getTypeChecking();
	}

	public boolean getAllowCompression() {
		return getApplicationContext().getAllowCompression();
	}

	public boolean getSuppressContent() {
		return getApplicationContext().getSuppressContent();
	}

	@Override
	public Object getCachedWithin(int type) {
		return applicationContext == null ? config.getCachedWithin(type) : getApplicationContext().getCachedWithin(type);
	}

	@Override
	public lucee.runtime.net.mail.Server[] getMailServers() {
		lucee.runtime.net.mail.Server[] appms = applicationContext == null ? null : getApplicationContext().getMailServers();
		if (ArrayUtil.isEmpty(appms)) return config.getMailServers();

		lucee.runtime.net.mail.Server[] cms = config.getMailServers();
		if (ArrayUtil.isEmpty(cms)) return appms;

		ArrayList<lucee.runtime.net.mail.Server> result = new ArrayList<lucee.runtime.net.mail.Server>();

		// first we fill it with the left array
		for (lucee.runtime.net.mail.Server appm: appms) {
			result.add(appm);
		}

		// Now we fill the second array, but only the one not existing yet
		for (lucee.runtime.net.mail.Server cm: cms) {
			if (!result.contains(cm)) result.add(cm);
		}
		return result.toArray(new lucee.runtime.net.mail.Server[result.size()]);

	}

	@Override
	public boolean getFullNullSupport() {
		if (applicationContext == null) return config.getFullNullSupport();
		return getApplicationContext().getFullNullSupport();
	}

	public void registerLazyStatement(Statement s) {
		if (lazyStats == null) lazyStats = new ArrayList<Statement>();
		lazyStats.add(s);
	}

	@Override
	public int getCurrentTemplateDialect() {
		return CFMLEngine.DIALECT_CFML;
	}

	@Override
	public int getRequestDialect() {
		return CFMLEngine.DIALECT_CFML;
	}

	@Override
	public void include(String realPath, boolean flush) throws IOException, PageServletException {
		include(realPath);
		if (flush) flush();
	}

	@Override
	public ELContext getELContext() {
		throw new RuntimeException("not supported!");
	}

	@Override
	public boolean ignoreScopes() {
		return ignoreScopes;
	}

	public void setIgnoreScopes(boolean ignoreScopes) {
		this.ignoreScopes = ignoreScopes;
	}

	public void setAppListenerType(int appListenerType) {
		this.appListenerType = appListenerType;
	}

	public int getAppListenerType() {
		return appListenerType;
	}

	public Log getLog(String name) {
		Log log = null;
		try {
			log = applicationContext == null ? config.getLog(name) : getApplicationContext().getLog(name);
		}
		catch (PageException e) {
			config.getLog("application").error(getClass().getName(), e);
		}
		if (log != null) return log;
		return config.getLog(name);
	}

	public Log getLog(String name, boolean createIfNecessary) {
		Log log = null;
		try {
			log = applicationContext == null ? config.getLog(name) : getApplicationContext().getLog(name);
		}
		catch (PageException e) {
			config.getLog("application").error(getClass().getName(), e);
		}
		if (log != null) return log;
		try {
			return config.getLog(name, createIfNecessary);
		}
		catch (PageException e) {
			return config.getLog(name);
		}
	}

	public java.util.Collection<String> getLogNames() throws PageException {
		String[] cnames = config.getLogNames();
		java.util.Collection<Collection.Key> anames = getApplicationContext().getLogNames();
		java.util.Collection<String> names = new HashSet<String>();
		copy(cnames, names);
		copy(anames, names);
		return names;
	}

	private void copy(java.util.Collection src, java.util.Collection<String> trg) {
		java.util.Iterator it = src.iterator();
		while (it.hasNext()) {
			trg.add(it.next().toString());
		}
	}

	private void copy(String[] src, java.util.Collection<String> trg) {
		for (String s: src) {
			trg.add(s);
		}
	}

	public void setTimestampWithTSOffset(boolean literalTimestampWithTSOffset) {
		this.literalTimestampWithTSOffset = literalTimestampWithTSOffset;
	}

	public boolean getTimestampWithTSOffset() {
		return literalTimestampWithTSOffset;
	}

	public void setTagName(String tagName) {
		this.tagName = tagName;
	}

	public String getTagName() {
		return this.tagName;
	}

	public List<String> getParentTagNames() {
		return this.parentTags;
	}

	public void addParentTag(String tagName) {
		if (!StringUtil.isEmpty(tagName)) {
			if (parentTags == null) parentTags = new ArrayList<String>();
			parentTags.add(tagName);
		}
	}

	public boolean isDummy() {
		return dummy;
	}

	public PageContextImpl setDummy(boolean dummy) {
		this.dummy = dummy;
		return this;
	}

	@Override
	public TimeSpan getCachedAfterTimeRange() {
		return getApplicationContext().getQueryCachedAfter();
	}

	public ProxyData getProxyData() {
		ProxyData pd = getApplicationContext().getProxyData();
		if (pd != null) return pd;
		return config.getProxyData();
	}

	public void setListenSettings(boolean listenSettings) {
		this.listenSettings = listenSettings;
	}

	public boolean getListenSettings() {
		return listenSettings;
	}

	public boolean allowImplicidQueryCall() {
		return getApplicationContext().getAllowImplicidQueryCall();
	}

	public Regex getRegex() {
		return applicationContext == null ? config.getRegex() : getApplicationContext().getRegex();
	}

	private static int getIdCounter() {
		int id = _idCounter.incrementAndGet();
		if (id < 0) {
			_idCounter.set(1);
			id = 1;
		}
		return id;
	}

	public boolean limitEvaluation() {
		return getApplicationContext().getLimitEvaluation();
	}

	public boolean variableNameExpressions() {
		ApplicationContext ac = getApplicationContext();
		if (ac instanceof ApplicationContextSupport) {
			return ((ApplicationContextSupport) ac).getVariableNameExpressions();
		}
		return ((ConfigPro) getConfig()).getVariableNameExpressions();
	}

	public long timeoutNoAction() {
		long tmp = lastTimeoutNoAction;
		lastTimeoutNoAction = System.currentTimeMillis();
		return tmp;
	}

	public AIEngine getAIEngine(String nameAI) throws PageException {
		return getApplicationContext().getAIEngine(nameAI);
	}

	/**
	 * @param connection the definition of an AI connection (same keys as an entry of this.ai), used
	 *            instead of the name of a connection
	 */
	public AIEngine getAIEngine(Struct connection) throws PageException {
		return ((ConfigPro) config).getAIEnginePool().getEngine(config, connection);
	}

	public AIEngine getAIEngine(String nameAI, AIEngine defaultValue) {
		try {
			return getApplicationContext().getAIEngine(nameAI);
		}
		catch (Exception e) {
			return defaultValue;
		}
	}

	public AISession createAISession(String nameAI, String systemMessage) throws PageException {
		return getAIEngine(nameAI).createSession(systemMessage, null, -1, -1D, -1, -1);
	}

	public AISession createAISession(String nameAI, String systemMessage, Conversation[] history, int limit, double temp, int connectTimeout, int socketTimeout)
			throws PageException {
		return getAIEngine(nameAI).createSession(systemMessage, history, limit, temp, connectTimeout, socketTimeout);
	}

	public AISession createAISession(Struct connection, String systemMessage, Conversation[] history, int limit, double temp, int connectTimeout, int socketTimeout)
			throws PageException {
		return getAIEngine(connection).createSession(systemMessage, history, limit, temp, connectTimeout, socketTimeout);
	}

	public AISession createAISessionById(String id, String systemMessage, Conversation[] history, int limit, double temp, int connectTimeout, int socketTimeout)
			throws PageException {
		AIEngine aie = AIEngineFactory.getExistingInstance(id, null);
		if (aie == null) throw new ApplicationException("there is no AIEngine stored with id [" + id + "]");
		return aie.createSession(systemMessage, history, limit, temp, connectTimeout, socketTimeout);
	}

	public String getNameFromDefault(String defaultName) throws PageException {
		if (StringUtil.isEmpty(defaultName, true)) throw new ApplicationException("default name cannot be empty.");
		defaultName = defaultName.trim();

		String res = getApplicationContext().getAIEngineNameForDefault(defaultName);
		if (!StringUtil.isEmpty(res)) return res;

		// TODO make a more direct way
		ConfigPro cp = config;
		for (String name: cp.getAIEngineNames()) {
			if (defaultName.equalsIgnoreCase(cp.getAIEngine(name).getDefault())) {
				return name;
			}
		}
		throw new ApplicationException("no match for default [" + defaultName + "] found.");
	}

	public String getNameFromDefault(String defaultName, String defaultValue) {
		if (StringUtil.isEmpty(defaultName, true)) return defaultValue;

		String res = getApplicationContext().getAIEngineNameForDefault(defaultName);
		if (!StringUtil.isEmpty(res)) return res;

		// TODO make a more direct way
		ConfigPro cp = config;
		for (String name: cp.getAIEngineNames()) {
			if (defaultName.equalsIgnoreCase(cp.getAIEngine(name).getDefault())) {
				return name;
			}
		}
		return defaultValue;
	}

	public lucee.runtime.Component loadInline(String realPath, String inlineName) throws PageException {
		return PageContextUtil.loadInline(this, realPath, inlineName);
	}

	// keep this for backward compatibility to jakarta 10 as long ExpressionEvaluator is not removed by
	// future versions
	@Override
	public ExpressionEvaluator getExpressionEvaluator() {
		throw new RuntimeException("not supported!");
	}

	// keep this for backward compatibility to jakarta 10 as long VariableResolver is not removed by
	// future versions
	@Override
	public VariableResolver getVariableResolver() {
		throw new RuntimeException("not supported!");
	}
}
