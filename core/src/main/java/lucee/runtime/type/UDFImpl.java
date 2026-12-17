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
package lucee.runtime.type;

import java.io.Externalizable;
import java.io.IOException;
import java.io.ObjectInput;
import java.io.ObjectOutput;
import java.util.Iterator;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.jsp.tagext.BodyContent;
import lucee.commons.lang.CFTypes;
import lucee.commons.lang.ExceptionUtil;
import lucee.runtime.Component;
import lucee.runtime.PageContext;
import lucee.runtime.PageContextImpl;
import lucee.runtime.PageSource;
import lucee.runtime.cache.CacheObject;
import lucee.runtime.cache.tag.CacheHandler;
import lucee.runtime.cache.tag.CacheHandlerCollectionImpl;
import lucee.runtime.cache.tag.CacheHandlerPro;
import lucee.runtime.cache.tag.CacheItem;
import lucee.runtime.cache.tag.udf.UDFCacheItem;
import lucee.runtime.component.MemberSupport;
import lucee.runtime.config.Config;
import lucee.runtime.config.NullSupportHelper;
import lucee.runtime.dump.DumpData;
import lucee.runtime.dump.DumpProperties;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.exp.ExpressionException;
import lucee.runtime.exp.PageException;
import lucee.runtime.exp.UDFCasterException;
import lucee.runtime.listener.ApplicationContextSupport;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;
import lucee.runtime.op.Duplicator;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.scope.Argument;
import lucee.runtime.type.scope.ArgumentIntKey;
import lucee.runtime.type.scope.Local;
import lucee.runtime.type.scope.LocalImpl;
import lucee.runtime.type.scope.Undefined;
import lucee.runtime.type.util.ComponentUtil;
import lucee.runtime.type.util.UDFUtil;
import lucee.runtime.writer.BodyContentUtil;

/**
 * defines an abstract class for a User defined Functions
 */
public class UDFImpl extends MemberSupport implements UDFPlus, Externalizable, CacheObject {

	private static final long serialVersionUID = -7288148349256615519L; // do not change

	protected Component ownerComponent;
	public UDFPropertiesBase properties;
	private final boolean canUseFastPath;
	private final int restIndex;

	/**
	 * DO NOT USE THIS CONSTRUCTOR! this constructor is only for deserialize process
	 */
	public UDFImpl() {
		super(0);
		this.canUseFastPath = false;
		this.restIndex = -1;
	}

	public UDFImpl(PageContext pc, UDFProperties properties) {
		super(properties.getAccess(), properties.getModifier());
		this.properties = (UDFPropertiesBase) properties;
		this.canUseFastPath = ((UDFPropertiesBase) properties).canUseFastPath;
		this.restIndex = ((UDFPropertiesBase) properties).restIndex;
	}

	public UDFImpl(UDFProperties properties) {
		super(properties.getAccess(), properties.getModifier());

		this.properties = (UDFPropertiesBase) properties;
		this.canUseFastPath = ((UDFPropertiesBase) properties).canUseFastPath;
		this.restIndex = ((UDFPropertiesBase) properties).restIndex;
	}

	public UDFImpl(UDFProperties properties, Component owner) {
		super(properties.getAccess(), properties.getModifier());
		this.properties = (UDFPropertiesBase) properties;
		this.canUseFastPath = ((UDFPropertiesBase) properties).canUseFastPath;
		this.restIndex = ((UDFPropertiesBase) properties).restIndex;

		setOwnerComponent(owner);
	}

	@Override
	protected final int hash() {
		return java.util.Objects.hash(getFunctionName(), getPageSource());
	}

	public UDF duplicate(Component cfc) {
		UDFImpl udf = new UDFImpl(properties);
		udf.ownerComponent = cfc;
		udf.setAccess(getAccess());
		return udf;
	}

	@Override
	public UDF duplicate(boolean deepCopy) {
		return duplicate(ownerComponent);
	}

	@Override
	public UDF duplicate() {
		return duplicate(ownerComponent);
	}

	@Override
	public Object implementation(PageContext pageContext) throws Throwable {
		return properties.getPage(pageContext).udfCall(pageContext, this, properties.getIndex());
	}

	private final Object castToAndClone(PageContext pc, FunctionArgument arg, Object value, int index, boolean fns) throws PageException {
		if (value == null && fns) return value;

		if (!((PageContextImpl) pc).getTypeChecking() || Decision.isCastableTo(pc, arg.getType(), arg.getTypeAsString(), value))
			return arg.isPassByReference() ? value : Duplicator.duplicate(value, true);
		throw new UDFCasterException(this, arg, value, index);
	}

	private final Object castTo(PageContext pc, FunctionArgument arg, Object value, int index) throws PageException {
		if (Decision.isCastableTo(pc, arg.getType(), arg.getTypeAsString(), value)) return value;
		throw new UDFCasterException(this, arg, value, index);
	}

	// with full null support, a null passed in (explicitly or forwarded via argumentCollection) falls back
	// to the default value if there is one (ACF compatible), it still counts as passed for required
	private Object nullOrDefault(PageContext pc, FunctionArgument arg, int index, Object _null) throws PageException {
		Object d = getDefaultValue(pc, index, _null);
		if (d == _null || d == null) return null;
		return castTo(pc, arg, d, index + 1);
	}

	private void defineArguments(PageContextImpl pc, FunctionArgument[] funcArgs, Object[] args, Argument newArgs) throws PageException {
		// define argument scope
		boolean fns = pc.getFullNullSupport();
		Object _null = NullSupportHelper.NULL(fns);

		for (int i = 0; i < funcArgs.length; i++) {
			// rest parameter, collects all remaining arguments
			if (i == restIndex) {
				Array rest = new ArrayImpl();
				for (int y = i; y < args.length; y++) {
					rest.appendEL(args[y]);
				}
				newArgs.setEL(funcArgs[i].getName(), rest);
				return;
			}
			// argument defined
			if (args.length > i && (args[i] != null || fns)) {
				newArgs.setEL(funcArgs[i].getName(), args[i] == null ? nullOrDefault(pc, funcArgs[i], i, _null) : castToAndClone(pc, funcArgs[i], args[i], i + 1, fns));
			}
			// argument not defined
			else {
				Object d = getDefaultValue(pc, i, _null);
				if (d == _null) {
					if (funcArgs[i].isRequired()) {
						throw new ExpressionException("The parameter [" + funcArgs[i].getName() + "] to function [" + getFunctionName() + "] is required but was not passed in.");
					}
					newArgs.setEL(funcArgs[i].getName(), Argument.NULL);
				}
				else {
					// with full null support a null default (e.g. query q=null) stays null, no cast (LDEV-6610)
					newArgs.setEL(funcArgs[i].getName(), d == null ? null : castTo(pc, funcArgs[i], d, i + 1));
				}
			}
		}
		for (int i = funcArgs.length; i < args.length; i++) {
			newArgs.setEL(ArgumentIntKey.init(i + 1), args[i]);
		}
	}

	private void defineArgumentsFast(PageContextImpl pc, FunctionArgument[] funcArgs, Object[] args, Argument newArgs) {
		// same result as defineArguments() for arguments without type, default or required flag
		boolean fns = pc.getFullNullSupport();
		for (int i = 0; i < funcArgs.length; i++) {
			if (args.length > i && (args[i] != null || fns)) newArgs.setEL(funcArgs[i].getName(), args[i]);
			else newArgs.setEL(funcArgs[i].getName(), Argument.NULL);
		}
		for (int i = funcArgs.length; i < args.length; i++) {
			newArgs.setEL(ArgumentIntKey.init(i + 1), args[i]);
		}
	}

	private void defineArguments(PageContextImpl pc, FunctionArgument[] funcArgs, Struct values, Argument newArgs) throws PageException {
		// argumentCollection
		UDFUtil.argumentCollection(values, funcArgs);
		// print.out(values.size());
		Object value;
		Collection.Key name;
		boolean fns = pc.getFullNullSupport();
		Object _null = NullSupportHelper.NULL(fns);

		for (int i = 0; i < funcArgs.length; i++) {
			// argument defined
			name = funcArgs[i].getName();
			value = values.remove(name, _null);
			// rest parameter
			if (i == restIndex) {
				if (value != _null) {
					newArgs.set(name, castTo(pc, funcArgs[i], value, i + 1));
				}
				else {
					// collect the remaining positional arguments (argumentCollection with an array)
					Array rest = new ArrayImpl();
					int pos = i + 1;
					Object v;
					while ((v = values.remove(ArgumentIntKey.init(pos), _null)) != _null) {
						rest.appendEL(v);
						pos++;
					}
					newArgs.set(name, rest);
				}
				continue;
			}
			if (value != _null) {
				newArgs.set(name, value == null ? nullOrDefault(pc, funcArgs[i], i, _null) : castToAndClone(pc, funcArgs[i], value, i + 1, fns));
				continue;
			}
			value = values.remove(ArgumentIntKey.init(i + 1), _null);
			if (value != _null) {
				newArgs.set(name, value == null ? nullOrDefault(pc, funcArgs[i], i, _null) : castToAndClone(pc, funcArgs[i], value, i + 1, fns));
				continue;
			}

			// default argument or exception
			Object defaultValue = getDefaultValue(pc, i, _null);// funcArgs[i].getDefaultValue();
			if (defaultValue == _null) {
				if (funcArgs[i].isRequired()) {
					throw new ExpressionException("The parameter [" + funcArgs[i].getName() + "] to function [" + getFunctionName() + "] is required but was not passed in.");
				}
				newArgs.set(name, Argument.NULL);
			}
			// with full null support a null default (e.g. query q=null) stays null, no cast (LDEV-6610)
			else newArgs.set(name, defaultValue == null ? null : castTo(pc, funcArgs[i], defaultValue, i + 1));
		}

		Iterator<Entry<Key, Object>> it = values.entryIterator();
		Entry<Key, Object> e;
		while (it.hasNext()) {
			e = it.next();
			newArgs.set(e.getKey(), e.getValue());
		}
	}

	public static Collection.Key toKey(Object obj) {
		if (obj == null) return null;
		if (obj instanceof Collection.Key) return (Collection.Key) obj;
		String str = Caster.toString(obj, null);
		if (str == null) return KeyImpl.init(obj.toString());
		return KeyImpl.init(str);
	}

	@Override
	public Object callWithNamedValues(PageContext pc, Struct values, boolean doIncludePath) throws PageException {
		return hasCachedWithin(pc) ? _callCachedWithin(pc, null, null, values, doIncludePath) : _call(pc, null, null, values, doIncludePath, null);
	}

	@Override
	public Object callWithNamedValues(PageContext pc, Collection.Key calledName, Struct values, boolean doIncludePath) throws PageException {
		return hasCachedWithin(pc) ? _callCachedWithin(pc, calledName, null, values, doIncludePath) : _call(pc, calledName, null, values, doIncludePath, null);
	}

	@Override
	public Object call(PageContext pc, Object[] args, boolean doIncludePath) throws PageException {
		return hasCachedWithin(pc) ? _callCachedWithin(pc, null, args, null, doIncludePath) : _call(pc, null, args, null, doIncludePath, null);
	}

	@Override
	public Object call(PageContext pc, Collection.Key calledName, Object[] args, boolean doIncludePath) throws PageException {
		return hasCachedWithin(pc) ? _callCachedWithin(pc, calledName, args, null, doIncludePath) : _call(pc, calledName, args, null, doIncludePath, null);
	}

	private boolean hasCachedWithin(PageContext pc) {
		return this.properties.getCachedWithin() != null || pc.getCachedWithin(Config.CACHEDWITHIN_FUNCTION) != null;
		// Maybe better return !StringUtil.isEmpty(this.properties.cachedWithin) ||
		// !StringUtil.isEmpty(pc.getCachedWithin(Config.CACHEDWITHIN_FUNCTION));
	}

	private Object getCachedWithin(PageContext pc) {
		if (this.properties.getCachedWithin() != null) return this.properties.getCachedWithin();
		return pc.getCachedWithin(Config.CACHEDWITHIN_FUNCTION);
	}

	/**
	 * LDEV-7098: fills the arguments scope outside of _call (cachedWithin, getCacheId), so the new
	 * arguments (and a fresh local) scope are bound while the defaults are evaluated, otherwise a
	 * default like b=a sees the caller's scopes instead of the arguments of this call.
	 */
	private void defineArgumentsBound(PageContextImpl pc, Object[] args, Struct values, Argument newArgs) throws PageException {
		newArgs.setFunctionArgumentNames(properties.getArgumentsSet());
		LocalImpl newLocal = pc.getScopeFactory().getLocalInstance();
		Undefined undefined = pc.undefinedScope();
		Argument oldArgs = pc.argumentsScope();
		Local oldLocal = pc.localScope();
		pc.setFunctionScopes(newLocal, newArgs);
		int oldCheckArgs = undefined.setMode((properties.getLocalMode() == null ? pc.getApplicationContext().getLocalMode() : properties.getLocalMode().intValue()));
		try {
			if (args != null) defineArguments(pc, getFunctionArguments(), args, newArgs);
			else defineArguments(pc, getFunctionArguments(), values, newArgs);
		}
		finally {
			pc.setFunctionScopes(oldLocal, oldArgs);
			undefined.setMode(oldCheckArgs);
			pc.getScopeFactory().recycle(pc, newLocal);
		}
	}

	private Object _callCachedWithin(PageContext pc, Collection.Key calledName, Object[] args, Struct values, boolean doIncludePath) throws PageException {
		PageContextImpl pci = (PageContextImpl) pc;

		Argument newArgs = pci.getScopeFactory().getArgumentInstance();
		defineArgumentsBound(pci, args, values, newArgs);

		Object cachedWithin = getCachedWithin(pc);
		String cacheId = CacheHandlerCollectionImpl.createId(this, null, newArgs);
		CacheHandler cacheHandler = pc.getConfig().getCacheHandlerCollection(Config.CACHE_TYPE_FUNCTION, null).getInstanceMatchingObject(cachedWithin, null);

		UDFCacheItem entry = getCacheItem(pc, cacheHandler, cacheId, cachedWithin);
		if (entry != null) return writeCacheItem(pci, entry, newArgs);

		// LDEV-1360: cold cache, only one call per cache key executes the function, concurrent calls wait for it
		if (cacheHandler == null) return executeAndCache(pci, calledName, args, values, doIncludePath, newArgs, null, cacheId, cachedWithin);

		final String flightKey = pc.getConfig().getIdentification().getId() + ":" + cacheId;
		Flight mine = new Flight();
		Flight other = IN_FLIGHT.putIfAbsent(flightKey, mine);
		if (other == null || other.owner == mine.owner) {
			// we are the first (or the function calls itself with the same arguments, then waiting would be a deadlock)
			if (other != null) return executeAndCache(pci, calledName, args, values, doIncludePath, newArgs, cacheHandler, cacheId, cachedWithin);
			try {
				// a call that finished since we checked the cache
				entry = getCacheItem(pc, cacheHandler, cacheId, cachedWithin);
				if (entry != null) return writeCacheItem(pci, entry, newArgs);
				return executeAndCache(pci, calledName, args, values, doIncludePath, newArgs, cacheHandler, cacheId, cachedWithin);
			}
			finally {
				IN_FLIGHT.remove(flightKey, mine);
				mine.latch.countDown();
			}
		}

		// somebody else is already executing the function, wait for the result
		try {
			long timeout = Math.max(1, pc.getRequestTimeout());
			other.latch.await(timeout, TimeUnit.MILLISECONDS);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw Caster.toPageException(e);
		}
		entry = getCacheItem(pc, cacheHandler, cacheId, cachedWithin);
		if (entry != null) return writeCacheItem(pci, entry, newArgs);

		// the other call failed (or did not cache), we execute the function ourself
		return executeAndCache(pci, calledName, args, values, doIncludePath, newArgs, cacheHandler, cacheId, cachedWithin);
	}

	private static final ConcurrentHashMap<String, Flight> IN_FLIGHT = new ConcurrentHashMap<String, Flight>();

	private static final class Flight {
		private final Thread owner = Thread.currentThread();
		private final CountDownLatch latch = new CountDownLatch(1);
	}

	private UDFCacheItem getCacheItem(PageContext pc, CacheHandler cacheHandler, String cacheId, Object cachedWithin) throws PageException {
		CacheItem cacheItem = null;
		if (cacheHandler instanceof CacheHandlerPro) {
			cacheItem = ((CacheHandlerPro) cacheHandler).get(pc, cacheId, cachedWithin);
		}
		else if (cacheHandler != null) { // TODO this else block can be removed when all cache handlers implement CacheHandlerPro
			cacheItem = cacheHandler.get(pc, cacheId);
		}
		return cacheItem instanceof UDFCacheItem ? (UDFCacheItem) cacheItem : null;
	}

	private Object writeCacheItem(PageContextImpl pci, UDFCacheItem entry, Argument newArgs) throws PageException {
		try {
			pci.write(entry.output);
			return entry.returnValue;
		}
		catch (IOException e) {
			throw Caster.toPageException(e);
		}
		finally {
			if (newArgs != null) pci.getScopeFactory().recycle(pci, newArgs);
		}
	}

	private Object executeAndCache(PageContextImpl pci, Collection.Key calledName, Object[] args, Struct values, boolean doIncludePath, Argument newArgs, CacheHandler cacheHandler,
			String cacheId, Object cachedWithin) throws PageException {
		// cached item not found, process and cache result if needed
		long start = System.nanoTime();

		// execute the function
		BodyContent bc = pci.pushBody();

		try {
			Object rtn = _call(pci, calledName, args, values, doIncludePath, newArgs);

			if (cacheHandler != null) {
				String out = bc.getString();
				cacheHandler.set(pci, cacheId, cachedWithin, new UDFCacheItem(out, rtn, getFunctionName(), getSource(), System.nanoTime() - start));
			}
			return rtn;
		}
		finally {
			BodyContentUtil.flushAndPop(pci, bc);
		}
	}

	private void populateArguments(PageContextImpl pci, FunctionArgument[] funcArgs, Object[] args, Struct values, Argument newArgs) throws PageException {
		if (args != null) {
			if (canUseFastPath && values == null) {
				defineArgumentsFast(pci, funcArgs, args, newArgs);
			}
			else {
				defineArguments(pci, funcArgs, args, newArgs);
			}
		}
		else {
			defineArguments(pci, funcArgs, values, newArgs);
		}
	}

	private Object _call(PageContext pc, Collection.Key calledName, Object[] args, Struct values, boolean doIncludePath, Argument newArgs) throws PageException {
		PageContextImpl pci = (PageContextImpl) pc;
		boolean existingNewArgs = newArgs != null;
		if (!existingNewArgs) newArgs = pci.getScopeFactory().getArgumentInstance();
		newArgs.setFunctionArgumentNames(properties.getArgumentsSet());
		LocalImpl newLocal = pci.getScopeFactory().getLocalInstance();

		Undefined undefined = pc.undefinedScope();
		Argument oldArgs = pc.argumentsScope();
		Local oldLocal = pc.localScope();
		Collection.Key oldCalledName = pci.getActiveUDFCalledName();

		pc.setFunctionScopes(newLocal, newArgs);
		pci.setActiveUDFCalledName(calledName);

		int oldCheckArgs = undefined.setMode((properties.getLocalMode() == null ? pc.getApplicationContext().getLocalMode() : properties.getLocalMode().intValue()));

		PageSource ps = null;
		PageSource psInc = null;
		try {
			ps = properties.getPageSource();
			if (doIncludePath) {
				psInc = ps;
				if (getOwnerComponent() != null) {
					psInc = ComponentUtil.getPageSource(getOwnerComponent());
					if (psInc == pci.getCurrentTemplatePageSource()) {
						psInc = null;
					}
				}
			}
			if (ps != null) pci.addPageSource(ps, psInc);
			pci.addUDF(this);

			//////////////////////////////////////////
			BodyContent bc = null;
			Boolean wasSilent = null;
			boolean bufferOutput = getBufferOutput(pci);
			boolean output = getOutput();
			if (!output) {
				if (bufferOutput) bc = pci.pushBody();
				else wasSilent = pc.setSilent() ? Boolean.TRUE : Boolean.FALSE;
			}

			UDF parent = null;
			if (ownerComponent != null) {
				parent = pci.getActiveUDF();
				pci.setActiveUDF(this);
			}
			Object returnValue = null;

			try {
				if (!existingNewArgs) {
					populateArguments(pci, getFunctionArguments(), args, values, newArgs);
				}

				// Debugger frame support - capture scopes for external debuggers
				// Must be AFTER defineArguments so function arguments are accessible for conditional breakpoints
				if (((PageContextImpl) pc).getExecutionLogEnabled()) {
					pci.pushDebuggerFrame(newLocal, newArgs, pc.variablesScope(), ps, getFunctionName(), properties.getStartLine());
				}

				returnValue = implementation(pci);
				if (ownerComponent != null) pci.setActiveUDF(parent);
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
				if (ownerComponent != null) pci.setActiveUDF(parent);
				if (!output) {
					if (bufferOutput) BodyContentUtil.flushAndPop(pc, bc);
					else if (!wasSilent) pc.unsetSilent();
				}
				// BodyContentUtil.flushAndPop(pc,bc);
				// LDEV-6282: notify before finally pops the UDF frame; marker dedups nested catches.
				PageException pe = Caster.toPageException(t);
				if (pci.getExecutionLogEnabled()) pci.debuggerNotifyThrow(pe);
				throw pe;
			}
			if (!output) {
				if (bufferOutput) BodyContentUtil.clearAndPop(pc, bc);
				else if (!wasSilent) pc.unsetSilent();
			}
			// BodyContentUtil.clearAndPop(pc,bc);

			if (returnValue == null && pci.getFullNullSupport()) return returnValue;
			if (properties.getReturnType() == CFTypes.TYPE_ANY || !pci.getTypeChecking()) return returnValue;
			if (Decision.isCastableTo(pc, properties.getReturnTypeAsString(), returnValue, false, false, -1)) return returnValue;
			UDFCasterException uce = new UDFCasterException(this, properties.getReturnTypeAsString(), returnValue);
			if (pci.getExecutionLogEnabled()) pci.debuggerNotifyThrow(uce);
			throw uce;

			// REALCAST return Caster.castTo(pageContext,returnType,returnValue,false);
			//////////////////////////////////////////

		}
		finally {
			if (ps != null) pc.removeLastPageSource(psInc != null);
			// Debugger frame support - pop before removeUDF to maintain consistency
			if (pci.getExecutionLogEnabled()) {
				pci.popDebuggerFrame();
			}
			pci.removeUDF();
			pci.setFunctionScopes(oldLocal, oldArgs);
			pci.setActiveUDFCalledName(oldCalledName);
			undefined.setMode(oldCheckArgs);
			pci.getScopeFactory().recycle(pci, newArgs);
			pci.getScopeFactory().recycle(pci, newLocal);
		}
	}

	@Override
	public DumpData toDumpData(PageContext pageContext, int maxlevel, DumpProperties dp) {
		return UDFUtil.toDumpData(pageContext, maxlevel, dp, this, UDFUtil.TYPE_UDF);
	}

	@Override
	public String getDisplayName() {
		return properties.getDisplayName();
	}

	@Override
	public String getHint() {
		return properties.getHint();
	}

	/*
	 * @Override public PageSource getPageSource() { return properties.pageSource; }
	 */

	@Override
	public String getSource() {
		return properties.getPageSource() != null ? properties.getPageSource().getDisplayPath() : "";
	}

	public Struct getMeta() {
		return properties.getMeta();
	}

	@Override
	public Struct getMetaData(PageContext pc) throws PageException {
		return ComponentUtil.getMetaData(pc, this, properties, null);
		// return getMetaData(pc, this);
	}

	@Override
	public Object getValue() {
		return this;
	}

	/**
	 * @param component the componentImpl to set
	 */
	@Override
	public void setOwnerComponent(Component component) {
		this.ownerComponent = component;
	}

	@Override
	public Component getOwnerComponent() {
		return ownerComponent;// +++
	}

	@Override
	public String toString() {
		StringBuilder sb = new StringBuilder(properties.getFunctionName());
		sb.append("(");
		int optCount = 0;
		FunctionArgument[] args = properties.getFunctionArguments();
		for (int i = 0; i < args.length; i++) {
			if (i > 0) sb.append(", ");
			if (!args[i].isRequired()) {
				sb.append("[");
				optCount++;
			}
			sb.append(args[i].getTypeAsString());
			sb.append(" ");
			sb.append(args[i].getName());
		}
		for (int i = 0; i < optCount; i++) {
			sb.append("]");
		}
		sb.append(")");
		return sb.toString();
	}

	@Override
	public Boolean getSecureJson() {
		return properties.getSecureJson();
	}

	@Override
	public Boolean getVerifyClient() {
		return properties.getVerifyClient();
	}

	@Override
	public Object clone() {
		return duplicate();
	}

	@Override
	public FunctionArgument[] getFunctionArguments() {
		return properties.getFunctionArguments();
	}

	@Override
	public Object getDefaultValue(PageContext pc, int index) throws PageException {
		return getDefaultValue(pc, index, null);
	}

	@Override
	public Object getDefaultValue(PageContext pc, int index, Object defaultValue) throws PageException {
		return properties.getPage(pc).udfDefaultValue(pc, properties.getIndex(), index, defaultValue);
	}

	// public abstract Object getDefaultValue(PageContext pc,int index) throws PageException;

	@Override
	public String getFunctionName() {
		return properties.getFunctionName();
	}

	@Override
	public boolean getOutput() {
		return properties.getOutput();
	}

	public Boolean getBufferOutput() {
		return properties.getBufferOutput();
	}

	@Override
	public boolean getBufferOutput(PageContext pc) {
		if (properties.getBufferOutput() != null) return properties.getBufferOutput().booleanValue();
		return (pc.getApplicationContext()).getBufferOutput();
	}

	@Override
	public int getReturnType() {
		return properties.getReturnType();
	}

	@Override
	public String getReturnTypeAsString() {
		return properties.getReturnTypeAsString();
	}

	@Override
	public String getDescription() {
		return properties.getDescription();
	}

	@Override
	public int getReturnFormat() {
		int format = properties.getReturnFormat(null);
		if (format < 0) {
			PageContext pc = ThreadLocalPageContext.get();
			if (pc != null) {
				ApplicationContextSupport acs = (ApplicationContextSupport) pc.getApplicationContext();
				if (acs != null) return acs.getReturnFormat();
			}
			return UDF.RETURN_FORMAT_WDDX;
		}
		return format;
	}

	@Override
	public int getReturnFormat(int defaultValue) {
		int format = properties.getReturnFormat(null);
		if (format < 0) return defaultValue;
		return format;
	}

	public final String getReturnFormatAsString() {
		return UDFUtil.toReturnFormat(getReturnFormat(), "wddx");
	}

	@Override
	public void readExternal(ObjectInput in) throws IOException, ClassNotFoundException {
		// access
		setAccess(in.readInt());

		// properties
		properties = (UDFPropertiesBase) in.readObject();
	}

	@Override
	public void writeExternal(ObjectOutput out) throws IOException {
		// access
		out.writeInt(getAccess());

		// properties
		out.writeObject(properties);
	}

	@Override
	public boolean equals(Object obj) {
		if (!(obj instanceof UDF)) return false;
		return equals(this, (UDF) obj);
	}

	public static boolean equals(UDF left, UDF right) {
		// print.e(left.getFunctionName()+":"+right.getFunctionName());
		if (!left.id().equals(right.id()) || !_eq(left.getFunctionName(), right.getFunctionName()) || left.getAccess() != right.getAccess()
				|| !_eq(left.getFunctionName(), right.getFunctionName()) || left.getOutput() != right.getOutput() || left.getReturnFormat() != right.getReturnFormat()
				|| left.getReturnType() != right.getReturnType() || !_eq(left.getReturnTypeAsString(), right.getReturnTypeAsString())
				|| !_eq(left.getSecureJson(), right.getSecureJson()) || !_eq(left.getVerifyClient(), right.getVerifyClient()))
			return false;

		// Arguments
		FunctionArgument[] largs = left.getFunctionArguments();
		FunctionArgument[] rargs = right.getFunctionArguments();
		if (largs.length != rargs.length) return false;
		for (int i = 0; i < largs.length; i++) {
			if (!largs[i].equals(rargs[i])) return false;
		}

		return true;
	}

	private static boolean _eq(Object left, Object right) {
		if (left == null) return right == null;
		return left.equals(right);
	}

	@Override
	public int getIndex() {
		return properties.getIndex();
	}

	@Override
	public String id() {
		return properties.id();
	}

	@Override
	public PageSource getPageSource() {
		return this.properties.getPageSource();
	}

	@Override
	public String getCacheId(Collection arguments, String defaultValue) {
		// build the id from the same argument scope a cached call uses, otherwise cachedWithinFlush/cachedWithinId miss
		PageContextImpl pc = (PageContextImpl) ThreadLocalPageContext.get();
		if (pc != null) {
			Argument newArgs = pc.getScopeFactory().getArgumentInstance();
			try {
				if (arguments instanceof Struct) {
					defineArgumentsBound(pc, null, (Struct) Duplicator.duplicate(arguments, false), newArgs);
					return CacheHandlerCollectionImpl.createId(this, null, newArgs);
				}
				if (Decision.isCastableToArray(arguments)) {
					Object[] arr = Caster.toNativeArray(arguments, null);
					if (arr != null) {
						defineArgumentsBound(pc, arr, null, newArgs);
						return CacheHandlerCollectionImpl.createId(this, null, newArgs);
					}
				}
			}
			catch (PageException pe) {
			}
			finally {
				pc.getScopeFactory().recycle(pc, newArgs);
			}
		}
		if (arguments instanceof Struct) {
			return CacheHandlerCollectionImpl.createId(this, null, (Struct) arguments);
		}
		if (Decision.isCastableToArray(arguments)) {
			Object[] arr = Caster.toNativeArray(arguments, null);
			if (arr != null) return CacheHandlerCollectionImpl.createId(this, arr, null);
		}
		return defaultValue;
	}

	@Override
	public int getCachetype() {
		return Config.CACHE_TYPE_FUNCTION;
	}

}
