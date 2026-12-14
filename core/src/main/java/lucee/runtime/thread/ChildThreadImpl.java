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
package lucee.runtime.thread;

import java.io.ByteArrayOutputStream;
import java.io.Serializable;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.Map.Entry;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lucee.commons.io.DevNullOutputStream;
import lucee.commons.io.log.Log;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.Pair;
import lucee.runtime.Page;
import lucee.runtime.PageContext;
import lucee.runtime.PageContextImpl;
import lucee.runtime.PageSource;
import lucee.runtime.PageSourceImpl;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigPro;
import lucee.runtime.config.ConfigWeb;
import lucee.runtime.config.ConfigWebPro;
import lucee.runtime.debug.DebugEntryTemplate;
import lucee.runtime.debug.DebuggerImpl;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.exp.Abort;
import lucee.runtime.exp.PageException;
import lucee.runtime.exp.ParentException;
import lucee.runtime.net.http.HttpServletResponseDummy;
import lucee.runtime.net.http.HttpUtil;
import lucee.runtime.net.http.ReqRspUtil;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Duplicator;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.scope.Argument;
import lucee.runtime.type.scope.ArgumentThreadImpl;
import lucee.runtime.type.scope.Local;
import lucee.runtime.type.scope.LocalImpl;
import lucee.runtime.type.scope.Undefined;
import lucee.runtime.type.scope.UndefinedImpl;
import lucee.runtime.type.util.KeyConstants;
import lucee.runtime.util.PageContextUtil;

public final class ChildThreadImpl extends ChildThread implements Serializable {

	private static final long serialVersionUID = -8902836175312356628L;

	// private static final Set EMPTY = new HashSet();

	private int threadIndex;
	private PageContextImpl pc = null;
	// PageContextImpl pc =null;
	private final String tagName;
	private long start;
	private long endTime;
	private ThreadsImpl scope;

	// accesible from scope
	Struct content = new StructImpl();
	Struct catchBlock;
	// read from the polling in loops (InterruptCheck), so it must be visible across threads
	volatile boolean terminated;
	boolean completed;
	private volatile boolean interrupted;
	ByteArrayOutputStream output;

	// only used for type daemon
	private Page page;

	// only used for type task, demon attrs are not Serializable
	private Struct attrs;
	private SerializableCookie[] cookies;
	private String serverName;
	private String queryString;
	private Pair<String, String>[] parameters;
	private String requestURI;
	private Pair<String, String>[] headers;
	private Struct attributes;
	private String template;
	private long requestTimeout;

	private boolean serializable;

	String contentType;

	String contentEncoding;

	// when virtual=true the body runs on this (virtual) carrier thread instead of this ChildThread
	// itself
	private volatile Thread carrier;
	private boolean virtual;

	private Object threadScope;

	private final PageSource parentPageSource;

	private final boolean separateScopes;

	// Spawn offset for execution log (only set when exec logging enabled)
	private long spawnOffsetNano;

	public ChildThreadImpl(PageContextImpl parent, Page page, String tagName, int threadIndex, Struct attrs, boolean serializable, boolean separateScopes) {
		// Capture spawn offset only if execution logging is enabled
		if (parent != null && ((ConfigPro) parent.getConfig()).getExecutionLogEnabled()) {
			this.spawnOffsetNano = System.nanoTime() - parent.getStartTimeNS();
		}
		this.serializable = serializable;
		this.tagName = tagName;
		this.threadIndex = threadIndex;
		this.parentPageSource = parent != null ? parent.getCurrentPageSource() : null;
		this.separateScopes = separateScopes;
		start = System.currentTimeMillis();
		if (attrs == null) this.attrs = new StructImpl();
		else this.attrs = attrs;
		if (!serializable) {
			this.page = page;
			if (parent != null) {
				output = new ByteArrayOutputStream();
				try {
					this.pc = ThreadUtil.clonePageContext(parent, output, false, false, true);
				}
				catch (ConcurrentModificationException e) {// MUST search for:hhlhgiug
					this.pc = ThreadUtil.clonePageContext(parent, output, false, false, true);
				}
				// tag names
				this.pc.setTagName(tagName);
				this.pc.addParentTag(parent.getTagName());
				if (!separateScopes) {
					this.pc.undefinedScope().setMode(((UndefinedImpl) parent.undefinedScope()).getMode());
					// shared with this thread: bind, so they're synchronized and not recycled when the caller returns
					this.pc.setFunctionScopes(parent.localScope(true), parent.argumentsScope(true));
				}
			}
		}
		else {
			this.template = page.getPageSource().getRealpathWithVirtual();
			HttpServletRequest req = parent.getHttpServletRequest();
			serverName = req.getServerName();
			queryString = ReqRspUtil.getQueryString(req);
			cookies = SerializableCookie.toSerializableCookie(ReqRspUtil.getCookies(req, parent.getWebCharset()));
			parameters = HttpUtil.cloneParameters(parent, req);
			requestURI = req.getRequestURI();
			headers = HttpUtil.cloneHeaders(req);
			attributes = HttpUtil.getAttributesAsStruct(req);
			requestTimeout = parent.getRequestTimeout();
			// MUST here ist sill a mutch state values missing
		}
	}

	@Override
	public void run() {
		execute(null);
	}

	public void setVirtual(boolean virtual) {
		this.virtual = virtual;
	}

	public boolean isVirtualThread() {
		return virtual;
	}

	/**
	 * Starts the thread body. When {@link #isVirtualThread()} is true the body is executed on a Java
	 * virtual thread (carrier), otherwise this ChildThread is started as a regular platform thread.
	 */
	public void startThread(int priority) {
		if (virtual) {
			carrier = ThreadUtil.getThread(this, true);
			carrier.setName(getName());
			carrier.start();
		}
		else {
			setPriority(priority);
			setDaemon(false);
			start();
		}
	}

	/**
	 * @return the thread that actually executes the body: the virtual carrier when virtual, otherwise
	 *         this
	 */
	public Thread getExecutionThread() {
		Thread c = carrier;
		return c != null ? c : this;
	}

	public boolean isThreadAlive() {
		return getExecutionThread().isAlive();
	}

	public void joinThread() throws InterruptedException {
		getExecutionThread().join();
	}

	public void joinThread(long millis) throws InterruptedException {
		getExecutionThread().join(millis);
	}

	public Thread.State getExecutionState() {
		return getExecutionThread().getState();
	}

	public StackTraceElement[] threadStackTrace() {
		return getExecutionThread().getStackTrace();
	}

	public PageException execute(Config config) {
		PageContext oldPc = ThreadLocalPageContext.get(false);
		Page p = page;
		PageContextImpl pc = null;
		DebugEntryTemplate debugEntry = null;
		long time = System.nanoTime();
		try {
			// daemon
			if (this.pc != null) {
				pc = this.pc;
				ThreadLocalPageContext.registerChild(pc);
			}
			// task
			else {
				ConfigWebPro cwi;
				try {
					cwi = (ConfigWebPro) config;
					DevNullOutputStream os = DevNullOutputStream.DEV_NULL_OUTPUT_STREAM;
					HttpSession session = getExistingSession(oldPc);
					pc = ThreadUtil.createPageContext(cwi, os, serverName, requestURI, queryString, SerializableCookie.toCookies(cookies), headers, null, parameters, attributes,
							true, -1, session, null);
					pc.setRequestTimeout(requestTimeout);
					p = PageSourceImpl.loadPage(pc, cwi.getPageSources(oldPc == null ? pc : oldPc, null, template, false, false, true));
					// p=cwi.getPageSources(oldPc,null, template, false,false,true).loadPage(cwi);
				}
				catch (PageException e) {
					return e;
				}
				pc.addPageSource(p.getPageSource(), true);
			}

			if (!pc.isGatewayContext() && PageContextUtil.debug(pc)) {
				((DebuggerImpl) pc.getDebugger()).setThreadName(tagName);
				if (pc.hasDebugOptions(ConfigPro.DEBUG_TEMPLATE)) debugEntry = pc.getDebugger().getEntry(pc, p.getPageSource());
			}

			threadScope = pc.getCFThreadScope();
			pc.setCurrentThreadScope(new ThreadsImpl(this));
			pc.setThread(Thread.currentThread());

			// String encodings = pc.getHttpServletRequest().getHeader("Accept-Encoding");

			Undefined undefined = pc.us();

			int oldMode = -1;
			LocalImpl newLocal = null;
			Argument oldArgs = null;
			Local oldLocal = null;
			if (separateScopes) {

				// arguments
				oldArgs = pc.argumentsScope();
				Argument newArgs = new ArgumentThreadImpl((Struct) Duplicator.duplicate(attrs, false));
				Iterator<Entry<Key, Object>> it = attrs.entryIterator();
				Entry<Key, Object> e;
				while (it.hasNext()) {
					e = it.next();
					newArgs.setEL(e.getKey(), e.getValue());
				}

				// local
				newLocal = pc.getScopeFactory().getLocalInstance();
				oldLocal = pc.localScope();
				newLocal.setEL(KeyConstants._attributes, newArgs);

				oldMode = undefined.setMode(Undefined.MODE_LOCAL_OR_ARGUMENTS_ALWAYS);
				pc.setFunctionScopes(newLocal, newArgs);
			}

			try {
				p.threadCall(pc, threadIndex);
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
				if (!Abort.isSilentAbort(t)) {
					ConfigWeb c = pc.getConfig();
					ExceptionUtil.initCauseEL(t, new ParentException(parentPageSource, tagName));
					Log log = ThreadLocalPageContext.getLog(c, "thread");
					if (log != null) {
						try {
							log.log(Log.LEVEL_ERROR, this.getName(), t);
						}
						catch (Exception ex) {}
					}

					PageException pe = Caster.toPageException(t);
					if (!serializable) {
						catchBlock = pe.getCatchBlock(pc.getConfig());
					}

					return pe;
				}
			}
			finally {
				completed = true;
				if (separateScopes) {
					pc.setFunctionScopes(oldLocal, oldArgs);
					undefined.setMode(oldMode);
					if (newLocal != null) pc.getScopeFactory().recycle(pc, newLocal);
				}
				// pc.getScopeFactory().recycle(newArgs);

				if (pc.getHttpServletResponse() instanceof HttpServletResponseDummy) {
					HttpServletResponseDummy rsp = (HttpServletResponseDummy) pc.getHttpServletResponse();
					pc.flush();
					contentType = rsp.getContentType();
					Pair<String, Object>[] _headers = rsp.getHeaders();
					if (_headers != null) for (int i = 0; i < _headers.length; i++) {
						if (_headers[i].getName().equalsIgnoreCase("Content-Encoding")) contentEncoding = Caster.toString(_headers[i].getValue(), null);
					}
				}
				if (scope != null) scope.uncouple();
			}
		}
		finally {
			if (debugEntry != null) debugEntry.updateExeTime(System.nanoTime() - time);
			pc.setEndTimeNS(System.nanoTime());
			endTime = System.currentTimeMillis();
			pc.getConfig().getFactory().releaseLuceePageContext(pc, true);
			pc = null;
			if (oldPc != null) ThreadLocalPageContext.register(oldPc);
		}
		return null;
	}

	private HttpSession getExistingSession(PageContext oldPc) {
		if (oldPc == null) return null;
		if (oldPc.getSessionType() == Config.SESSION_TYPE_JEE || ((PageContextImpl) oldPc).hasCFSession()) {
			return oldPc.getSession();
		}
		return null;
	}

	@Override
	public String getTagName() {
		return tagName;
	}

	@Override
	public long getStartTime() {
		return start;
	}

	/*
	 * public Threads getThreadScopeX() { if(scope==null) scope=new ThreadsImpl(this); return scope; }
	 */

	public long getEndTime() {
		if (endTime == 0) return System.currentTimeMillis(); // endTime = 0 means the thread is still running
		return endTime;
	}

	public Object getThreads() {
		return threadScope;
	}

	@Override
	public void terminated() {
		terminated = true;
		// the body of a virtual cfthread runs on a carrier thread, so loops find out through the PageContext
		PageContextImpl p = pc;
		if (p != null) p.setStopRequested();
	}

	/**
	 * @return true if the thread was terminated (thread action="terminate"), as opposed to just
	 *         interrupted
	 */
	public boolean isTerminated() {
		return terminated;
	}

	@Override
	public void interrupt() {
		interrupted = true;
		Thread c = carrier;
		if (c != null) c.interrupt();
		else super.interrupt();
	}

	@Override
	public boolean isInterrupted() {
		if (interrupted) return true;
		Thread c = carrier;
		return c != null ? c.isInterrupted() : super.isInterrupted();
	}

	/**
	 * @return the pageSource
	 */
	public String getTemplate() {
		return template;
	}

	public void setScope(ThreadsImpl scope) {
		this.scope = scope;
	}

	// Execution log metadata getters
	public PageContext getParentPageContext() {
		return this.pc != null ? this.pc.getParentPageContext() : null;
	}

	public long getSpawnOffsetNano() {
		return spawnOffsetNano;
	}

}