package lucee.runtime.future;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.HttpServletRequest;
import lucee.commons.io.DevNullOutputStream;
import lucee.commons.lang.Pair;
import lucee.runtime.PageContext;
import lucee.runtime.config.ConfigWeb;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.listener.ApplicationContext;
import lucee.runtime.net.http.HttpUtil;
import lucee.runtime.net.http.ReqRspUtil;
import lucee.runtime.op.Caster;
import lucee.runtime.thread.SerializableCookie;
import lucee.runtime.thread.ThreadUtil;
import lucee.runtime.type.Struct;
import lucee.runtime.type.UDF;

public final class CallableUDF implements Callable<Object> {

	private UDF udf;
	private String serverName;
	private String queryString;
	private SerializableCookie[] cookies;
	private Pair<String, String>[] parameters;
	private String requestURI;
	private Pair<String, String>[] headers;
	private Struct attributes;
	private long requestTimeout;
	private ConfigWeb cw;
	private Object arg;
	private ApplicationContext ac;
	private java.util.concurrent.Future<Object> previous;
	private long previousTimeout;
	private boolean errorHandler;

	public CallableUDF(PageContext parent, UDF udf, java.util.concurrent.Future<Object> previous, long previousTimeout, boolean errorHandler) {
		this(parent, udf, Future.ARG_NULL);
		this.previous = previous;
		this.previousTimeout = previousTimeout;
		this.errorHandler = errorHandler;
	}

	public CallableUDF(PageContext parent, UDF udf, Object arg) {
		// this.template=page.getPageSource().getRealpathWithVirtual();
		HttpServletRequest req = parent.getHttpServletRequest();
		serverName = req.getServerName();
		queryString = ReqRspUtil.getQueryString(req);
		cookies = SerializableCookie.toSerializableCookie(ReqRspUtil.getCookies(req, parent.getWebCharset()));
		parameters = HttpUtil.cloneParameters(parent, req);
		requestURI = req.getRequestURI();
		headers = HttpUtil.cloneHeaders(req);
		attributes = HttpUtil.getAttributesAsStruct(req);
		requestTimeout = parent.getRequestTimeout();

		// ApplicationContext
		ac = parent.getApplicationContext();

		cw = parent.getConfig();
		this.udf = udf;
		this.arg = arg;
	}

	@Override
	public Object call() throws Exception {
		Object arg = this.arg;
		if (previous != null) {
			try {
				arg = previousTimeout > 0 ? previous.get(previousTimeout, TimeUnit.MILLISECONDS) : previous.get();
				if (errorHandler) return arg;
			}
			catch (ExecutionException ee) {
				if (!errorHandler) {
					Throwable cause = ee.getCause();
					if (cause instanceof Exception) throw (Exception) cause;
					throw ee;
				}
				arg = Caster.toPageException(ee).getCatchBlock(cw);
			}
		}
		PageContext pc = null;

		DevNullOutputStream os = DevNullOutputStream.DEV_NULL_OUTPUT_STREAM;
		pc = ThreadUtil.createPageContext(cw, os, serverName, requestURI, queryString, SerializableCookie.toCookies(cookies), headers, null, parameters, attributes, true, -1, null,
				null);
		pc.setRequestTimeout(requestTimeout);

		pc.setApplicationContext(ac);

		ThreadLocalPageContext.register(pc);

		try {
			return udf.call(pc, arg == Future.ARG_NULL ? new Object[] {} : new Object[] { arg }, true);
		}
		finally {
			pc.getConfig().getFactory().releasePageContext(pc);
		}

	}

}
