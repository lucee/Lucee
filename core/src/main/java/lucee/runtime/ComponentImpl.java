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

import java.io.Externalizable;
import java.io.IOException;
import java.io.ObjectInput;
import java.io.ObjectOutput;
import java.net.URL;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import lucee.commons.collection.MapFactory;
import lucee.commons.digest.Hash;
import lucee.commons.io.DevNullOutputStream;
import lucee.commons.io.res.Resource;
import lucee.commons.io.res.util.ResourceUtil;
import lucee.commons.lang.CFTypes;
import lucee.commons.lang.ClassException;
import lucee.commons.lang.ClassUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.Pair;
import lucee.commons.lang.StringUtil;
import lucee.commons.lang.types.RefBoolean;
import lucee.commons.lang.types.RefBooleanImpl;
import lucee.runtime.component.AbstractFinal;
import lucee.runtime.component.AbstractFinal.UDFB;
import lucee.runtime.component.ComponentLoader;
import lucee.runtime.component.ComponentPageRef;
import lucee.runtime.component.DataMember;
import lucee.runtime.component.ExpressionDefault;
import lucee.runtime.component.ImportDefintion;
import lucee.runtime.component.Member;
import lucee.runtime.component.MetaDataSoftReference;
import lucee.runtime.component.MetadataUtil;
import lucee.runtime.component.Property;
import lucee.runtime.component.PropertyImpl;
import lucee.runtime.component.StaticStruct;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigPro;
import lucee.runtime.config.ConfigUtil;
import lucee.runtime.config.ConfigWeb;
import lucee.runtime.config.ConfigWebPro;
import lucee.runtime.config.NullSupportHelper;
import lucee.runtime.debug.DebugEntryTemplate;
import lucee.runtime.dump.DumpData;
import lucee.runtime.dump.DumpProperties;
import lucee.runtime.dump.DumpRow;
import lucee.runtime.dump.DumpTable;
import lucee.runtime.dump.DumpUtil;
import lucee.runtime.dump.SimpleDumpData;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.ExpressionException;
import lucee.runtime.exp.PageException;
import lucee.runtime.functions.dynamicEvaluation.EvaluateComponent;
import lucee.runtime.functions.system.ContractPath;
import lucee.runtime.interpreter.CFMLExpressionInterpreter;
import lucee.runtime.listener.JavaSettings;
import lucee.runtime.listener.JavaSettingsImpl;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Duplicator;
import lucee.runtime.op.ThreadLocalDuplication;
import lucee.runtime.op.date.DateCaster;
import lucee.runtime.reflection.Reflector;
import lucee.runtime.rest.RestUtil;
import lucee.runtime.thread.SerializableCookie;
import lucee.runtime.thread.ThreadUtil;
import lucee.runtime.type.ArrayImpl;
import lucee.runtime.type.Collection;
import lucee.runtime.type.FunctionArgument;
import lucee.runtime.type.IteratorablePro;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Null;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.UDF;
import lucee.runtime.type.BoundUDF;
import lucee.runtime.type.UDFGSProperty;
import lucee.runtime.type.UDFImpl;
import lucee.runtime.type.UDFPlus;
import lucee.runtime.type.UDFProperties;
import lucee.runtime.type.cfc.ComponentEntryIterator;
import lucee.runtime.type.cfc.ComponentValueIterator;
import lucee.runtime.type.dt.DateTime;
import lucee.runtime.type.it.ComponentIterator;
import lucee.runtime.type.it.StringIterator;
import lucee.runtime.type.scope.AccessModifier;
import lucee.runtime.type.scope.Argument;
import lucee.runtime.type.scope.ArgumentImpl;
import lucee.runtime.type.scope.ArgumentIntKey;
import lucee.runtime.type.scope.Variables;
import lucee.runtime.type.util.ArrayUtil;
import lucee.runtime.type.util.ComponentUtil;
import lucee.runtime.type.util.KeyConstants;
import lucee.runtime.type.util.ListUtil;
import lucee.runtime.type.util.PropertyFactory;
import lucee.runtime.type.util.StructSupport;
import lucee.runtime.type.util.StructUtil;
import lucee.runtime.type.util.UDFUtil;
import lucee.transformer.bytecode.util.SimpleMethod;
import lucee.transformer.bytecode.util.SimpleMethodUDF;

/**
 * %**% MUST add handling for new attributes (style, namespace, serviceportname, porttypename,
 * wsdlfile, bindingname, and output)
 */
public final class ComponentImpl extends StructSupport implements IteratorablePro, Externalizable, Component, coldfusion.runtime.TemplateProxy, AccessModifier {
	private static final long serialVersionUID = -245618330485511484L; // do not change this

	private static final Interface[] EMPTY = new Interface[0];

	/*
	 * !!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!
	 * !!!!!!!!!!! Any change here must be changed in the method writeExternal,readExternal as well
	 * !!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!
	 * !!!!!!!!!!!
	 */
	ComponentProperties properties;
	private Map<Key, Member> _data;
	private Map<Key, UDF> _udfs;
	private Boolean isRestEnabled = null;

	ComponentImpl top = this;
	ComponentImpl base;
	private PageSource pageSource;
	private ComponentPageImpl cp;
	private ComponentScope scope;

	// for all the same
	private int dataMemberDefaultAccess;
	// private final Boolean _triggerDataMember=null;

	// state control of component
	boolean isInit = false;

	// private AbstractCollection abstrCollection;

	private boolean useShadow;
	private boolean entity;
	boolean afterConstructor;

	// keys this component's setProperty seeded — lazy-init
	private Set<Key> ownPropertyDefaults;
	// private Map<Key,UDF> constructorUDFs;
	private boolean loaded;
	private boolean hasInjectedFunctions;
	private boolean isExtended; // is this component extended by another component?

	StaticScope _static = null;
	// true only while this instance's own static constructor runs, on the constructing thread, before
	// the instance is published; volatile so later readers on other threads see the final false
	volatile boolean insideStaticConstr;

	private AbstractFinal absFin;

	private ImportDefintion[] importDefintions;

	private short hasInit;

	private static ThreadLocalConstrCall statConstr = new ThreadLocalConstrCall();

	/**
	 * Constructor of the Component, USED ONLY FOR DESERIALIZE
	 */
	public ComponentImpl() {}

	/**
	 * constructor of the class
	 * 
	 * @param componentPage
	 * @param output
	 * @param _synchronized
	 * @param extend
	 * @param implement
	 * @param hint
	 * @param dspName
	 * @param callPath
	 * @param realPath
	 * @param style
	 * @param persistent
	 * @param accessors
	 * @param modifier
	 * @param meta
	 * @throws ApplicationException
	 */
	public ComponentImpl(ComponentPageImpl componentPage, Boolean output, boolean _synchronized, String extend, String implement, String hint, String dspName, String callPath,
			boolean realPath, String style, boolean persistent, boolean accessors, int modifier, boolean isExtended, StructImpl meta) throws ApplicationException {
		String sub = componentPage.getSubname();
		String appendix = StringUtil.isEmpty(sub) ? "" : "$" + sub;

		// Extract initmethod from metadata and convert to Key, default to KeyConstants._init
		Key initKey = KeyConstants._init;
		if (meta != null) {
			Object initMethodObj = meta.get(KeyConstants._initmethod, null);
			if (initMethodObj instanceof String) {
				initKey = KeyImpl.init((String) initMethodObj);
			}
		}

		this.properties = new ComponentProperties(componentPage.getComponentName(), dspName, extend.trim(), implement, hint, output, callPath + appendix, realPath,
				componentPage.getSubname(), _synchronized, null, persistent, accessors, modifier, meta, initKey);

		this.cp = componentPage;
		this.pageSource = componentPage.getPageSource();
		this.importDefintions = componentPage.getImportDefintions();
		// if(modifier!=0)
		if (!StringUtil.isEmpty(style) && !"rpc".equals(style))
			throw new ApplicationException("style [" + style + "] is not supported, only the following styles are supported: [rpc]");
		this.isExtended = isExtended;
	}

	public JavaSettings getJavaSettings(PageContext pc) throws IOException {

		boolean is = this.cp.isJavaSettingsInitialized();
		if (!is) {
			synchronized (cp) {
				is = this.cp.isJavaSettingsInitialized();
				if (!is) {
					boolean mergeConfig = false;
					JavaSettings js = null;

					// implements
					if (absFin != null && absFin.hasInterfaces()) {
						Iterator<InterfaceImpl> it = absFin.getInterfaceIt();
						InterfaceImpl i;
						Map tmp;
						Struct sct;
						while (it.hasNext()) {
							i = it.next();
							try {
								tmp = i.meta;
								if (tmp != null) {
									sct = Caster.toStruct(tmp, false);
									if (JavaSettingsImpl.doMerge(sct, false)) mergeConfig = true;
									js = JavaSettingsImpl.merge(

											ConfigUtil.getConfigServerImpl(pc.getConfig()),

											js,

											JavaSettingsImpl.readJavaSettings(pc, sct, "interface [" + i.getPageSource().getDisplayPath() + "]")

									);
								}
							}
							catch (PageException e) {
								throw ExceptionUtil.toIOException(e);
							}
						}
					}

					// extends
					if (base != null) {
						js = JavaSettingsImpl.merge(ConfigUtil.getConfigServerImpl(pc.getConfig()), js, base.getJavaSettings(pc));
					}

					// current
					js = JavaSettingsImpl.merge(ConfigUtil.getConfigServerImpl(pc.getConfig()), js, JavaSettingsImpl.readJavaSettings(pc, properties.meta, "component [" + pageSource.getDisplayPath() + "]"));
					if (mergeConfig) js = JavaSettingsImpl.merge(ConfigUtil.getConfigServerImpl(pc.getConfig()), ((ConfigPro) pc.getConfig()).getJavaSettings(), js);

					return this.cp.setJavaSettings(js);
				}
			}
		}
		return this.cp.getJavaSettings();
	}

	public boolean hasJavaSettings(PageContext pc) {
		try {
			return getJavaSettings(pc) != null;
		}
		catch (IOException ioe) {
			return false;
		}
	}

	public short hasInit() {
		return hasInit;
	}

	@Override
	public ComponentImpl duplicate(boolean deepCopy) {
		ComponentImpl top = _duplicate(deepCopy, true);
		setTop(top, top);

		return top;
	}

	public ComponentImpl _duplicate(boolean deepCopy, boolean isTop) {
		ComponentImpl trg = new ComponentImpl();
		boolean inside = ThreadLocalDuplication.set(this, trg);
		try {
			// attributes
			trg.pageSource = pageSource;
			trg.cp = cp;
			// trg._triggerDataMember=_triggerDataMember;
			trg.useShadow = useShadow;
			trg._static = _static;
			trg.entity = entity;
			trg.hasInjectedFunctions = hasInjectedFunctions;
			trg.isExtended = isExtended;
			trg.afterConstructor = afterConstructor;
			trg.dataMemberDefaultAccess = dataMemberDefaultAccess;
			// LDEV-6298 follow-up: ComponentProperties is treated as immutable post-init
			// (its only post-init mutator setInline() runs in ComponentLoader before any
			// duplicate, and the inner property/meta maps are populated once during init).
			// Share the wrapper rather than allocating a fresh one per duplicate.
			trg.properties = properties;
			trg.isInit = isInit;
			trg.absFin = absFin;
			trg.isRestEnabled = this.isRestEnabled;

			// importDefintions
			trg.importDefintions = importDefintions;

			boolean useShadow = scope instanceof ComponentScopeShadow;
			if (!useShadow) trg.scope = new ComponentScopeThis(trg);

			if (base != null) {
				trg.base = base._duplicate(deepCopy, false);

				trg._data = trg.base._data;
				Map<Key, UDF> baseMap = isRestEnabled ? new LinkedHashMap<Key, UDF>(trg.base._udfs) : new HashMap<Key, UDF>(trg.base._udfs);
				trg._udfs = duplicateUTFMap(this, trg, _udfs, baseMap);

				if (useShadow) trg.scope = new ComponentScopeShadow(trg, (ComponentScopeShadow) trg.base.scope, false);
			}
			else {
				// clone data member, ignore udfs for the moment
				trg._data = duplicateDataMember(trg, _data, new HashMap<Key, Member>(), deepCopy);
				Map<Key, UDF> newMap = isRestEnabled ? new LinkedHashMap<Key, UDF>() : new HashMap<Key, UDF>();
				trg._udfs = duplicateUTFMap(this, trg, _udfs, newMap);

				if (useShadow) {
					ComponentScopeShadow css = (ComponentScopeShadow) scope;
					trg.scope = new ComponentScopeShadow(trg, duplicateDataMember(trg, css.getShadow(), MapFactory.<Key, Member>getConcurrentMap(), deepCopy));
				}
			}

			// at the moment this makes no sense, because this map is no more used after constructor has runned
			// and for a clone the constructor is not executed,
			// but perhaps this is used in future
			/*
			 * if(constructorUDFs!=null){ trg.constructorUDFs=new HashMap<Collection.Key, UDF>(); addUDFS(trg,
			 * constructorUDFs, trg.constructorUDFs); }
			 */

			if (isTop) {
				setTop(trg, trg);

				addUDFS(trg, _data, trg._data);
				if (useShadow) {
					addUDFS(trg, ((ComponentScopeShadow) scope).getShadow(), ((ComponentScopeShadow) trg.scope).getShadow());
				}
			}
		}
		finally {
			if (!inside) ThreadLocalDuplication.reset();
		}

		return trg;
	}

	private static void addUDFS(ComponentImpl trgComp, Map src, Map trg) {
		if (!src.isEmpty()) {
			Iterator it = src.entrySet().iterator();
			Map.Entry entry;
			Object key, value;
			UDF udf;
			ComponentImpl comp, owner;
			boolean done;
			while (it.hasNext()) {
				entry = (Entry) it.next();
				key = entry.getKey();
				value = entry.getValue();
				if (value instanceof UDF) {
					udf = (UDF) value;
					done = false;
					// get udf from _udf
					owner = (ComponentImpl) udf.getOwnerComponent();
					if (owner != null) {
						comp = trgComp;
						do {
							if (owner.pageSource == comp.pageSource) break;
						}
						while ((comp = comp.base) != null);
						if (comp != null) {
							value = comp._udfs.get(key);
							trg.put(key, value);
							done = true;
						}
					}
					// udf with no owner
					if (!done) {
						if (udf instanceof UDFGSProperty) trg.put(key, udf); // LDEV-6236 flyweight accessor — stateless, safe to share
						else trg.put(key, udf.duplicate());
					}

					// print.o(owner.pageSource.getComponentName()+":"+udf.getFunctionName());
				}
			}
		}
	}

	/**
	 * duplicate the datamember in the map, ignores the udfs
	 * 
	 * @param c
	 * @param map
	 * @param newMap
	 * @param deepCopy
	 * @return
	 */
	public static Map duplicateDataMember(ComponentImpl c, Map map, Map newMap, boolean deepCopy) {
		if (!map.isEmpty()) {
			Iterator it = map.entrySet().iterator();
			Map.Entry entry;
			Object value;
			while (it.hasNext()) {
				entry = (Entry) it.next();
				value = entry.getValue();

				if (!(value instanceof UDF)) {
					if (deepCopy) value = Duplicator.duplicate(value, deepCopy);
					newMap.put(entry.getKey(), value);
				}
			}
		}
		return newMap;
	}

	public static Map<Key, UDF> duplicateUTFMap(ComponentImpl src, ComponentImpl trg, Map<Key, UDF> srcMap, Map<Key, UDF> trgMap) {
		if (!srcMap.isEmpty()) {
			UDF udf;
			for (Entry<Key, UDF> e: srcMap.entrySet()) {
				udf = e.getValue();

				// LDEV-6298 v2: share the flyweight accessor across original + duplicate.
				// Slow-path dispatch is now bound at extraction time via BoundUDF, so it no longer
				// trusts srcComponent — sharing is safe. pageSource compare so chained duplicates match.
				// LDEV-3335: null owner means a stateless class-level flyweight (pool entry) — share unconditionally.
				if (udf instanceof UDFGSProperty) {
					Component owner = udf.getOwnerComponent();
					if (owner == null || owner.getPageSource() == src.getPageSource()) {
						trgMap.put(e.getKey(), udf);
					}
					continue;
				}

				if (udf.getOwnerComponent() == src) {
					UDF clone = e.getValue().duplicate();
					if (clone instanceof UDFPlus) {
						UDFPlus cp = (UDFPlus) clone;
						cp.setOwnerComponent(trg);
						cp.setAccess(udf.getAccess());
					}
					trgMap.put(e.getKey(), clone);
				}

			}
		}
		return trgMap;
	}

	/**
	 * initalize the Component
	 * 
	 * @param pageContext
	 * @param componentPage
	 * @throws PageException
	 */
	public void init(PageContext pageContext, ComponentPageImpl componentPage, boolean executeConstr) throws PageException {
		this.pageSource = componentPage.getPageSource();

		// extends
		if (!StringUtil.isEmpty(properties.extend)) {
			base = ComponentLoader.searchComponent(pageContext, componentPage.getPageSource(), properties.extend, Boolean.TRUE, null, true, executeConstr);
		}
		else {
			base = ((ConfigWebPro) pageContext.getConfig()).getBaseComponentInstance(pageContext, componentPage, executeConstr);
		}
		hasInit = componentPage.hasInit();

		isRestEnabled = RestUtil.isRestEnabled(properties.meta);

		if (base != null) {
			this.dataMemberDefaultAccess = base.dataMemberDefaultAccess;
			this._static = new StaticScope(base._static, this, new ComponentPageRef(componentPage), dataMemberDefaultAccess);
			this.absFin = base.absFin;
			_data = base._data;
			_udfs = isRestEnabled ? new LinkedHashMap<Key, UDF>(base._udfs) : new HashMap<Key, UDF>(base._udfs);
			setTop(this, base);
			if (hasInit != ComponentUtil.HAS_INIT_TRUE) {
				hasInit = base.hasInit();
			}
		}
		else {
			this.dataMemberDefaultAccess = pageContext.getConfig().getComponentDataMemberDefaultAccess();
			this._static = new StaticScope(null, this, new ComponentPageRef(componentPage), dataMemberDefaultAccess);
			// TODO get per CFC setting
			// this._triggerDataMember=pageContext.getConfig().getTriggerComponentDataMember();
			_udfs = isRestEnabled ? new LinkedHashMap<Key, UDF>() : new HashMap<Key, UDF>();
			_data = MapFactory.getConcurrentMap();
		}
		// implements
		if (!StringUtil.isEmpty(properties.implement)) {
			if (absFin == null) absFin = new AbstractFinal();
			absFin.add(InterfaceImpl.loadInterfaces(pageContext, getPageSource(), properties.implement));
			// abstrCollection.implement(pageContext,getPageSource(),properties.implement);
		}

		long indexBase = 0;
		if (base != null) {
			indexBase = base.cp.getStaticStruct().index();
		}

		// scope
		useShadow = base == null ? (pageContext.getConfig().useComponentShadow()) : base.useShadow;
		if (useShadow) {
			if (base == null) scope = new ComponentScopeShadow(this, MapFactory.getConcurrentMap());
			else scope = new ComponentScopeShadow(this, (ComponentScopeShadow) base.scope, false);
		}
		else {
			scope = new ComponentScopeThis(this);
		}

		initProperties();

		StaticStruct ss = componentPage.getStaticStruct(); // this method get overwritten by the compiled componentpage
		if (!ss.isInit() || indexBase > ss.index()) {
			synchronized (ss) {
				// invoke static constructor
				boolean baseChanged = false;
				if (!ss.isInit() || (baseChanged = (indexBase > ss.index()))) {

					Map<String, Boolean> map = statConstr.get();
					String id = "" + componentPage.getHash();
					if (!Caster.toBooleanValue(map.get(id), false)) {
						map.put(id, Boolean.TRUE);

						// this needs to happen before the call
						try {
							if (baseChanged && !ss.isEmpty()) ss.clear();
							componentPage.staticConstructor(pageContext, this);
						}
						catch (NoSuchMethodError nsme) {
							checkJavax(componentPage, nsme);
						}
						catch (Throwable t) {
							ss.setInit(false);
							ExceptionUtil.rethrowIfNecessary(t);
							throw Caster.toPageException(t);
						}
						ss.setInit(true);
						map.remove(id);
					}
				}
			}
		}
	}

	private static void checkJavax(CIPage page, NoSuchMethodError nsme) throws ApplicationException {

		if (PageSourceImpl.LOAD_ARCHIVE == page.getLoadType() && nsme.getMessage().indexOf("javax/servlet") != -1) {

			ApplicationException ae = new ApplicationException("Incompatible Lucee Archive Error. The archive [" + page.getPageSource().getMapping().getStrArchive()
					+ "] was compiled with Lucee 6 or earlier which uses javax.servlet packages. "
					+ "Lucee has migrated to the Jakarta EE standard and uses jakarta.servlet packages instead. "
					+ "You need to recompile this archive with Lucee 7 to resolve this compatibility issue. "
					+ "Any tags in this archive referencing javax.* packages will need to be updated to use jakarta.* equivalents.");
			ExceptionUtil.initCauseEL(ae, nsme);
			throw ae;
		}
		throw nsme;
	}

	/**
	 * adds the default functions (functions with an implementation) of the implemented interfaces to
	 * this component, in case the component or one of its super components does not define a function
	 * with that name (LDEV-1835). The function of the component wins over the one of a super component,
	 * which wins over the one of an interface.
	 */
	public void registerDefaultFunctions(PageContext pc) throws PageException {
		if (absFin == null || !absFin.hasAbstractUDFs()) return;

		for (Entry<Key, AbstractFinal.UDFB> entry: absFin.getAbstractUDFBs().entrySet()) {
			UDF iUdf = entry.getValue().udf;
			if (iUdf.getModifier() != ComponentUtil.MODIFIER_DEFAULT) continue;

			Key key = entry.getKey();
			UDF existing = _udfs.get(key);
			if (existing != null) {
				// a function inherited from an other default function is replaced by the default function of a more specific interface
				if (existing.getModifier() != ComponentUtil.MODIFIER_DEFAULT || StringUtil.emptyIfNull(existing.getSource()).equals(iUdf.getSource())) continue;
			}
			else {
				List<String> ambiguous = absFin.getAmbiguousDefault(key);
				if (ambiguous != null) {
					// an abstract component does not have to decide
					if (getModifier() == MODIFIER_ABSTRACT) continue;
					throw new ApplicationException("component [" + _getPageSource().getDisplayPath() + "] inherits the default function [" + iUdf.getFunctionName()
							+ "] from more than one interface [" + ListUtil.toList(ambiguous, ", ") + "], the component has to define the function itself");
				}
			}
			registerUDF(key, iUdf instanceof UDFImpl ? ((UDFImpl) iUdf).duplicate(this) : iUdf);
		}
	}

	public void checkInterface(PageContext pc, ComponentPageImpl componentPage) throws PageException {
		// default functions of interfaces (LDEV-1835), usually already done before the component body is executed
		registerDefaultFunctions(pc);

		/*
		 * print.e("xxxxxxxxxxxxxxxxxxxxxxxxxxxxx "+ComponentUtil.toModifier(getModifier(),
		 * "none")+" xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx");
		 * print.e(componentPage.getPageSource().getDisplayPath());
		 * print.e(getModifier()==MODIFIER_ABSTRACT); if(_abstract!=null){
		 * //print.e(_abstract.lastUpdate()); //print.e(componentPage.lastCheck());
		 * //print.e(_abstract.lastUpdate()<=componentPage.lastCheck()); print.e(_abstract.getInterfaces());
		 * print.e("has-udfs:"+_abstract.hasAbstractUDFs()); }
		 */

		// no records == nothing to do
		if (absFin == null || !absFin.hasUDFs()) return;

		// if(getModifier()==MODIFIER_ABSTRACT || _abstract==null || !_abstract.hasAbstractUDFs()) return;
		// // MUST add again cache, but also check change in all
		// udfs from abstract cfc || _abstract.lastUpdate()<=componentPage.lastCheck()

		// ABSTRACT: check if the component define all functions defined in interfaces and abstract
		// components
		if (getModifier() != MODIFIER_ABSTRACT && absFin.hasAbstractUDFs()) {
			Map<Key, AbstractFinal.UDFB> udfs = absFin.getAbstractUDFBs();
			// print.e(udfs);
			Iterator<Entry<Key, AbstractFinal.UDFB>> it = udfs.entrySet().iterator();
			Entry<Key, AbstractFinal.UDFB> entry;
			UDF iUdf, cUdf;
			UDFB udfb;
			while (it.hasNext()) {
				entry = it.next();
				udfb = entry.getValue();
				udfb.used = true;
				iUdf = udfb.udf;
				cUdf = _udfs.get(entry.getKey());
				checkFunction(pc, componentPage, iUdf, cUdf);
			}
		}

		// FINAL: does a function overwrite a final method
		if (absFin.hasFinalUDFs()) {
			Map<Key, UDF> udfs = absFin.getFinalUDFs();
			Iterator<Entry<Key, UDF>> it = udfs.entrySet().iterator();
			Entry<Key, UDF> entry;
			UDF iUdf, cUdf;
			while (it.hasNext()) {
				entry = it.next();
				iUdf = entry.getValue();
				cUdf = _udfs.get(entry.getKey());

				// if this is not the same, it was overwritten
				if (iUdf != cUdf) throw new ApplicationException("the function [" + entry.getKey() + "] from component [" + cUdf.getSource()
						+ "] tries to override a final method with the same name from component [" + iUdf.getSource() + "]");
			}
		}

		// MUST componentPage.ckecked();
	}

	private void checkFunction(PageContext pc, ComponentPageImpl componentPage, UDF iUdf, UDF cUdf) throws ApplicationException {
		FunctionArgument[] iFA, cFA;

		// UDF does not exist
		if (cUdf == null) {
			throw new ApplicationException("component [" + componentPage.getComponentName() + "] does not implement the function [" + iUdf.toString().toLowerCase() + "] of the "
					+ ("abstract component/interface") + " [" + iUdf.getSource() + "]");
		}

		iFA = iUdf.getFunctionArguments();
		cFA = cUdf.getFunctionArguments();
		// access
		if (cUdf.getAccess() > Component.ACCESS_PUBLIC) {
			throw new ApplicationException(_getErrorMessage(cUdf, iUdf), "access [" + ComponentUtil.toStringAccess(cUdf.getAccess()) + "] has to be at least [public]");
		}

		// return type, the implementation may return a more specific type than the interface/abstract function (covariance, LDEV-1812)
		if (iUdf.getReturnType() != cUdf.getReturnType() || (iUdf.getReturnType() == CFTypes.TYPE_UNKNOW && !iUdf.getReturnTypeAsString().equalsIgnoreCase(cUdf.getReturnTypeAsString()))) {
			if (!isCovariantReturnType(pc, iUdf, cUdf)) {
				throw new ApplicationException(_getErrorMessage(cUdf, iUdf), "return type [" + cUdf.getReturnTypeAsString() + "] does not match the " + ("abstract component/interface")
						+ " function return type [" + iUdf.getReturnTypeAsString() + "]");
			}
		}

		// arguments
		// the implementation may declare more arguments than the interface/abstract function as long as the additional ones are optional (LDEV-170)
		if (cFA.length < iFA.length) {
			throw new ApplicationException(_getErrorMessage(cUdf, iUdf), "not the same argument count");
		}
		for (int i = iFA.length; i < cFA.length; i++) {
			if (cFA[i].isRequired()) {
				throw new ApplicationException(_getErrorMessage(cUdf, iUdf), "additional argument [" + cFA[i].getName() + "] has to be optional");
			}
		}

		for (int i = 0; i < iFA.length; i++) {
			// type
			if (iFA[i].getType() != cFA[i].getType()) {
				throw new ApplicationException(_getErrorMessage(cUdf, iUdf), "argument type [" + cFA[i].getTypeAsString() + "] does not match the "
						+ ("abstract component/interface") + " function argument type [" + iFA[i].getTypeAsString() + "]");
			}
			// none base types
			if (iFA[i].getType() == CFTypes.TYPE_UNKNOW && !iFA[i].getTypeAsString().equalsIgnoreCase(cFA[i].getTypeAsString())) {
				throw new ApplicationException(_getErrorMessage(cUdf, iUdf), "argument type [" + cFA[i].getTypeAsString() + "] does not match the "
						+ ("abstract component/interface") + " function argument type [" + iFA[i].getTypeAsString() + "]");
			}
			// name
			if (!iFA[i].getName().equalsIgnoreCase(cFA[i].getName())) {
				throw new ApplicationException(_getErrorMessage(cUdf, iUdf),
						"argument name [" + cFA[i].getName() + "] does not match the " + ("abstract component/interface") + " function argument name [" + iFA[i].getName() + "]");
			}
			// required
			if (iFA[i].isRequired() != cFA[i].isRequired()) {
				throw new ApplicationException(_getErrorMessage(cUdf, iUdf), "argument [" + cFA[i].getName() + "] should " + (iFA[i].isRequired() ? "" : "not ") + "be required");
			}
		}
	}

	/**
	 * is the return type of the implementing function a component/interface that is the return type of
	 * the interface/abstract function, or extends/implements it
	 */
	private static boolean isCovariantReturnType(PageContext pc, UDF iUdf, UDF cUdf) {
		// only component/interface types can be narrowed
		if (iUdf.getReturnType() != CFTypes.TYPE_UNKNOW || cUdf.getReturnType() != CFTypes.TYPE_UNKNOW) return false;
		String iType = iUdf.getReturnTypeAsString();
		String cType = cUdf.getReturnTypeAsString();
		if (StringUtil.isEmpty(iType, true) || StringUtil.isEmpty(cType, true)) return false;
		try {
			PageSource iPS = iUdf.getPageSource();
			PageSource cPS = cUdf.getPageSource();
			Page iPage = ComponentLoader.searchPage(pc, iPS, iType.trim(), null, null, false, false);
			Page cPage = ComponentLoader.searchPage(pc, cPS, cType.trim(), null, null, false, false);
			if (iPage == null || cPage == null) return false;

			String iName = iPage.getPageSource().getComponentName();
			if (iName.equalsIgnoreCase(cPage.getPageSource().getComponentName())) return true;

			if (cPage instanceof InterfacePage) return ComponentLoader.searchInterface(pc, cPS, cType.trim(), false, false).instanceOf(iName);
			return ComponentLoader.searchComponent(pc, cPS, cType.trim(), null, null, false, false, false).instanceOf(iName);
		}
		catch (Exception e) {
			// the type can not be resolved, so it is not compatible
			ExceptionUtil.rethrowIfNecessary(e);
			return false;
		}
	}

	private String _getErrorMessage(UDF cUdf, UDF iUdf) {
		return "function [" + cUdf.toString().toLowerCase() + "] of component " + "[" + pageSource.getDisplayPath() + "]" + " does not match the function declaration ["
				+ iUdf.toString().toLowerCase() + "] of the " + ("abstract component/interface") + " " + "[" + iUdf.getSource() + "]";
	}

	private static void setTop(ComponentImpl top, ComponentImpl trg) {
		while (trg != null) {
			trg.top = top;
			trg = trg.base;
		}
	}

	Object _call(PageContext pc, Collection.Key key, Struct namedArgs, Object[] args, boolean superAccess) throws PageException {

		Member member = getMember(pc, key, false, superAccess);

		if (member instanceof UDF) {
			return _call(pc, key, (UDF) member, namedArgs, args);
		}
		return onMissingMethod(pc, -1, member, key.getString(), args, namedArgs, superAccess);
	}

	Object _call(PageContext pc, int access, Collection.Key key, Struct namedArgs, Object[] args, boolean superAccess) throws PageException {
		Member member = getMember(access, key, false, superAccess);
		if (member instanceof UDF) {
			return _call(pc, key, (UDF) member, namedArgs, args);
		}
		return onMissingMethod(pc, access, member, key.getString(), args, namedArgs, superAccess);
	}

	private static final Collection.Key MISSING_METHOD_NAME = KeyImpl.getInstance("missingMethodName");
	private static final Collection.Key MISSING_METHOD_ARGS = KeyImpl.getInstance("missingMethodArguments");

	public Object onMissingMethod(PageContext pc, int access, Member member, String name, Object _args[], Struct _namedArgs, boolean superAccess) throws PageException {
		Member ommm = access == -1 ? getMember(pc, KeyConstants._onmissingmethod, false, superAccess) : getMember(access, KeyConstants._onmissingmethod, false, superAccess);
		if (ommm instanceof UDF) {
			Argument args = new ArgumentImpl();
			if (_args != null) {
				for (int i = 0; i < _args.length; i++) {
					args.setEL(ArgumentIntKey.init(i + 1), _args[i]);
				}
			}
			else if (_namedArgs != null) {
				UDFUtil.argumentCollection(_namedArgs, new FunctionArgument[] {});

				Iterator<Entry<Key, Object>> it = _namedArgs.entryIterator();
				Entry<Key, Object> e;
				while (it.hasNext()) {
					e = it.next();
					args.setEL(e.getKey(), e.getValue());
				}

			}

			// LDEV-3605 no arguments declared: pass them by name like ACF (missingMethodName,
			// missingMethodArguments), arguments[1] / arguments[2] still work
			if (((UDF) ommm).getFunctionArguments().length == 0) {
				Struct newNamedArgs = new StructImpl(Struct.TYPE_LINKED);
				newNamedArgs.setEL(MISSING_METHOD_NAME, name);
				newNamedArgs.setEL(MISSING_METHOD_ARGS, args);
				return _call(pc, KeyConstants._onmissingmethod, (UDF) ommm, newNamedArgs, null);
			}
			Object[] newArgs = new Object[] { name, args };

			return _call(pc, KeyConstants._onmissingmethod, (UDF) ommm, null, newArgs);
		}

		// getClass
		if (KeyConstants._getClass.equals(name)) {
			return Reflector.componentToClass(pc, this).getClass();
		}

		// When calling via super, use public access for error message since super calls should access
		// inherited methods
		int errorAccess = superAccess ? ACCESS_PUBLIC : access;
		if (member == null) throw ComponentUtil.notFunction(this, KeyImpl.init(name), null, errorAccess);
		throw ComponentUtil.notFunction(this, KeyImpl.init(name), member.getValue(), errorAccess);
	}

	Object _call(PageContext pc, Collection.Key calledName, UDF udf, Struct namedArgs, Object[] args) throws PageException {

		// LDEV-6236 accessor bypass — skip full UDF dispatch for generated getters/setters.
		// Guard both args paths: setter named-arg dispatch via UDFUtil.argumentCollection NPEs on null values.
		if (!((PageContextImpl) pc).hasDebugOptions(ConfigPro.DEBUG_TEMPLATE) && udf instanceof UDFGSProperty) {
			UDFGSProperty gs = (UDFGSProperty) udf;
			if (args != null) return gs._call(pc, this, args);
			if (namedArgs != null) return gs._callWithNamedValues(pc, this, namedArgs);
			// both null — fall through to the slow path which has its own arg handling
		}

		Object rtn = null;
		Variables parent = null;

		// INFO duplicate code is for faster execution -> less contions

		// debug yes
		if (((PageContextImpl) pc).hasDebugOptions(ConfigPro.DEBUG_TEMPLATE)) {
			DebugEntryTemplate debugEntry = pc.getDebugger().getEntry(pc, pageSource, udf.getFunctionName());// new DebugEntry(src,udf.getFunctionName());
			long currTime = pc.getExecutionTime();
			long time = System.nanoTime();

			// sync yes
			if (top.properties._synchronized) {
				synchronized (this) {
					try {
						parent = beforeCall(pc);
						if (args != null) rtn = udf.call(pc, calledName, args, true);
						else rtn = udf.callWithNamedValues(pc, calledName, namedArgs, true);
					}
					catch (ExpressionException ee) {
						ExceptionUtil.addContext(ee, udf);
						ExceptionUtil.addContext(ee, this);
						throw ee;
					}
					finally {
						if (parent != null) pc.setVariablesScope(parent);
						long diff = ((System.nanoTime() - time) - (pc.getExecutionTime() - currTime));
						pc.setExecutionTime(pc.getExecutionTime() + diff);
						debugEntry.updateExeTime(diff);
					}
				}
			}

			// sync no
			else {
				try {
					parent = beforeCall(pc);
					if (args != null) rtn = udf.call(pc, calledName, args, true);
					else rtn = udf.callWithNamedValues(pc, calledName, namedArgs, true);
				}
				catch (ExpressionException ee) {
					ExceptionUtil.addContext(ee, udf);
					ExceptionUtil.addContext(ee, this);
					throw ee;
				}
				finally {
					if (parent != null) pc.setVariablesScope(parent);
					long diff = ((System.nanoTime() - time) - (pc.getExecutionTime() - currTime));
					pc.setExecutionTime(pc.getExecutionTime() + diff);
					debugEntry.updateExeTime(diff);
				}
			}

		}

		// debug no
		else {

			// sync yes
			if (top.properties._synchronized) {
				synchronized (this) {
					try {
						parent = beforeCall(pc);
						if (args != null) rtn = udf.call(pc, calledName, args, true);
						else rtn = udf.callWithNamedValues(pc, calledName, namedArgs, true);
					}
					catch (ExpressionException ee) {
						ExceptionUtil.addContext(ee, udf);
						ExceptionUtil.addContext(ee, this);
						throw ee;
					}
					finally {
						if (parent != null) pc.setVariablesScope(parent);
					}
				}
			}

			// sync no 385|263
			else {
				try {
					parent = beforeCall(pc);
					if (args != null) rtn = udf.call(pc, calledName, args, true);
					else rtn = udf.callWithNamedValues(pc, calledName, namedArgs, true);
				}
				catch (ExpressionException ee) {
					ExceptionUtil.addContext(ee, udf);
					ExceptionUtil.addContext(ee, this);
					throw ee;
				}
				finally {
					if (parent != null) pc.setVariablesScope(parent);
				}
			}
		}
		return rtn;
	}

	@Override
	public Variables beforeStaticConstructor(PageContext pc) {
		return StaticScope.beforeStaticConstructor(pc, this, _static);
	}

	@Override
	public void afterStaticConstructor(PageContext pc, Variables parent) {
		StaticScope.afterStaticConstructor(pc, this, parent);
	}

	/**
	 * will be called before executing method or constructor
	 * 
	 * @param pc
	 * @return the old scope map
	 */
	public Variables beforeCall(PageContext pc) {
		Variables parent = pc.variablesScope();
		if (parent != scope) {
			pc.setVariablesScope(scope);
			return parent;
		}
		return null;
	}

	/**
	 * will be called after invoking constructor, only invoked by constructor (component body execution)
	 * 
	 * @param pc
	 * @param parent
	 * @throws ApplicationException
	 */
	public void afterConstructor(PageContext pc, Variables parent) throws ApplicationException {
		if (parent != null) pc.setVariablesScope(parent);
		this.afterConstructor = true;
	}

	/**
	 * this function may be called by generated code inside a ra file
	 * 
	 * @deprecated replaced with <code>afterConstructor(PageContext pc, Variables parent)</code>
	 * @param pc
	 * @param parent
	 * @throws ApplicationException
	 */
	@Deprecated
	public void afterCall(PageContext pc, Variables parent) throws ApplicationException {
		afterConstructor(pc, parent);
	}

	/**
	 * sets the callpath
	 * 
	 * @param callPath / public void setCallPath(String callPath) { properties.callPath=callPath; }
	 */

	/**
	 * rerturn the size
	 * 
	 * @param access
	 * @return size
	 */
	@Override
	public int size(int access) {
		return keys(access).length;
	}

	/**
	 * list of keys
	 * 
	 * @param access
	 * @return key set
	 */
	@Override
	public Set<Key> keySet(int access) {

		Set<Key> set = new LinkedHashSet<Key>();
		Map.Entry<Key, Member> entry;
		Iterator<Entry<Key, Member>> it = _data.entrySet().iterator();
		while (it.hasNext()) {
			entry = it.next();
			if (entry.getValue().getAccess() <= access) set.add(entry.getKey());
		}
		return set;
	}

	/*
	 * protected Set<Key> udfKeySet(int access) { Set<Key> set=new HashSet<Key>(); Member m;
	 * Map.Entry<Key, UDF> entry; Iterator<Entry<Key, UDF>> it = _udfs.entrySet().iterator();
	 * while(it.hasNext()) { entry= it.next(); m=entry.getValue();
	 * if(m.getAccess()<=access)set.add(entry.getKey()); } return set; }
	 */

	protected java.util.List<Member> getMembers(int access) {
		java.util.List<Member> members = new ArrayList<Member>();
		Member e;
		Iterator<Entry<Key, Member>> it = _data.entrySet().iterator();
		while (it.hasNext()) {
			e = it.next().getValue();
			if (e.getAccess() <= access) members.add(e);
		}
		return members;
	}

	@Override
	public Iterator<Collection.Key> keyIterator(int access) {
		return keySet(access).iterator();
	}

	@Override
	public Iterator<String> keysAsStringIterator(int access) {
		return new StringIterator(keys(access));
	}

	@Override
	public Iterator<Entry<Key, Object>> entryIterator(int access) {
		if (isRestEnabled != null && isRestEnabled.booleanValue()) {
			return new ComponentEntryIterator(this, keysPreservingOrder(access), access);
		}
		return new ComponentEntryIterator(this, keys(access), access);
	}

	private Collection.Key[] keysPreservingOrder(int access) {
		if (_udfs.isEmpty() && _data.isEmpty()) {
			return new Collection.Key[0];
		}

		List<Key> orderedKeys = new ArrayList<Key>(_udfs.size() + _data.size());

		for (Entry<Key, UDF> entry: _udfs.entrySet()) {
			if (entry.getValue().getAccess() <= access) {
				orderedKeys.add(entry.getKey());
			}
		}
		for (Entry<Key, Member> entry: _data.entrySet()) {
			Member member = entry.getValue();
			if (member.getAccess() <= access && !(member instanceof UDF)) {
				orderedKeys.add(entry.getKey());
			}
		}

		return orderedKeys.toArray(new Collection.Key[orderedKeys.size()]);
	}

	@Override
	public Iterator<Object> valueIterator(int access) {
		return new ComponentValueIterator(this, keys(access), access);
	}

	@Override
	public Iterator<Object> valueIterator() {
		return valueIterator(getAccess(ThreadLocalPageContext.get()));
	}

	@Override
	public Iterator<Object> valueIterator(PageContext pc) {
		return valueIterator(getAccess(pc));
	}

	@Override
	public java.util.Iterator<?> getIterator() {
		PageContext pc = ThreadLocalPageContext.get();
		// do we have functions _hasNext,_next,_reset
		if (getMember(pc, KeyConstants.__hasNext, false, false) != null && getMember(pc, KeyConstants.__next, false, false) != null) return new ComponentIterator(this);

		return keysAsStringIterator();

	}

	@Override
	public Collection.Key[] keys(int access) {
		Set<Key> set = keySet(access);
		return set.toArray(new Collection.Key[set.size()]);
	}

	@Override
	public void clear() {
		_data.clear();
		_udfs.clear();
	}

	@Override
	public Member getMember(int access, Collection.Key key, boolean dataMember, boolean superAccess) {
		// check super
		if (dataMember && access == ACCESS_PRIVATE && key.equalsIgnoreCase(KeyConstants._super)) {
			Component ac = ComponentUtil.getCurrentComponent(ThreadLocalPageContext.get(), this);
			return SuperComponent.superMember((ComponentImpl) ac.getBaseComponent());
			// return SuperComponent . superMember(base);
		}
		if (superAccess) {
			return _udfs.get(key);
		}
		// check data
		Member member = _data.get(key);
		if (member != null) {
			if (member.getAccess() <= access) return member;
			return null;
		}

		// static
		member = staticScope().getMember(null, key, null);
		if (member != null) {
			if (member.getAccess() <= access) return member;
			return null;
		}
		return null;
	}

	/**
	 * get entry matching key
	 * 
	 * @param pc
	 * @param key
	 * @param dataMember
	 * @param superAccess
	 * @return matching entry if exists otherwise null
	 */
	protected Member getMember(PageContext pc, Collection.Key key, boolean dataMember, boolean superAccess) {
		// check super
		if (dataMember && key.equalsIgnoreCase(KeyConstants._super) && isPrivate(pc)) {
			Component ac = ComponentUtil.getCurrentComponent(pc, this);
			return SuperComponent.superMember((ComponentImpl) ac.getBaseComponent());
		}
		if (superAccess) {
			return _udfs.get(key);
		}
		// check data
		Member member = _data.get(key);
		if (member != null && isAccessible(pc, member)) return member;

		// static
		member = staticScope().getMember(pc, key, null);
		if (member != null) return member;

		return null;
	}

	boolean isAccessible(PageContext pc, Member member) {
		int access = member.getAccess();
		if (access <= ACCESS_PUBLIC) return true;
		else if (access == ACCESS_PRIVATE && isPrivate(pc)) return true;
		else if (access == ACCESS_PACKAGE && isPackage(pc)) return true;
		return false;
	}

	boolean isAccessible(PageContext pc, int access) {
		if (access <= ACCESS_PUBLIC) return true;
		else if (access == ACCESS_PRIVATE && isPrivate(pc)) return true;
		else if (access == ACCESS_PACKAGE && isPackage(pc)) return true;
		return false;
	}

	/**
	 * @param pc
	 * @return returns if is private
	 */
	private boolean isPrivate(PageContext pc) {
		pc = ThreadLocalPageContext.get(pc);
		if (pc == null) return true;
		Component ac = pc.getActiveComponent();
		return (ac != null && (ac == this || ((ComponentImpl) ac).top.pageSource.equals(this.top.pageSource)));
	}

	/**
	 * like isPrivate, but code of another component defined in the same file (parent/sub component)
	 * does not count as private, so implicit accessors are invoked
	 * 
	 * @param pc
	 * @return returns if is private for implicit accessors
	 */
	private boolean isPrivateForAccessor(PageContext pc) {
		if (!isPrivate(pc)) return false;
		pc = ThreadLocalPageContext.get(pc);
		if (pc == null) return true;
		Component ac = pc.getActiveComponent();
		if (ac == null || ac == this) return true;
		String acSub = ((ComponentImpl) ac).top.properties.subName;
		String mySub = this.top.properties.subName;
		if (StringUtil.isEmpty(acSub)) return StringUtil.isEmpty(mySub);
		return acSub.equalsIgnoreCase(mySub);
	}

	/**
	 * @param pc
	 * @return returns if is package
	 */
	private boolean isPackage(PageContext pc) {
		pc = ThreadLocalPageContext.get(pc);
		if (pc == null) return true;
		Component ac = pc.getActiveComponent();
		if (ac != null) {
			if (ac == this) return true;
			ComponentImpl aci = ((ComponentImpl) ac);
			if (aci.top.pageSource.equals(this.top.pageSource)) return true;

			int index;
			String other = aci.top.getAbsName();
			index = other.lastIndexOf('.');
			if (index == -1) other = "";
			else other = other.substring(0, index);

			String my = this.top.getAbsName();
			index = my.lastIndexOf('.');
			if (index == -1) my = "";
			else my = my.substring(0, index);

			return my.equalsIgnoreCase(other);
		}
		return false;
	}

	/**
	 * return the access of a member
	 * 
	 * @param key
	 * @return returns the access (Component.ACCESS_REMOTE, ACCESS_PUBLIC,
	 *         ACCESS_PACKAGE,Component.ACCESS_PRIVATE)
	 */
	private int getAccess(Collection.Key key) {
		Member member = getMember(ACCESS_PRIVATE, key, false, false);
		if (member == null) return Component.ACCESS_PRIVATE;
		return member.getAccess();
	}

	/**
	 * returns current access to this component
	 * 
	 * @param pc
	 * @return access
	 */
	int getAccess(PageContext pc) {
		if (pc == null) return ACCESS_PUBLIC;

		if (isPrivate(pc)) return ACCESS_PRIVATE;
		if (isPackage(pc)) return ACCESS_PACKAGE;
		return ACCESS_PUBLIC;
	}

	@Override
	public DumpData toDumpData(PageContext pageContext, int maxlevel, DumpProperties dp) {
		return toDumpData(pageContext, maxlevel, dp, getAccess(pageContext));
	}

	@Override
	public DumpData toDumpData(PageContext pageContext, int maxlevel, DumpProperties dp, int access) {

		if (pageContext != null) {
			Member member = getMember(pageContext, KeyConstants.__toDumpData, true, false);
			if (member instanceof UDF) {
				UDF udf = (UDF) member;
				if (udf.getFunctionArguments().length == 0) {
					try {
						return DumpUtil.toDumpData(_call(pageContext, KeyConstants.__toDumpData, udf, null, new Object[0]), pageContext, maxlevel, dp);
					}
					catch (PageException e) {}
				}
			}
		}

		DumpTable table = new DumpTable("component", "#48d8d8", "#68dfdf", "#000000");
		table.setTitle(("Component") + " " + getCallPath() + (top.properties.inline ? "" : " " + StringUtil.escapeHTML(top.properties.dspName)));
		table.setComment("Only the functions and data members that are accessible from your location are displayed");

		// Extends
		if (!StringUtil.isEmpty(top.properties.extend, true)) table.appendRow(1, new SimpleDumpData("Extends"), new SimpleDumpData(top.properties.extend));

		// Interfaces
		if (!StringUtil.isEmpty(top.properties.implement, true)) table.appendRow(1, new SimpleDumpData("Implements"), new SimpleDumpData(top.properties.implement));

		if (top.properties.modifier != Member.MODIFIER_NONE)
			table.appendRow(1, new SimpleDumpData("Modifier"), new SimpleDumpData(ComponentUtil.toModifier(top.properties.modifier, "")));
		if (!StringUtil.isEmpty(top.properties.hint, true)) table.appendRow(1, new SimpleDumpData("Hint"), new SimpleDumpData(top.properties.hint));

		// this
		DumpTable thisScope = thisScope(top, pageContext, maxlevel, dp, access);
		if (!thisScope.isEmpty()) table.appendRow(1, new SimpleDumpData("this"), thisScope);

		// static
		DumpTable staticScope = _static._toDumpData(top, pageContext, maxlevel, dp, getAccess(pageContext));
		if (!staticScope.isEmpty()) table.appendRow(1, new SimpleDumpData("static"), staticScope);

		return table;
	}

	static DumpTable thisScope(ComponentImpl ci, PageContext pc, int maxlevel, DumpProperties dp, int access) {

		DumpTable table = new DumpTable("#ffffff", "#cccccc", "#000000");
		DumpTable[] accesses = new DumpTable[4];

		accesses[Component.ACCESS_REMOTE] = new DumpTable("#ccffcc", "#ffffff", "#000000");
		accesses[Component.ACCESS_REMOTE].setTitle("remote");
		accesses[Component.ACCESS_PUBLIC] = new DumpTable("#ffcc99", "#ffffcc", "#000000");
		accesses[Component.ACCESS_PUBLIC].setTitle("public");
		accesses[Component.ACCESS_PACKAGE] = new DumpTable("#ff9966", "#ffcc99", "#000000");
		accesses[Component.ACCESS_PACKAGE].setTitle("package");
		accesses[Component.ACCESS_PRIVATE] = new DumpTable("#ff6633", "#ff9966", "#000000");
		accesses[Component.ACCESS_PRIVATE].setTitle("private");

		maxlevel--;
		ComponentSpecificAccess cw = new ComponentSpecificAccess(Component.ACCESS_PRIVATE, ci);
		Collection.Key[] keys = cw.keys();

		List<DumpRow>[] drAccess = new List[4];
		for (int i = 0; i < drAccess.length; i++)
			drAccess[i] = new ArrayList(); // ACCESS_REMOTE=0, ACCESS_PUBLIC=1, ACCESS_PACKAGE=2, ACCESS_PRIVATE=3

		Collection.Key key;
		for (int i = 0; i < keys.length; i++) {
			key = keys[i];
			List<DumpRow> box = drAccess[ci.getAccess(key)];
			Object o = cw.get(key, null);
			if (o == ci) o = "[this]";
			if (DumpUtil.keyValid(dp, maxlevel, key)) {
				String memberName = (o instanceof UDF) ? ((UDF) o).getFunctionName() : key.getString();
				box.add(new DumpRow(1, new SimpleDumpData(memberName), DumpUtil.toDumpData(o, pc, maxlevel, dp)));
			}
		}

		List<DumpRow> dumpRows;
		for (int i = 0; i < drAccess.length; i++) {

			dumpRows = drAccess[i];
			if (!dumpRows.isEmpty()) {

				Collections.sort(dumpRows, new Comparator<DumpRow>() {
					@Override
					public int compare(DumpRow o1, DumpRow o2) {
						DumpData[] rowItems1 = o1.getItems();
						DumpData[] rowItems2 = o2.getItems();

						if (rowItems1.length >= 0 && rowItems2.length > 0 && rowItems1[0] instanceof SimpleDumpData && rowItems2[0] instanceof SimpleDumpData)
							return String.CASE_INSENSITIVE_ORDER.compare(rowItems1[0].toString(), rowItems2[0].toString());

						return 0;
					}
				});

				DumpTable dtAccess = accesses[i];
				dtAccess.setWidth("100%");
				for (DumpRow dr: dumpRows)
					dtAccess.appendRow(dr);

				table.appendRow(0, dtAccess);
			}
		}

		// properties
		if (ci.top.properties.persistent || ci.top.properties.accessors) {
			Property[] properties = ci.getProperties(false, true, false, false);

			DumpTable prop = new DumpTable("#99cc99", "#ccffcc", "#000000");
			prop.setTitle("Properties");
			prop.setWidth("100%");

			Property p;
			Object child;
			for (int i = 0; i < properties.length; i++) {
				p = properties[i];
				child = ci.scope.get(KeyImpl.init(p.getName()), null);
				DumpData dd;
				if (child instanceof Component) {
					DumpTable t = new DumpTable("component", "#99cc99", "#ffffff", "#000000");
					t.appendRow(1, new SimpleDumpData("Component"), new SimpleDumpData(((Component) child).getCallName()));
					dd = t;
				}
				else {
					dd = DumpUtil.toDumpData(child, pc, maxlevel - 1, dp);
				}

				prop.appendRow(1, new SimpleDumpData(p.getName()), dd);
			}

			if (access >= ACCESS_PUBLIC && !prop.isEmpty()) {
				table.appendRow(0, prop);
			}
		}

		return table;
	}

	/**
	 * creates a new instance (including constructor call) of the component this component was called
	 * on, in case of inheritance that is the top most component and not necessarily the one this
	 * instance is part of. Used for "new self()".
	 */
	public ComponentImpl newInstanceOfCalledComponent(PageContext pc) throws PageException {
		ComponentImpl t = top;
		String callPath = t.properties.callPath;
		String sub = t.properties.subName;
		if (!StringUtil.isEmpty(sub) && callPath != null && callPath.endsWith("$" + sub)) callPath = callPath.substring(0, callPath.length() - sub.length() - 1);
		return ComponentLoader.loadComponent(pc, t.cp, callPath, t.properties.realPath, false, false, true, true);
	}

	/**
	 * @return return call path
	 */
	protected String getCallPath() {
		if (top.properties.inline) return "(inline)";
		if (StringUtil.isEmpty(top.properties.callPath)) return getName();
		try {
			return "(" + ListUtil.arrayToList(ListUtil.listToArrayTrim(top.properties.callPath.replace('/', '.').replace('\\', '.'), "."), ".") + ")";
		}
		catch (PageException e) {
			return top.properties.callPath;
		}
	}

	@Override
	public String getDisplayName() {
		return top.properties.dspName;
	}

	public String getSubName() {
		return top.properties.subName;
	}

	@Override
	public String getExtends() {
		return top.properties.extend;
	}

	@Override
	public int getModifier() {
		return properties.modifier;
	}

	@Override
	public String getBaseAbsName() {
		return top.base.pageSource.getComponentName();
	}

	@Override
	public boolean isBasePeristent() {
		return top.base != null && top.base.properties.persistent;
	}

	@Override
	public String getHint() {
		return top.properties.hint;
	}

	@Override
	public String getWSDLFile() {
		return top.properties.getWsdlFile();
	}

	public boolean getInline() {
		return top.properties.inline;
	}

	/**
	 * Returns the initialization method Key specified by the initmethod component attribute.
	 * This allows components to specify a custom initialization method instead of the default "init()".
	 *
	 * @return the Key for the method to call during initialization (defaults to KeyConstants._init)
	 * @since Lucee 7.0
	 */
	public Key getInitKey() {
		return properties.initKey;
	}

	@Override
	public String getName() {
		if (top.properties.callPath == null) return "";
		return ListUtil.last(top.properties.callPath, "./", true);
	}

	public String _getName() { // MUST nicht so toll
		if (properties.callPath == null) return "";
		return ListUtil.last(properties.callPath, "./", true);
	}

	public PageSource _getPageSource() {
		return pageSource;
	}

	public ComponentPageImpl _getComponentPageImpl() {
		return cp;
	}

	public ImportDefintion[] _getImportDefintions() {
		return importDefintions;
	}

	public ImportDefintion[] getImportDefintions() {
		Map<String, ImportDefintion> map = new HashMap<String, ImportDefintion>();
		ComponentImpl c = this;
		do {
			ComponentUtil.add(map, c._getImportDefintions());
			c = c.base;
		}
		while (c != null);
		return map.values().toArray(new ImportDefintion[map.size()]);
	}

	@Override
	public String getCallName() {
		return top.properties.callPath;
	}

	@Override
	public String getAbsName() {
		return top.pageSource.getComponentName();
	}

	@Override
	public boolean getOutput() {
		if (top.properties.output == null) return true;
		return top.properties.output.booleanValue();
	}

	@Override
	public boolean instanceOf(String type) {

		ComponentImpl c = top;
		do {
			if (type.equalsIgnoreCase(c.properties.callPath)) return true;
			if (type.equalsIgnoreCase(c.properties.name)) return true;
			if (type.equalsIgnoreCase(c._getName())) return true;
			// sub component referenced by its short name (LDEV-6571)
			if (!c.properties.inline && !StringUtil.isEmpty(c.properties.subName) && type.equalsIgnoreCase(c.properties.subName)) return true;

			// check interfaces
			if (c.absFin != null) {
				Iterator<InterfaceImpl> it = c.absFin.getInterfaceIt();
				while (it.hasNext()) {
					if (it.next().instanceOf(type)) return true;
				}
			}
			c = c.base;
		}
		while (c != null);
		if (StringUtil.endsWithIgnoreCase(type, "component")) {
			if (type.equalsIgnoreCase("component")) return true;
			if (type.equalsIgnoreCase("web-inf.cftags.component")) return true;
			// if(type.equalsIgnoreCase("web-inf.lucee.context.component")) return true;

		}
		return false;
	}

	@Override
	public boolean equalTo(String type) {
		ComponentImpl c = top;

		if (type.equalsIgnoreCase(c.properties.callPath)) return true;
		if (type.equalsIgnoreCase(c.pageSource.getComponentName())) return true;
		if (type.equalsIgnoreCase(c._getName())) return true;

		// check interfaces
		if (c.absFin != null) {
			Iterator<InterfaceImpl> it = c.absFin.getInterfaceIt();
			while (it.hasNext()) {
				if (it.next().instanceOf(type)) return true;
			}
		}

		if (StringUtil.endsWithIgnoreCase(type, "component")) {
			if (type.equalsIgnoreCase("component")) return true;
			if (type.equalsIgnoreCase("web-inf.cftags.component")) return true;
		}
		return false;
	}

	@Override
	public boolean isValidAccess(int access) {
		return access == ACCESS_PRIVATE || access == ACCESS_PACKAGE || access == ACCESS_PUBLIC || access == ACCESS_REMOTE;
	}

	@Override
	public PageSource getPageSource() {
		return top.pageSource;
	}

	@Override
	public String castToString() throws PageException {
		return castToString(false);
	}

	@Override
	public String castToString(String defaultValue) {
		return castToString(false, defaultValue);
	}

	String castToString(boolean superAccess) throws PageException {
		// magic function
		PageContext pc = ThreadLocalPageContext.get();
		if (pc != null) {
			Member member = getMember(pc, KeyConstants.__toString, true, superAccess);
			// Object o = get(pc,"_toString",null);
			if (member instanceof UDF) {
				UDF udf = (UDF) member;
				if (udf.getReturnType() == CFTypes.TYPE_STRING && udf.getFunctionArguments().length == 0) {
					return Caster.toString(_call(pc, KeyConstants.__toString, udf, null, new Object[0]));
				}
			}
		}

		throw ExceptionUtil.addHint(new ExpressionException("Can't cast Component [" + getName() + "] to String"),
				"Add a User-Defined-Function to Component with the following pattern [_toString():String] to cast it to a String or use Built-In-Function \"serialize(Component):String\" to convert it to a serialized String");

	}

	String castToString(boolean superAccess, String defaultValue) {
		// magic function
		PageContext pc = ThreadLocalPageContext.get();
		if (pc != null) {
			Member member = getMember(pc, KeyConstants.__toString, true, superAccess);
			// Object o = get(pc,"_toString",null);
			if (member instanceof UDF) {
				UDF udf = (UDF) member;
				if (udf.getReturnType() == CFTypes.TYPE_STRING && udf.getFunctionArguments().length == 0) {
					try {
						return Caster.toString(_call(pc, KeyConstants.__toString, udf, null, new Object[0]), defaultValue);
					}
					catch (PageException e) {
						return defaultValue;
					}
				}
			}
		}
		return defaultValue;
	}

	@Override
	public boolean castToBooleanValue() throws PageException {
		return castToBooleanValue(false);
	}

	@Override
	public Boolean castToBoolean(Boolean defaultValue) {
		return castToBoolean(false, defaultValue);
	}

	boolean castToBooleanValue(boolean superAccess) throws PageException {
		// magic function
		PageContext pc = ThreadLocalPageContext.get();
		if (pc != null) {
			Member member = getMember(pc, KeyConstants.__toBoolean, true, superAccess);
			// Object o = get(pc,"_toBoolean",null);
			if (member instanceof UDF) {
				UDF udf = (UDF) member;
				if (udf.getReturnType() == CFTypes.TYPE_BOOLEAN && udf.getFunctionArguments().length == 0) {
					return Caster.toBooleanValue(_call(pc, KeyConstants.__toBoolean, udf, null, new Object[0]));
				}
			}
		}

		throw ExceptionUtil.addHint(new ExpressionException("Can't cast Component [" + getName() + "] to a boolean value"),
				"Add a User-Defined-Function to Component with the following pattern [_toBoolean():boolean] to cast it to a boolean value");
	}

	Boolean castToBoolean(boolean superAccess, Boolean defaultValue) {
		// magic function
		PageContext pc = ThreadLocalPageContext.get();
		if (pc != null) {
			Member member = getMember(pc, KeyConstants.__toBoolean, true, superAccess);
			// Object o = get(pc,"_toBoolean",null);
			if (member instanceof UDF) {
				UDF udf = (UDF) member;
				if (udf.getReturnType() == CFTypes.TYPE_BOOLEAN && udf.getFunctionArguments().length == 0) {
					try {
						return Caster.toBoolean(_call(pc, KeyConstants.__toBoolean, udf, null, new Object[0]), defaultValue);
					}
					catch (PageException e) {
						return defaultValue;
					}
				}
			}
		}
		return defaultValue;
	}

	@Override
	public double castToDoubleValue() throws PageException {
		return castToDoubleValue(false);
	}

	@Override
	public double castToDoubleValue(double defaultValue) {
		return castToDoubleValue(false, defaultValue);
	}

	double castToDoubleValue(boolean superAccess) throws PageException {
		// magic function
		PageContext pc = ThreadLocalPageContext.get();
		if (pc != null) {
			Member member = getMember(pc, KeyConstants.__toNumeric, true, superAccess);
			// Object o = get(pc,"_toNumeric",null);
			if (member instanceof UDF) {
				UDF udf = (UDF) member;
				if (udf.getReturnType() == CFTypes.TYPE_NUMERIC && udf.getFunctionArguments().length == 0) {
					return Caster.toDoubleValue(_call(pc, KeyConstants.__toNumeric, udf, null, new Object[0]));
				}
			}
		}

		throw ExceptionUtil.addHint(new ExpressionException("Can't cast Component [" + getName() + "] to a numeric value"),
				"Add a User-Defined-Function to Component with the following pattern [_toNumeric():numeric] to cast it to a numeric value");
	}

	double castToDoubleValue(boolean superAccess, double defaultValue) {
		// magic function
		PageContext pc = ThreadLocalPageContext.get();
		if (pc != null) {
			Member member = getMember(pc, KeyConstants.__toNumeric, true, superAccess);
			// Object o = get(pc,"_toNumeric",null);
			if (member instanceof UDF) {
				UDF udf = (UDF) member;
				if (udf.getReturnType() == CFTypes.TYPE_NUMERIC && udf.getFunctionArguments().length == 0) {
					try {
						return Caster.toDoubleValue(_call(pc, KeyConstants.__toNumeric, udf, null, new Object[0]), true, defaultValue);
					}
					catch (PageException e) {
						return defaultValue;
					}
				}
			}
		}
		return defaultValue;
	}

	@Override
	public DateTime castToDateTime() throws PageException {
		return castToDateTime(false);
	}

	@Override
	public DateTime castToDateTime(DateTime defaultValue) {
		return castToDateTime(false, defaultValue);
	}

	DateTime castToDateTime(boolean superAccess) throws PageException {
		// magic function
		PageContext pc = ThreadLocalPageContext.get();
		if (pc != null) {
			Member member = getMember(pc, KeyConstants.__toDateTime, true, superAccess);
			// Object o = get(pc,"_toDateTime",null);
			if (member instanceof UDF) {
				UDF udf = (UDF) member;
				if (udf.getReturnType() == CFTypes.TYPE_DATETIME && udf.getFunctionArguments().length == 0) {
					return Caster.toDate(_call(pc, KeyConstants.__toDateTime, udf, null, new Object[0]), pc.getTimeZone());
				}
			}
		}

		throw ExceptionUtil.addHint(new ExpressionException("Can't cast Component [" + getName() + "] to a date"),
				"Add a User-Defined-Function to Component with the following pattern [_toDateTime():datetime] to cast it to a date");
	}

	DateTime castToDateTime(boolean superAccess, DateTime defaultValue) {
		// magic function
		PageContext pc = ThreadLocalPageContext.get();
		if (pc != null) {
			Member member = getMember(pc, KeyConstants.__toDateTime, true, superAccess);
			// Object o = get(pc,"_toDateTime",null);
			if (member instanceof UDF) {
				UDF udf = (UDF) member;
				if (udf.getReturnType() == CFTypes.TYPE_DATETIME && udf.getFunctionArguments().length == 0) {

					try {
						return DateCaster.toDateAdvanced(_call(pc, KeyConstants.__toDateTime, udf, null, new Object[0]), DateCaster.CONVERTING_TYPE_OFFSET, pc.getTimeZone(),
								defaultValue);
					}
					catch (PageException e) {
						return defaultValue;
					}

				}
			}
		}
		return defaultValue;
	}

	@Override
	public Struct getMetaData(PageContext pc) throws PageException {
		return getMetaData(ACCESS_PRIVATE, pc, top, false);
	}

	@Override
	public Object getMetaStructItem(Collection.Key name) {
		if (top.properties.meta != null) {
			return top.properties.meta.get(name, null);
		}
		return null;
	}

	/**
	 * returns the metadata without reading from or writing to the metadata cache of the component
	 * page, used for components loaded without executing their body (pseudo-constructor), see
	 * LDEV-7149
	 */
	public Struct getMetaDataUncached(PageContext pc) throws PageException {
		return getMetaData(ACCESS_PRIVATE, pc, top, true, false);
	}

	protected static Struct getMetaData(int access, PageContext pc, ComponentImpl comp, boolean ignoreCache) throws PageException {
		return getMetaData(access, pc, comp, ignoreCache, true);
	}

	private static Struct getMetaData(int access, PageContext pc, ComponentImpl comp, boolean ignoreCache, boolean useCache) throws PageException {
		Struct existingMetaData = null;
		// Cache
		final Page page = useCache ? MetadataUtil.getPageWhenMetaDataStillValid(pc, comp, ignoreCache) : null;
		if (page != null && page.metaData != null && page.metaData.get() != null) {
			existingMetaData = page.metaData.get();
			if (existingMetaData != null) {
				Struct data = Caster.toStruct(existingMetaData.get(comp.getName() + "", null), null);
				if (data != null) return data;
			}
		}

		long creationTime = System.currentTimeMillis();
		final StructImpl sct = new StructImpl();

		// fill udfs
		metaUDFs(pc, comp, sct, access);

		// meta
		if (comp.properties.meta != null) StructUtil.copy(comp.properties.meta, sct, true);

		String hint = comp.properties.hint;
		String displayname = comp.properties.dspName;
		if (!StringUtil.isEmpty(hint)) sct.set(KeyConstants._hint, hint);
		if (!StringUtil.isEmpty(displayname)) sct.set(KeyConstants._displayname, displayname);

		sct.set(KeyConstants._persistent, comp.properties.persistent);
		sct.set(KeyConstants._hashCode, comp.hashCode());
		sct.set(KeyConstants._accessors, comp.properties.accessors);
		sct.set(KeyConstants._synchronized, comp.properties._synchronized);
		sct.set(KeyConstants._inline, comp.properties.inline);
		sct.set(KeyConstants._sub, !comp.properties.inline && !StringUtil.isEmpty(comp.properties.subName));

		if (comp.properties.output != null) sct.set(KeyConstants._output, comp.properties.output);
		if (comp.properties.modifier == MODIFIER_ABSTRACT) sct.set(KeyConstants._abstract, true);
		if (comp.properties.modifier == MODIFIER_FINAL) sct.set(KeyConstants._final, true);

		// extends
		Struct ex = null;
		if (comp.base != null) ex = getMetaData(access, pc, comp.base, true, useCache);
		if (ex != null) sct.set(KeyConstants._extends, ex);

		// implements
		if (comp.absFin != null) {
			Set<String> set = ListUtil.listToSet(comp.properties.implement, ",", true);
			if (comp.absFin.hasInterfaces()) {
				Iterator<InterfaceImpl> it = comp.absFin.getInterfaceIt();
				Struct imp = new StructImpl();
				InterfaceImpl inter;
				while (it.hasNext()) {
					inter = it.next();
					if (!set.contains(inter.getCallPath())) continue;
					imp.setEL(KeyImpl.init(inter.getCallPath()), inter.getMetaData(pc, true));
				}
				sct.set(KeyConstants._implements, imp);
			}
		}

		// PageSource
		PageSource ps = comp.pageSource;
		sct.set(KeyConstants._fullname, comp.properties.inline ? "" : comp.properties.name);
		sct.set(KeyConstants._name, comp.properties.inline ? "" : comp.properties.name);
		sct.set(KeyConstants._subname, comp.properties.inline || StringUtil.isEmpty(comp.properties.subName) ? "" : comp.properties.subName);
		sct.set(KeyConstants._path, ps.getDisplayPath());
		sct.set(KeyConstants._type, "component");

		boolean supressWSBeforeArg = pc.getConfig().getSuppressWSBeforeArg();

		Class<?> skeleton = comp.getJavaAccessClass(pc, new RefBooleanImpl(false), ((PageContextImpl) pc).getExecutionLogEnabled(), false, false, supressWSBeforeArg);
		if (skeleton != null) sct.set(KeyConstants._skeleton, skeleton);

		if (comp.properties.subName == null) {
			HttpServletRequest req = pc.getHttpServletRequest();
			try {
				String path = ContractPath.call(pc, ps.getDisplayPath()); // MUST better impl !!!
				sct.set("remoteAddress", "" + new URL(req.getScheme(), req.getServerName(), req.getServerPort(), req.getContextPath() + path + "?wsdl"));
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
			}
		}

		// Sub components
		if (!comp.properties.inline && StringUtil.isEmpty(comp.properties.subName) && comp.cp != null) {
			CIPage[] subs = comp.cp.getSubPages();
			if (subs != null && subs.length > 0) {
				ArrayImpl subArr = new ArrayImpl();
				for (CIPage sub: subs) {
					if (!(sub instanceof SubPage)) continue;
					String subname = ((SubPage) sub).getSubname();
					if (StringUtil.isEmpty(subname)) continue;
					Struct subSct = new StructImpl();
					String subFullName = comp.properties.name + "$" + subname;
					subSct.set(KeyConstants._name, subFullName);
					subSct.set(KeyConstants._fullname, subFullName);
					subSct.set(KeyConstants._subname, subname);
					subArr.append(subSct);
				}
				if (subArr.size() > 0) sct.set(KeyConstants._subComponents, subArr);
			}
		}

		// Properties
		if (comp.properties.properties != null) {
			ArrayImpl parr = new ArrayImpl();
			Property p;
			Iterator<Entry<String, Property>> pit = comp.properties.properties.entrySet().iterator();
			while (pit.hasNext()) {
				p = pit.next().getValue();
				parr.append(p.getMetaData());
			}
			// parr.sortIt(new ArrayOfStructComparator(KeyConstants._name));
			sct.set(KeyConstants._properties, parr);
		}

		if (page != null) {
			if (existingMetaData != null) existingMetaData.setEL(comp.getName() + "", sct);
			else {
				Struct coll = new StructImpl();
				coll.setEL(comp.getName() + "", sct);
				page.metaData = new MetaDataSoftReference<Struct>(coll, creationTime);
			}

		}
		return sct;
	}

	private static void metaUDFs(PageContext pc, ComponentImpl comp, Struct sct, int access) throws PageException {
		ArrayImpl arr = new ArrayImpl();
		if (comp.absFin != null) {
			// we not to add abstract separately because they are not real Methods, more a rule
			if (comp.absFin.hasAbstractUDFs()) {
				java.util.Collection<UDF> absUdfs = ComponentUtil.toUDFs(comp.absFin.getAbstractUDFBs().values(), false);
				getUDFs(pc, absUdfs.iterator(), comp, access, arr, false);
			}
		}

		if (comp._udfs != null) {
			getUDFs(pc, comp._udfs.values().iterator(), comp, access, arr, false);
		}
		if (comp._static != null) {
			Map<Key, Object> entries = comp._static._entries(new HashMap<Key, Object>(), access);
			List<UDF> udfs = extractUDFS(entries.values());
			if (udfs.size() > 0) getUDFs(pc, udfs.iterator(), comp, access, arr, true);
		}

		// property functions
		{
			Iterator<Entry<Key, UDF>> it = comp._udfs.entrySet().iterator();
			Entry<Key, UDF> entry;
			UDF udf;
			while (it.hasNext()) {
				entry = it.next();
				udf = entry.getValue();
				if (udf.getAccess() > access || !(udf instanceof UDFGSProperty)) continue;
				if (comp.base != null) {
					if (udf == comp.base.getMember(access, entry.getKey(), true, true)) continue;
				}
				arr.append(udf.getMetaData(pc));
			}
		}

		// static functions
		{
			UDF udf;
			StaticScope statics = comp.staticScope();
			Iterator<Entry<Key, Object>> it = statics.entryIterator(ACCESS_PRIVATE);
			Entry<Key, Object> e;
			while (it.hasNext()) {
				e = it.next();
				if (!(e.getValue() instanceof UDF)) continue;
				udf = (UDF) e.getValue();
				if (udf.getAccess() > access || !(udf instanceof UDFGSProperty)) continue;
				arr.append(udf.getMetaData(pc));
			}
		}
		if (arr.size() != 0) {
			Collections.sort(arr, new ComparatorImpl());
		}

		sct.set(KeyConstants._functions, arr);
	}

	public static List<SimpleMethod> getSimpleMethods(ClassLoader cl, ComponentImpl comp, int access) {
		List<SimpleMethod> methods = new ArrayList<>();
		if (comp.absFin != null) {
			// we not to add abstract separately because they are not real Methods, more a rule
			if (comp.absFin.hasAbstractUDFs()) {
				java.util.Collection<UDF> absUdfs = ComponentUtil.toUDFs(comp.absFin.getAbstractUDFBs().values(), false);
				getSimpleMethods(cl, absUdfs.iterator(), comp, access, methods);
			}
		}

		if (comp._udfs != null) {
			getSimpleMethods(cl, comp._udfs.values().iterator(), comp, access, methods);
		}
		if (comp._static != null) {
			Map<Key, Object> entries = comp._static._entries(new HashMap<Key, Object>(), access);
			List<UDF> udfs = extractUDFS(entries.values());
			if (udfs.size() > 0) getSimpleMethods(cl, udfs.iterator(), comp, access, methods);
		}

		// property functions
		{
			Iterator<Entry<Key, UDF>> it = comp._udfs.entrySet().iterator();
			Entry<Key, UDF> entry;
			UDF udf;
			while (it.hasNext()) {
				entry = it.next();
				udf = entry.getValue();
				if (udf.getAccess() > access || !(udf instanceof UDFGSProperty)) continue;
				if (comp.base != null) {
					if (udf == comp.base.getMember(access, entry.getKey(), true, true)) continue;
				}
				methods.add(new SimpleMethodUDF(cl, udf));
			}
		}

		// static functions
		{
			UDF udf;
			StaticScope statics = comp.staticScope();
			Iterator<Entry<Key, Object>> it = statics.entryIterator(ACCESS_PRIVATE);
			Entry<Key, Object> e;
			while (it.hasNext()) {
				e = it.next();
				if (!(e.getValue() instanceof UDF)) continue;
				udf = (UDF) e.getValue();
				if (udf.getAccess() > access || !(udf instanceof UDFGSProperty)) continue;
				methods.add(new SimpleMethodUDF(cl, udf));
			}
		}
		return methods;
	}

	private static void getSimpleMethods(ClassLoader cl, Iterator<UDF> it, ComponentImpl comp, int access, List<SimpleMethod> methods) {
		UDF udf;
		while (it.hasNext()) {
			udf = it.next();
			if (udf instanceof UDFGSProperty) continue;
			if (udf.getAccess() > access) continue;
			if (udf.getPageSource() != null && !udf.getPageSource().equals(comp._getPageSource())) continue;
			methods.add(new SimpleMethodUDF(cl, udf));
		}
	}

	private static List<UDF> extractUDFS(java.util.Collection values) {
		List<UDF> udfs = new ArrayList<>();
		for (Object o: values) {
			if (o instanceof UDF) udfs.add((UDF) o);
		}
		return udfs;
	}

	private static class ComparatorImpl implements Comparator {
		@Override
		public int compare(Object o1, Object o2) {
			return ((String) ((Struct) o1).get(KeyConstants._name, "")).compareTo((String) ((Struct) o2).get(KeyConstants._name, ""));
		}
	}

	private static void getUDFs(PageContext pc, Iterator<UDF> it, ComponentImpl comp, int access, ArrayImpl arr, boolean isStatic) throws PageException {
		UDF udf;
		while (it.hasNext()) {
			udf = it.next();
			if (udf instanceof UDFGSProperty) continue;
			if (udf.getAccess() > access) continue;
			if (!isMetadataUDFForComponent(udf, comp)) continue;
			if (udf instanceof UDFImpl) arr.append(ComponentUtil.getMetaData(pc, ((UDFImpl) udf).properties, isStatic));
		}
	}

	/**
	 * LDEV-6469: after LDEV-6056, PageSource.equals() uses the full display path, so same-named CFCs in
	 * different packages no longer match. GetMetadata().functions used that equals() check to decide
	 * which inherited methods to include, so those methods disappeared. Keep the display-path equals()
	 * (needed for super.method()), but still treat a matching file name as declared on this component,
	 * which is how metadata behaved before LDEV-6056.
	 */
	private static boolean isMetadataUDFForComponent(UDF udf, ComponentImpl comp) {
		PageSource udfPs = udf.getPageSource();
		if (udfPs == null) return true;

		PageSource compPs = comp._getPageSource();
		if (udfPs.equals(compPs)) return true;

		String udfFile = udfPs.getFileName();
		return udfFile != null && udfFile.equals(compPs.getFileName());
	}

	public boolean isInitalized() {
		return isInit;
	}

	public void setInitalized(boolean isInit) {
		this.isInit = isInit;
	}

	/**
	 * sets a value to the current Component, dont to base Component
	 * 
	 * @param key
	 * @param value
	 * @return value set
	 * @throws ExpressionException
	 */
	private Object _set(PageContext pc, Collection.Key key, Object value, int access, int modifier) throws ExpressionException {
		if (value instanceof Member) {
			Member m = (Member) value;
			if (m instanceof UDF) {
				UDF udf = (UDF) m;
				// LDEV-1962: unwrap BoundUDF on mixin assign — host component becomes the receiver.
				if (udf instanceof BoundUDF) udf = ((BoundUDF) udf).getInner();
				if (udf.getAccess() > Component.ACCESS_PUBLIC && udf instanceof UDFPlus) ((UDFPlus) udf).setAccess(Component.ACCESS_PUBLIC);
				_data.put(key, udf);
				_udfs.put(key, udf);
				hasInjectedFunctions = true;
			}
			else _data.put(key, m);
		}
		else {
			Member existing = _data.get(key);
			if (loaded && !isAccessible(pc, existing != null ? existing.getAccess() : dataMemberDefaultAccess))
				throw new ExpressionException("Component [" + getCallName() + "] has no accessible Member with name [" + key + "]",
						"enable [trigger data member] in administrator to also invoke getters and setters");
			if (existing != null) {
				if (existing.getModifier() == Member.MODIFIER_FINAL) {
					throw new ExpressionException("Attempt to modify a 'final' member [" + key + "] within the 'this' scope of the component [" + cp.getComponentName()
							+ "]. This member is declared as 'final' in the base component [" + base.cp.getComponentName()
							+ "] or a component extended by it, and cannot be overridden.");
				}

			}

			// LDEV-3672 "final this.x = 1;" has a modifier but no access (-1), use the default access then
			if (access < Component.ACCESS_REMOTE || access > Component.ACCESS_PRIVATE) access = dataMemberDefaultAccess;
			_data.put(key, new DataMember(existing != null ? existing.getAccess() : access, existing != null ? existing.getModifier() : modifier, value));

		}
		return value;
	}

	@Override
	public void registerUDF(Collection.Key key, UDF udf) throws ApplicationException {
		registerUDF(key, udf, useShadow, false);
	}

	@Override
	public void registerUDF(Collection.Key key, UDFProperties prop) throws ApplicationException {
		registerUDF(null, key, new UDFImpl(prop), useShadow, false);
	}

	public void registerUDF(Collection.Key key, UDFProperties prop, PageContext pc) throws ApplicationException {
		registerUDF(pc, key, new UDFImpl(prop), useShadow, false);
	}

	public void regJavaFunction(Collection.Key key, String className) throws ClassException, ClassNotFoundException, IOException, ApplicationException {
		JF jf = (JF) ClassUtil.loadInstance(getPageSource().getMapping().getPhysicalClass(className));
		jf.setPageSource(getPageSource());
		registerUDF(key, jf);
	}

	public void registerStaticUDF(Key key, UDFProperties prop) throws ApplicationException {
		checkStaticFinal(null, key);
		_static.setEL(null, key, new UDFImpl(prop, this));
	}

	public void registerStaticUDF(Key key, UDFProperties prop, PageContext pc) throws ApplicationException {
		checkStaticFinal(pc, key);
		_static.setEL(pc, key, new UDFImpl(prop, this));
	}

	private void checkStaticFinal(PageContext pc, Key key) throws ApplicationException {
		// LDEV-3683 a static function declared as final in a base component cannot be overridden
		if (_static != null) {
			Pair<Member, ComponentImpl> p = _static.getFinalFromBase(pc, key);
			if (p != null) {
				throw new ApplicationException("The static function [" + key + "] of the component [" + _getPageSource().getDisplayPath()
						+ "] cannot override the static function of the base component [" + p.getValue()._getPageSource().getDisplayPath() + "], that function is declared as 'final'.");
			}
		}
	}

	public void registerUDF(Key key, UDF udf, boolean useShadow, boolean injected) throws ApplicationException {
		registerUDF(null, key, udf, useShadow, injected);
	}

	public void registerUDF(PageContext pc, Key key, UDF udf, boolean useShadow, boolean injected) throws ApplicationException {

		if (udf instanceof UDFPlus) ((UDFPlus) udf).setOwnerComponent(this);

		if (insideStaticConstr) {
			_static.setEL(pc, key, udf);
			return;
		}

		// Abstact UDF
		if (udf.getModifier() == MODIFIER_ABSTRACT) {
			// abstract methods are not allowed
			if (getModifier() != MODIFIER_ABSTRACT) {
				throw new ApplicationException("the abstract function [" + key + "] is not allowed within the no abstract component [" + _getPageSource().getDisplayPath() + "]");
			}
			if (absFin == null) absFin = new AbstractFinal();
			absFin.add(key, udf);

			return; // abstract methods are not registered here
		}
		// Final UDF
		else if (udf.getModifier() == MODIFIER_FINAL) {
			if (absFin == null) absFin = new AbstractFinal();
			absFin.add(key, udf);

		}

		_udfs.put(key, udf);
		_data.put(key, udf);
		if (useShadow) {
			// LDEV-3335/LDEV-6271: Don't overwrite a property default value in the scope with a same-named UDF.
			// Property defaults are set during initProperties() (before the body runs), but body UDFs are
			// hoisted and registered after — so the UDF would stomp the default. Only preserve a default that
			// THIS component seeded (tracked in ownPropertyDefaults); inherited slots get stomped.
			// The UDF remains callable via _udfs; the property value stays in scope for variables access.
			Object existing = scope.get(key, Null.NULL);
			boolean preserveOwnDefault = (existing != Null.NULL) && !(existing instanceof UDF) && ownPropertyDefaults != null && ownPropertyDefaults.contains(key);
			if (!preserveOwnDefault) {
				scope.setEL(key, udf);
			}
		}
	}

	@Override
	public Object remove(Key key) throws PageException {
		return _data.remove(key);
	}

	@Override
	public Object removeEL(Collection.Key key) {
		// MUST access muss beruecksichtigt werden
		return _data.remove(key);
	}

	@Override
	public Object set(PageContext pc, Collection.Key key, Object value) throws PageException {
		if (pc == null) pc = ThreadLocalPageContext.get();
		if (triggerDataMember(pc) && isInit) {
			if (!isPrivateForAccessor(pc)) {
				return callSetter(pc, key, value);
			}
		}
		return _set(pc, key, value, dataMemberDefaultAccess, Member.MODIFIER_NONE);
	}

	@Override
	public Object set(PageContext pc, Collection.Key key, Object value, int access, int modifier) throws PageException {
		if (pc == null) pc = ThreadLocalPageContext.get();
		if (triggerDataMember(pc) && isInit) {
			if (!isPrivateForAccessor(pc)) {
				return callSetter(pc, key, value);
			}
		}
		return _set(pc, key, value, access, modifier);
	}

	@Override
	public Object set(Collection.Key key, Object value) throws PageException {
		return set(null, key, value);
	}

	@Override
	public Object setEL(PageContext pc, Collection.Key name, Object value) {
		try {
			return set(pc, name, value);
		}
		catch (PageException e) {
			return null;
		}
	}

	@Override
	public Object setEL(Key key, Object value) {
		return setEL(null, key, value);
	}

	@Override
	public final Object put(Object key, Object value) {
		// TODO find a better solution
		// when an orm entity the data given by put or also written to the variables scope
		if (entity) {
			getComponentScope().put(key, value);
		}
		return super.put(key, value);
	}

	@Override
	public Object get(PageContext pc, Collection.Key key) throws PageException {
		return _get(pc, key, true);
	}

	private Object _get(PageContext pc, Collection.Key key, boolean useOnMissingProperty) throws PageException {
		Member member = getMember(pc, key, true, false);
		if (member != null) return accessorOrValue(member);

		// trigger
		boolean trigger = triggerDataMember(pc) && !isPrivateForAccessor(pc);
		if (trigger) {
			UDF getter = getGetter(pc, key);
			if (getter != null) return _call(pc, KeyImpl.init("get" + key.getLowerString()), getter, null, ArrayUtil.OBJECT_EMPTY);
		}

		// onMissingProperty, only for reads from outside of the component, a miss inside never ends up here
		UDF omp = useOnMissingProperty ? getOnMissingProperty(pc) : null;
		if (omp != null) return _call(pc, KeyConstants._onmissingproperty, omp, null, new Object[] { key.getString() });

		if (trigger) throw new ExpressionException("Component [" + getCallName() + "] has no accessible Member with name [" + key + "]");
		throw new ExpressionException("Component [" + getCallName() + "] has no accessible Member with name [" + key + "]",
				"enable [trigger data member] in administrator to also invoke getters and setters");
		// throw new ExpressionException("Component ["+getCallName()+"] has no accessible Member with name
		// ["+name+"]");
	}

	/**
	 * LDEV-3260 get the function onMissingProperty, but only when the caller is not part of this
	 * component. Without the function this is a single lookup on a miss.
	 */
	private UDF getOnMissingProperty(PageContext pc) {
		if (isPrivate(pc)) return null;
		Member member = getMember(pc, KeyConstants._onmissingproperty, false, false);
		if (member instanceof UDF) return (UDF) member;
		return null;
	}

	private UDF getGetter(PageContext pc, Collection.Key key) {
		Member member = getMember(pc, KeyImpl.init("get" + key.getLowerString()), false, false);
		if (member instanceof UDF) {
			UDF udf = (UDF) member;
			if (udf.getFunctionArguments().length == 0 && udf.getReturnType() != CFTypes.TYPE_VOID) return udf;
		}
		return null;
	}

	// LDEV-6298 v2: bind shared accessor flyweight to this instance for slow-path extraction.
	private Object accessorOrValue(Member member) {
		if (member instanceof UDFGSProperty) return new BoundUDF((UDFGSProperty) member, this);
		return member.getValue();
	}

	private Object callGetter(PageContext pc, Collection.Key key) throws PageException {
		Key getterName = KeyImpl.init("get" + key.getLowerString());
		Member member = getMember(pc, getterName, false, false);
		if (member instanceof UDF) {
			UDF udf = (UDF) member;
			if (udf.getFunctionArguments().length == 0 && udf.getReturnType() != CFTypes.TYPE_VOID) {
				return _call(pc, getterName, udf, null, ArrayUtil.OBJECT_EMPTY);
			}
		}
		throw new ExpressionException("Component [" + getCallName() + "] has no accessible Member with name [" + key + "]");
	}

	private Object callGetter(PageContext pc, Collection.Key key, Object defaultValue) {
		Key getterName = KeyImpl.init("get" + key.getLowerString());
		Member member = getMember(pc, getterName, false, false);
		if (member instanceof UDF) {
			UDF udf = (UDF) member;
			if (udf.getFunctionArguments().length == 0 && udf.getReturnType() != CFTypes.TYPE_VOID) {
				try {
					return _call(pc, getterName, udf, null, ArrayUtil.OBJECT_EMPTY);
				}
				catch (PageException e) {
					return defaultValue;
				}
			}
		}
		return defaultValue;
	}

	private Object callSetter(PageContext pc, Collection.Key key, Object value) throws PageException {
		Collection.Key setterName = KeyImpl.init("set" + key.getLowerString());
		Member member = getMember(pc, setterName, false, false);
		if (member instanceof UDF) {
			UDF udf = (UDF) member;
			if (udf.getFunctionArguments().length == 1 && (udf.getReturnType() == CFTypes.TYPE_VOID) || udf.getReturnType() == CFTypes.TYPE_ANY) {// TDOO support
				return _call(pc, setterName, udf, null, new Object[] { value });
			}
		}
		return _set(pc, key, value, dataMemberDefaultAccess, Member.MODIFIER_NONE);
	}

	/**
	 * return element that has at least given access or null
	 * 
	 * @param access
	 * @param name
	 * @return matching value
	 * @throws PageException
	 */
	public Object get(int access, String name) throws PageException {
		return get(access, KeyImpl.init(name));
	}

	@Override
	public Object get(int access, Collection.Key key) throws PageException {
		Member member = getMember(access, key, true, false);
		if (member != null) return accessorOrValue(member);

		// Trigger
		PageContext pc = ThreadLocalPageContext.get();
		if (triggerDataMember(pc) && !isPrivateForAccessor(pc)) {
			return callGetter(pc, key);
		}
		throw new ExpressionException("Component [" + getCallName() + "] has no accessible Member with name [" + key + "]");
	}

	@Override
	public Object get(PageContext pc, Collection.Key key, Object defaultValue) {
		Member member = getMember(pc, key, true, false);
		if (member != null) return accessorOrValue(member);

		// trigger
		if (triggerDataMember(pc) && !isPrivateForAccessor(pc)) {
			return callGetter(pc, key, defaultValue);
		}
		return defaultValue;
	}

	/**
	 * return element that has at least given access or null
	 * 
	 * @param access
	 * @param name
	 * @return matching value
	 */
	protected Object get(int access, String name, Object defaultValue) {
		return get(access, KeyImpl.init(name), defaultValue);
	}

	/**
	 * @param access
	 * @param key
	 * @param defaultValue
	 * @return
	 */
	@Override
	public Object get(int access, Collection.Key key, Object defaultValue) {
		Member member = getMember(access, key, true, false);
		if (member != null) return accessorOrValue(member);

		// trigger
		PageContext pc = ThreadLocalPageContext.get();
		if (triggerDataMember(pc) && !isPrivateForAccessor(pc)) {
			return callGetter(pc, key, defaultValue);
		}
		return defaultValue;
	}

	@Override
	public Object get(Collection.Key key) throws PageException {
		// Java callers (not a read from CFML code) do not trigger onMissingProperty
		return _get(ThreadLocalPageContext.get(), key, false);
	}

	@Override
	public Object get(Collection.Key key, Object defaultValue) {
		return get(ThreadLocalPageContext.get(), key, defaultValue);
	}

	@Override
	public Object call(PageContext pc, String name, Object[] args) throws PageException {
		return _call(pc, KeyImpl.init(name), null, args, false);
	}

	@Override
	public Object call(PageContext pc, Collection.Key name, Object[] args) throws PageException {
		return _call(pc, name, null, args, false);
	}

	protected Object call(PageContext pc, int access, String name, Object[] args) throws PageException {
		return _call(pc, access, KeyImpl.init(name), null, args, false);
	}

	@Override
	public Object call(PageContext pc, int access, Collection.Key name, Object[] args) throws PageException {
		return _call(pc, access, name, null, args, false);
	}

	@Override
	public Object callWithNamedValues(PageContext pc, String name, Struct args) throws PageException {
		return _call(pc, KeyImpl.init(name), args, null, false);
	}

	@Override
	public Object callWithNamedValues(PageContext pc, Collection.Key methodName, Struct args) throws PageException {
		return _call(pc, methodName, args, null, false);
	}

	protected Object callWithNamedValues(PageContext pc, int access, String name, Struct args) throws PageException {
		return _call(pc, access, KeyImpl.init(name), args, null, false);
	}

	@Override
	public Object callWithNamedValues(PageContext pc, int access, Collection.Key name, Struct args) throws PageException {
		return _call(pc, access, name, args, null, false);
	}

	public boolean contains(PageContext pc, String name) {
		Object _null = NullSupportHelper.NULL(pc);
		return get(pc, KeyImpl.init(name), _null) != _null;
	}

	/**
	 * @param pc
	 * @param key
	 * @return
	 */
	@Override
	public boolean contains(PageContext pc, Key key) {
		Object _null = NullSupportHelper.NULL(pc);
		return get(pc, key, _null) != _null;
	}

	@Override
	public final boolean containsKey(Key key) {
		return contains(ThreadLocalPageContext.get(), key);
	}

	@Override
	public final boolean containsKey(PageContext pc, Key key) {
		return contains(ThreadLocalPageContext.get(pc), key);
	}

	public boolean contains(int access, String name) {
		return !NullSupportHelper.isNull(get(access, name, Null.NULL));
	}

	@Override
	public boolean contains(int access, Key name) {
		return !NullSupportHelper.isNull(get(access, name, Null.NULL));
	}

	public boolean contains(PageContext pc, int access, Key name) {
		Object _null = NullSupportHelper.NULL(pc);
		return get(access, name, _null) != _null;
	}

	@Override
	public Iterator<Collection.Key> keyIterator() {
		return keyIterator(getAccess(ThreadLocalPageContext.get()));
	}

	@Override
	public Iterator<Collection.Key> keyIterator(PageContext pc) {
		return keyIterator(getAccess(pc));
	}

	@Override
	public Iterator<String> keysAsStringIterator() {
		return keysAsStringIterator(getAccess(ThreadLocalPageContext.get()));
	}

	@Override
	public Iterator<String> keysAsStringIterator(PageContext pc) {
		return keysAsStringIterator(getAccess(pc));
	}

	@Override
	public Iterator<Entry<Key, Object>> entryIterator() {
		return entryIterator(getAccess(ThreadLocalPageContext.get()));
	}

	@Override
	public Iterator<Entry<Key, Object>> entryIterator(PageContext pc) {
		return entryIterator(getAccess(pc));
	}

	@Override
	public Collection.Key[] keys() {
		return keys(getAccess(ThreadLocalPageContext.get()));
	}

	@Override
	public Collection.Key[] keys(PageContext pc) {
		return keys(getAccess(pc));
	}

	@Override
	public int size() {
		return size(getAccess(ThreadLocalPageContext.get()));
	}

	@Override
	public Class<?> getJavaAccessClass(RefBoolean isNew) throws PageException {
		return getJavaAccessClass(ThreadLocalPageContext.get(), isNew);
	}

	public Class<?> getJavaAccessClass(PageContext pc, RefBoolean isNew) throws PageException {
		return getJavaAccessClass(pc, isNew, false, true, true, true, false, false);
	}

	@Override
	public Class<?> getJavaAccessClass(PageContext pc, RefBoolean isNew, boolean writeLog, boolean takeTop, boolean create, boolean suppressWSbeforeArg) throws PageException {
		isNew.setValue(false);
		ComponentProperties props = (takeTop) ? top.properties : properties;
		if (props.javaAccessClass == null) {
			props.javaAccessClass = ComponentUtil.getComponentJavaAccess(pc, this, isNew, create, writeLog, suppressWSbeforeArg, true, false);
		}
		return props.javaAccessClass;
	}

	@Override
	public Class<?> getJavaAccessClass(PageContext pc, RefBoolean isNew, boolean writeLog, boolean takeTop, boolean create, boolean suppressWSbeforeArg, boolean output,
			boolean returnValue) throws PageException {
		isNew.setValue(false);
		ComponentProperties props = (takeTop) ? top.properties : properties;
		if (props.javaAccessClass == null) {
			props.javaAccessClass = ComponentUtil.getComponentJavaAccess(pc, this, isNew, create, writeLog, suppressWSbeforeArg, output, returnValue);
		}
		return props.javaAccessClass;
	}

	@Override
	public boolean isPersistent() {
		return top.properties.persistent;
	}

	@Override
	public boolean isAccessors() {
		return top.properties.accessors;
	}

	@Override
	public void setProperty(Property property) throws PageException {
		// LDEV-3335: Handle property inheritance and overrides
		PropertyImpl propImpl = (PropertyImpl) property;
		PageSource propOwnerPS = propImpl.getOwnerPageSource();

		// Check if this property is overriding an existing property (same name already registered)
		String propNameLower = StringUtil.toLowerCase(propImpl.getName());
		PropertyImpl existing = (PropertyImpl) top.properties.properties.get(propNameLower);
		boolean isOverride = existing != null && propOwnerPS == null;

		boolean isInherited = propOwnerPS != null && !propOwnerPS.equals(getPageSource());

		if (isInherited && !isOverride) {
			// Property is from a parent component - duplicate it to avoid sharing/mutation
			propImpl = (PropertyImpl) propImpl.duplicate(false);
		}
		else if (propOwnerPS == null) {
			// LDEV-3335: Property doesn't have owner set yet - set it to this component
			// This happens for properties from __staticProperties that haven't been initialized
			propImpl.setOwnerName(getAbsName(), getPageSource());
		}

		top.properties.properties.put(propNameLower, propImpl);
		Object defaultObj = propImpl.getDefaultAsObject();
		// LDEV-6303: expression defaults are evaluated per instance by the pseudo-constructor (see
		// TagProperty), only literal defaults are set here
		if (defaultObj != null && !(defaultObj instanceof ExpressionDefault)) {
			Key propKey = propImpl.getNameAsKey();
			scope.setEL(propKey, defaultObj);
			if (ownPropertyDefaults == null) ownPropertyDefaults = new HashSet<>();
			ownPropertyDefaults.add(propKey);
		}
		// Create accessor UDFs if:
		// 1. Component has accessors enabled, OR
		// 2. Component is persistent, OR
		// 3. Property is inherited and has accessors (need to create new UDFs with duplicated property)
		// 4. Property is an override with accessors (child re-declaring parent property)
		if (top.properties.persistent || top.properties.accessors || (isInherited && (propImpl.getGetter() || propImpl.getSetter()))
				|| (isOverride && (propImpl.getGetter() || propImpl.getSetter()))) {
			PropertyFactory.createPropertyUDFs(this, propImpl);
		}
	}

	private void initProperties() throws PageException {
		top.properties.properties = new LinkedHashMap<String, Property>();
		// Call generated stub to initialize properties from static registry (zero overhead!)
		if (top.cp != null) {
			top.cp.initPropertiesStub(this);
		}

		// LDEV-3335: Add static flyweight accessor UDFs to _data and scope
		// Only add accessors if the component has accessors enabled or is persistent
		Map<Key, UDF> staticAccessorUDFs = top.cp != null && (top.properties.accessors || top.properties.persistent) ? top.cp.getStaticAccessorUDFs() : null;
		if (staticAccessorUDFs != null && !staticAccessorUDFs.isEmpty()) {
			Iterator<Map.Entry<Key, UDF>> it = staticAccessorUDFs.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<Key, UDF> entry = it.next();
				Key key = entry.getKey();
				UDF udf = entry.getValue();

				// Only add if not manually overridden
				if (!_data.containsKey(key)) {
					_data.put(key, udf);
					scope.put(key, udf);
				}
			}
		}

		// MappedSuperClass
		if (isPersistent() && !isBasePeristent() && top.base != null && top.base.properties.properties != null && top.base.properties.meta != null) {
			boolean msc = Caster.toBooleanValue(top.base.properties.meta.get(KeyConstants._mappedSuperClass, Boolean.FALSE), false);
			if (msc) {
				Property p;
				Iterator<Entry<String, Property>> it = top.base.properties.properties.entrySet().iterator();
				while (it.hasNext()) {
					p = it.next().getValue();
					if (p.isPeristent()) {
						// LDEV-87: Don't override properties that child component has already declared
						String propNameLower = StringUtil.toLowerCase(p.getName());
						if (!top.properties.properties.containsKey(propNameLower)) {
							setProperty(p);
						}
					}
				}
			}
		}
	}

	@Override
	public Property[] getProperties(boolean onlyPeristent) {
		return getProperties(onlyPeristent, false, false, false);
	}

	@Override
	public Property[] getProperties(boolean onlyPeristent, boolean includeBaseProperties, boolean preferBaseProperties, boolean inheritedMappedSuperClassOnly) {
		Map<String, Property> props = new LinkedHashMap<String, Property>();
		_getProperties(top, props, onlyPeristent, includeBaseProperties, preferBaseProperties, inheritedMappedSuperClassOnly);
		return props.values().toArray(new Property[props.size()]);
	}

	private static void _getProperties(ComponentImpl c, Map<String, Property> props, boolean onlyPeristent, boolean includeBaseProperties, boolean preferBaseProperties,
			boolean inheritedMappedSuperClassOnly) {
		// if(c.properties.properties==null) return new Property[0];

		// collect with filter
		if (c.properties.properties != null) {
			Property p;
			Iterator<Entry<String, Property>> it = c.properties.properties.entrySet().iterator();
			while (it.hasNext()) {
				p = it.next().getValue();
				if (!onlyPeristent || p.isPeristent()) {
					if (!preferBaseProperties || !props.containsKey(p.getName().toLowerCase())) {
						props.put(p.getName().toLowerCase(), p);
					}
				}
			}
		}

		// MZ: Moved to the bottom to allow base properties to override inherited versions
		if (includeBaseProperties && c.base != null) {
			if (!inheritedMappedSuperClassOnly
					|| (c.base.properties.meta != null && Caster.toBooleanValue(c.base.properties.meta.get(KeyConstants._mappedSuperClass, Boolean.FALSE), false))) {
				_getProperties(c.base, props, onlyPeristent, includeBaseProperties, preferBaseProperties, inheritedMappedSuperClassOnly);
			}
		}

	}

	@Override
	public ComponentScope getComponentScope() {
		return scope;
	}

	@Override
	public int compareTo(boolean b) throws PageException {
		return lucee.runtime.op.OpUtil.compare(null, castToBooleanValue() ? Boolean.TRUE : Boolean.FALSE, b ? Boolean.TRUE : Boolean.FALSE);
	}

	@Override
	public int compareTo(DateTime dt) throws PageException {
		return lucee.runtime.op.OpUtil.compare(null, (Date) castToDateTime(), (Date) dt);
	}

	@Override
	public int compareTo(double d) throws PageException {
		return lucee.runtime.op.OpUtil.compare(null, Double.valueOf(castToDoubleValue()), Double.valueOf(d));
	}

	@Override
	public int compareTo(String str) throws PageException {
		return lucee.runtime.op.OpUtil.compare(null, castToString(), str);
	}

	public void addConstructorUDF(Key key, UDF udf) throws ApplicationException {
		registerUDF(key, udf, false, true);
		/*
		 * if(constructorUDFs==null) constructorUDFs=new HashMap<Key,UDF>(); constructorUDFs.put(key,
		 * value);
		 */
	}

	// MUST more native impl
	@Override
	public void readExternal(ObjectInput in) throws IOException, ClassNotFoundException {
		boolean pcCreated = false;
		PageContext pc = ThreadLocalPageContext.get();
		try {
			if (pc == null) {
				pcCreated = true;
				ConfigWeb config = ThreadLocalPageContext.getConfigWeb();
				Pair[] parr = new Pair[0];
				pc = ThreadUtil.createPageContext(config, DevNullOutputStream.DEV_NULL_OUTPUT_STREAM, "localhost", "/", "", SerializableCookie.COOKIES0, parr, null, parr,
						new StructImpl(), true, -1, null, null);

			}

			// reading fails for serialized data from Lucee version 4.1.2.002
			String name = in.readUTF();

			// oldest style of serialisation
			if (name.startsWith("evaluateComponent('") && name.endsWith("})")) {
				readExternalOldStyle(pc, name);
				return;
			}

			// newest version (5.2.8.16) also holds the path
			String path = null;
			int index = name.indexOf('|');
			if (index != -1) {
				path = name.substring(index + 1);
				name = name.substring(0, index);
			}

			String md5 = in.readUTF();
			Struct _this = Caster.toStruct(in.readObject(), null);
			Struct _var = Caster.toStruct(in.readObject(), null);
			String template = in.readUTF();

			if (pc != null && pc.getBasePageSource() == null && !StringUtil.isEmpty(template)) {
				Resource res = ResourceUtil.toResourceNotExisting(pc, template);
				PageSource ps = pc.toPageSource(res, null);
				if (ps != null) {
					((PageContextImpl) pc).setBase(ps);
				}
			}

			try {
				ComponentImpl other = (ComponentImpl) EvaluateComponent.invoke(pc, name, md5, _this, _var);
				_readExternal(other);
			}
			catch (PageException pe) {
				boolean done = false;
				if (!StringUtil.isEmpty(path)) {
					Resource res = ResourceUtil.toResourceExisting(pc, path, false, null);
					if (res != null) {
						PageSource ps = pc.toPageSource(res, null);
						if (ps != null) {
							try {
								ComponentImpl other = ComponentLoader.loadComponent(pc, ps, name, false, true);
								_readExternal(other);
								done = true;
							}
							catch (PageException pe2) {
								throw ExceptionUtil.toIOException(pe2);
							}
						}
					}
				}
				if (!done) throw ExceptionUtil.toIOException(pe);
			}
		}
		finally {
			if (pcCreated) ThreadLocalPageContext.release();
		}
	}

	private void readExternalOldStyle(PageContext pc, String str) throws IOException {
		try {
			ComponentImpl other = (ComponentImpl) new CFMLExpressionInterpreter(false).interpret(pc, str);
			_readExternal(other);
		}
		catch (PageException e) {
			throw ExceptionUtil.toIOException(e);
		}
	}

	private void _readExternal(ComponentImpl other) {
		this._data = other._data;
		this._udfs = other._udfs;
		setOwner(_udfs);
		setOwner(_data);
		this.isRestEnabled = other.isRestEnabled;
		this.afterConstructor = other.afterConstructor;
		this.base = other.base;
		this.cp = other.cp;
		this.pageSource = other.pageSource;
		// this.constructorUDFs=other.constructorUDFs;
		this.dataMemberDefaultAccess = other.dataMemberDefaultAccess;
		this.absFin = other.absFin;
		this.isInit = other.isInit;
		this.properties = other.properties;
		this.scope = other.scope;
		this.top = this;
		// this._triggerDataMember=other._triggerDataMember;
		this.hasInjectedFunctions = other.hasInjectedFunctions;
		this.isExtended = other.isExtended;
		this.useShadow = other.useShadow;
		this.entity = other.entity;
		this._static = other._static;
	}

	private void setOwner(Map<Key, ? extends Member> data) {
		Member m;
		Iterator<? extends Member> it = data.values().iterator();
		while (it.hasNext()) {
			m = it.next();
			if (m instanceof UDFPlus) {
				((UDFPlus) m).setOwnerComponent(this);
			}
		}
	}

	@Override
	public void writeExternal(ObjectOutput out) throws IOException {
		ComponentSpecificAccess cw = new ComponentSpecificAccess(Component.ACCESS_PRIVATE, this);
		Struct _this = new StructImpl();
		Struct _var = new StructImpl();

		// this scope (removing all UDFs)
		Object member;
		{
			Iterator<Entry<Key, Object>> it = cw.entryIterator();
			Entry<Key, Object> e;
			while (it.hasNext()) {
				e = it.next();
				member = e.getValue();
				if (member instanceof UDF) continue;
				_this.setEL(e.getKey(), member);
			}
		}

		// variables scope (removing all UDFs and key "this")
		{
			ComponentScope scope = getComponentScope();
			Iterator<Entry<Key, Object>> it = scope.entryIterator();
			Entry<Key, Object> e;
			Key k;
			while (it.hasNext()) {
				e = it.next();
				k = e.getKey();
				if (KeyConstants._THIS.equalsIgnoreCase(k)) continue;
				member = e.getValue();
				if (member instanceof UDF) continue;
				_var.setEL(e.getKey(), member);
			}
		}

		out.writeUTF(getAbsName() + "|" + getPageSource().getResource().getCanonicalPath());
		out.writeUTF(ComponentUtil.md5(cw));
		out.writeObject(_this);
		out.writeObject(_var);

		// base template
		String template = "";
		PageContext pc = ThreadLocalPageContext.get();
		if (pc != null) {
			PageSource ps = pc.getBasePageSource();
			if (ps != null) {
				template = ps.getDisplayPath();
			}
		}
		out.writeUTF(template);
	}

	@Override
	public Component getBaseComponent() {
		return base;
	}

	private boolean triggerDataMember(PageContext pc) {
		if (pc != null && pc.getApplicationContext() != null) return pc.getApplicationContext().getTriggerComponentDataMember();

		Config config = ThreadLocalPageContext.getConfigServer();
		if (config != null) return config.getTriggerComponentDataMember();

		return false;
	}

	public void setLoaded(boolean loaded) {
		this.loaded = loaded;
	}

	public boolean hasInjectedFunctions() {
		return hasInjectedFunctions;
	}

	@Override
	public void setEntity(boolean entity) {
		this.entity = entity;
	}

	@Override
	public boolean isEntity() {
		return entity;
	}

	@Override
	public StaticScope staticScope() {
		return _static;
	}

	@Override
	public Interface[] getInterfaces() {
		if (top.absFin == null) return EMPTY;
		return top.absFin.getInterfaces();
	}

	@Override
	public String id() {
		try {
			return Hash.md5(getPageSource().getDisplayPath());
		}
		catch (NoSuchAlgorithmException e) {
			return getPageSource().getDisplayPath();
		}
	}

	@Override
	public int getType() {
		return StructUtil.getType(_data);
	}

	private static class ThreadLocalConstrCall extends ThreadLocal<Map<String, Boolean>> {

		@Override
		protected Map<String, Boolean> initialValue() {
			return new HashMap<>();
		}

	}

	public ComponentImpl setInline() {
		this.properties.inline = true;
		return this;
	}

}
