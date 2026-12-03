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
package lucee.runtime.listener;

import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;

import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.commons.io.log.LoggerAndSourceData;
import lucee.commons.lang.Pair;
import lucee.commons.lang.StringUtil;
import lucee.runtime.PageContext;
import lucee.runtime.ai.AIEngine;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigPro;
import lucee.runtime.config.ConfigWeb;
import lucee.runtime.esapi.ESAPIUtil;
import lucee.runtime.db.ClassDefinition;
import lucee.runtime.db.DataSource;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.PageException;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Duplicator;
import lucee.runtime.type.Collection;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.dt.TimeSpan;
import lucee.runtime.tag.listener.TagListener;
import lucee.runtime.type.util.ArrayUtil;
import lucee.transformer.library.ClassDefinitionImpl;
import lucee.transformer.library.tag.TagLib;
import lucee.transformer.library.tag.TagLibTag;
import lucee.transformer.library.tag.TagLibTagAttr;

/**
 * This is a base class for ModernApplicationSupport and ClassicApplicationSupport. It contains code
 * that is shared between the subclasses.
 */
public abstract class ApplicationContextSupport implements ApplicationContext {

	private static final long serialVersionUID = 1384678713928757744L;

	/**
	 * the listener for the tag http defined in the application (this.http.listener or the attribute
	 * httpListener of the tag application)
	 */
	public abstract TagListener getHttpListener();

	public abstract void setHttpListener(TagListener listener);

	/**
	 * LDEV-7006 the default string-to-date parser, DateCaster.PARSER_SIMPLE or DateCaster.PARSER_LOCALE
	 */
	public abstract short getDateParser();

	public abstract void setDateParser(short dateParser);

	private static Map<Collection.Key, LoggerAndSourceData> _loggers = new ConcurrentHashMap<Collection.Key, LoggerAndSourceData>();

	protected int idletimeout = 1800;
	protected String cookiedomain;
	protected String applicationtoken;

	private Map<Collection.Key, Map<Collection.Key, Object>> tagDefaultAttributeValues = null;
	protected Object cachedWithinFunction;
	protected Object cachedWithinInclude;
	protected Object cachedWithinQuery;
	protected Object cachedWithinResource;
	protected Object cachedWithinHTTP;
	protected Object cachedWithinFile;
	protected Object cachedWithinWS;

	protected ConfigWeb config;

	/**
	 * @return the whitespace management defined for this application (one of
	 *         ConfigPro.CFML_WRITER_*) or 0 if the application does not define one, in that case the
	 *         setting of the configuration is used
	 */
	public abstract int getWhitespaceManagement();

	public abstract void setWhitespaceManagement(int whitespaceManagement);

	/**
	 * the default encoding (for example "html") applied to the output of every cfoutput tag that has no
	 * encodeFor attribute, null if there is no default (no encoding)
	 */
	public abstract String getEncodeFor();

	public abstract void setEncodeFor(String encodeFor);

	/**
	 * converts the value of this.encodeFor to the default used for cfoutput, an empty value or "none"
	 * (case insensitive) means there is no default (null).
	 */
	protected static String toEncodeForDefault(String encodeFor) {
		if (ESAPIUtil.isNoEncoding(encodeFor)) return null;
		return encodeFor.trim();
	}

	public ApplicationContextSupport(ConfigWeb config) {
		this.config = config;
		tagDefaultAttributeValues = ((ConfigPro) config).getTagDefaultAttributeValues();

		cachedWithinFunction = config.getCachedWithin(Config.CACHEDWITHIN_FUNCTION);
		cachedWithinInclude = config.getCachedWithin(Config.CACHEDWITHIN_INCLUDE);
		cachedWithinQuery = config.getCachedWithin(Config.CACHEDWITHIN_QUERY);
		cachedWithinResource = config.getCachedWithin(Config.CACHEDWITHIN_RESOURCE);
		cachedWithinHTTP = config.getCachedWithin(Config.CACHEDWITHIN_HTTP);
		cachedWithinFile = config.getCachedWithin(Config.CACHEDWITHIN_FILE);
		cachedWithinWS = config.getCachedWithin(Config.CACHEDWITHIN_WEBSERVICE);
	}

	protected void _duplicate(ApplicationContextSupport other) {
		idletimeout = other.idletimeout;
		cookiedomain = other.cookiedomain;
		applicationtoken = other.applicationtoken;

		if (other.tagDefaultAttributeValues != null) {
			tagDefaultAttributeValues = new ConcurrentHashMap<Collection.Key, Map<Collection.Key, Object>>();
			Iterator<Entry<Collection.Key, Map<Collection.Key, Object>>> it = other.tagDefaultAttributeValues.entrySet().iterator();
			Entry<Collection.Key, Map<Collection.Key, Object>> e;
			Iterator<Entry<Collection.Key, Object>> iit;
			Entry<Collection.Key, Object> ee;
			Map<Collection.Key, Object> map;
			while (it.hasNext()) {
				e = it.next();
				iit = e.getValue().entrySet().iterator();
				map = new ConcurrentHashMap<Collection.Key, Object>();
				while (iit.hasNext()) {
					ee = iit.next();
					map.put(ee.getKey(), ee.getValue());
				}
				tagDefaultAttributeValues.put(e.getKey(), map);
			}
		}
		other.cachedWithinFile = Duplicator.duplicate(cachedWithinFile, true);
		other.cachedWithinFunction = Duplicator.duplicate(cachedWithinFunction, true);
		other.cachedWithinHTTP = Duplicator.duplicate(cachedWithinHTTP, true);
		other.cachedWithinInclude = Duplicator.duplicate(cachedWithinInclude, true);
		other.cachedWithinQuery = Duplicator.duplicate(cachedWithinQuery, true);
		other.cachedWithinResource = Duplicator.duplicate(cachedWithinResource, true);
		other.cachedWithinWS = Duplicator.duplicate(cachedWithinWS, true);
	}

	@Override
	public void setSecuritySettings(String applicationtoken, String cookiedomain, int idletimeout) {
		this.applicationtoken = applicationtoken;
		this.cookiedomain = cookiedomain;
		this.idletimeout = idletimeout;

	}

	public TimeSpan getSessionCommitInterval() {
		return null;
	}

	public TimeSpan getClientCommitInterval() {
		return null;
	}

	public void setSessionCommitInterval(TimeSpan sessionCommitInterval) {
		// override in subclass
	}

	public void setClientCommitInterval(TimeSpan clientCommitInterval) {
		// override in subclass
	}

	@Override
	public String getSecurityApplicationToken() {
		if (StringUtil.isEmpty(applicationtoken, true)) return getName();
		return applicationtoken;
	}

	@Override
	public String getSecurityCookieDomain() {
		if (StringUtil.isEmpty(applicationtoken, true)) return null;
		return cookiedomain;
	}

	@Override
	public int getSecurityIdleTimeout() {
		if (idletimeout < 1) return 1800;
		return idletimeout;
	}

	@Override
	public DataSource getDataSource(String dataSourceName, DataSource defaultValue) {
		if (dataSourceName == null) return defaultValue;

		dataSourceName = dataSourceName.trim();
		DataSource[] sources = getDataSources();
		if (!ArrayUtil.isEmpty(sources)) {
			for (int i = 0; i < sources.length; i++) {
				if (sources[i].getName().equalsIgnoreCase(dataSourceName)) return sources[i];
			}
		}
		return defaultValue;
	}

	@Override
	public DataSource getDataSource(String dataSourceName) throws ApplicationException {
		DataSource source = getDataSource(dataSourceName, null);
		if (source == null) throw new ApplicationException("there is no datasource with name [" + dataSourceName + "]");
		return source;
	}

	@Override
	public Map<Collection.Key, Map<Collection.Key, Object>> getTagAttributeDefaultValues(PageContext pc) {
		return tagDefaultAttributeValues;
	}

	@Override
	public Map<Collection.Key, Object> getTagAttributeDefaultValues(PageContext pc, String fullname) {
		if (tagDefaultAttributeValues == null) return null;
		return tagDefaultAttributeValues.get(KeyImpl.init(fullname));
	}

	@Override
	public void setTagAttributeDefaultValues(PageContext pc, Struct sct) {
		if (tagDefaultAttributeValues == null) tagDefaultAttributeValues = new ConcurrentHashMap<Collection.Key, Map<Collection.Key, Object>>();
		initTagDefaultAttributeValues(config, tagDefaultAttributeValues, sct);
	}

	public static void initTagDefaultAttributeValues(Config config, Map<Collection.Key, Map<Collection.Key, Object>> tagDefaultAttributeValues, Struct sct) {
		if (sct.size() == 0) return;
		ConfigPro ci = ((ConfigPro) config);

		// first check the core lib without namespace
		TagLib lib = ci.getCoreTagLib();
		_initTagDefaultAttributeValues(config, lib, tagDefaultAttributeValues, sct, false);
		if (sct.size() == 0) return;

		// then all the other libs including the namespace
		TagLib[] tlds = ci.getTLDs();
		for (int i = 0; i < tlds.length; i++) {
			_initTagDefaultAttributeValues(config, tlds[i], tagDefaultAttributeValues, sct, true);
			if (sct.size() == 0) return;
		}
	}

	private static void _initTagDefaultAttributeValues(Config config, TagLib lib, Map<Collection.Key, Map<Collection.Key, Object>> tagDefaultAttributeValues, Struct sct,
			boolean checkNameSpace) {
		if (sct == null) return;
		Iterator<Entry<Key, Object>> it = sct.entryIterator();
		// loop tags
		Struct attrs;
		TagLibTag tag;
		Iterator<Entry<Key, Object>> iit;
		Entry<Key, Object> e;
		Map<Collection.Key, Object> map;
		TagLibTagAttr attr;
		String name;
		while (it.hasNext()) {
			e = it.next();
			attrs = Caster.toStruct(e.getValue(), null);
			if (attrs != null) {
				tag = null;
				if (checkNameSpace) {
					name = e.getKey().getLowerString();
					if (StringUtil.startsWithIgnoreCase(name, lib.getNameSpaceAndSeparator())) {
						name = name.substring(lib.getNameSpaceAndSeparator().length());
						tag = lib.getTag(name);
					}
				}
				else tag = lib.getTag(e.getKey().getLowerString());

				if (tag != null) {
					map = new ConcurrentHashMap<Collection.Key, Object>();
					iit = attrs.entryIterator();
					while (iit.hasNext()) {
						e = iit.next();
						map.put(KeyImpl.init(e.getKey().getLowerString()), e.getValue());
					}
					tagDefaultAttributeValues.put(KeyImpl.init(tag.getFullName()), map);
				}
			}
		}
	}

	@Override
	public final void setCachedWithin(int type, Object value) {
		if (StringUtil.isEmpty(value)) return;

		switch (type) {
		case Config.CACHEDWITHIN_FUNCTION:
			cachedWithinFunction = value;
			break;
		case Config.CACHEDWITHIN_INCLUDE:
			cachedWithinInclude = value;
			break;
		case Config.CACHEDWITHIN_QUERY:
			cachedWithinQuery = value;
			break;
		case Config.CACHEDWITHIN_RESOURCE:
			cachedWithinResource = value;
			break;
		case Config.CACHEDWITHIN_HTTP:
			cachedWithinHTTP = value;
			break;
		case Config.CACHEDWITHIN_FILE:
			cachedWithinFile = value;
			break;
		case Config.CACHEDWITHIN_WEBSERVICE:
			cachedWithinWS = value;
			break;
		}
	}

	@Override
	public Object getCachedWithin(int type) {

		switch (type) {
		case Config.CACHEDWITHIN_FUNCTION:
			return cachedWithinFunction;
		case Config.CACHEDWITHIN_INCLUDE:
			return cachedWithinInclude;
		case Config.CACHEDWITHIN_QUERY:
			return cachedWithinQuery;
		case Config.CACHEDWITHIN_RESOURCE:
			return cachedWithinResource;
		case Config.CACHEDWITHIN_HTTP:
			return cachedWithinHTTP;
		case Config.CACHEDWITHIN_FILE:
			return cachedWithinFile;
		case Config.CACHEDWITHIN_WEBSERVICE:
			return cachedWithinWS;
		}
		return null;
	}

	public static Map<Collection.Key, Pair<Log, Struct>> initLog(Config config, Struct sct) throws PageException {
		Map<Collection.Key, Pair<Log, Struct>> rtn = new ConcurrentHashMap<Collection.Key, Pair<Log, Struct>>();
		if (sct == null) return rtn;

		Iterator<Entry<Key, Object>> it = sct.entryIterator();
		Entry<Key, Object> e;
		Struct v;
		int k;
		Collection.Key name;
		LoggerAndSourceData las;
		while (it.hasNext()) {
			e = it.next();
			name = e.getKey();
			v = Caster.toStruct(e.getValue(), null);
			if (v == null) continue;

			// appender
			Struct sctApp = Caster.toStruct(v.get("appender", null), null);
			ClassDefinition cdApp = null;
			if (sctApp != null) {
				cdApp = ClassDefinitionImpl.toClassDefinitionImpl(sctApp, null, false, config.getIdentification());
				if (!cdApp.isBundle() && !ClassDefinitionImpl.isMaven(cdApp)) cdApp = ((ConfigPro) config).getLogEngine().appenderClassDefintion(cdApp.getClassName());
			}
			else {
				String appender = Caster.toString(v.get("appender", null), null);
				if (appender != null) cdApp = ((ConfigPro) config).getLogEngine().appenderClassDefintion(appender);
			}

			// layout
			Struct sctLay = Caster.toStruct(v.get("layout", null), null);
			ClassDefinition cdLay = null;
			if (sctLay != null) {
				cdLay = ClassDefinitionImpl.toClassDefinitionImpl(sctLay, null, false, config.getIdentification());
				if (!cdLay.isBundle() && !ClassDefinitionImpl.isMaven(cdLay)) cdLay = ((ConfigPro) config).getLogEngine().layoutClassDefintion(cdLay.getClassName());
			}
			else {
				String layout = Caster.toString(v.get("layout", null), null);
				if (layout != null) cdLay = ((ConfigPro) config).getLogEngine().layoutClassDefintion(layout);
			}

			if (cdApp != null && cdApp.hasClass()) {
				// level

				String strLevel = Caster.toString(v.get("level", null), null);
				if (StringUtil.isEmpty(strLevel, true)) strLevel = Caster.toString(v.get("loglevel", null), null);
				int level = LogUtil.toLevel(StringUtil.trim(strLevel, ""), Log.LEVEL_ERROR);

				Struct sctAppArgs = null;
				if (sctApp != null) sctAppArgs = Caster.toStruct(sctApp.get("arguments", null), null);
				if (sctAppArgs == null) sctAppArgs = Caster.toStruct(v.get("appender-arguments", null), null);
				if (sctAppArgs == null) sctAppArgs = Caster.toStruct(v.get("appenderArguments", null), null);
				boolean readOnly = Caster.toBooleanValue(v.get("readonly", null), false);

				// ignore when no appender/name is defined
				if (!StringUtil.isEmpty(name)) {
					Map<String, String> appArgs = toMap(sctAppArgs); // TODO use ConfigWebFactory.toArguments()?
					if (cdLay != null && cdLay.hasClass()) {
						Struct sctLayArgs = null;
						if (sctLay != null) sctLayArgs = Caster.toStruct(sctLay.get("arguments", null), null);
						if (sctLayArgs == null) sctLayArgs = Caster.toStruct(v.get("layout-arguments", null), null);
						if (sctLayArgs == null) sctLayArgs = Caster.toStruct(v.get("layoutArguments", null), null);
						Map<String, String> layArgs = toMap(sctLayArgs); // TODO use ConfigWebFactory.toArguments()?
						las = addLogger(config, name, level, cdApp, appArgs, cdLay, layArgs, readOnly);
					}
					else las = addLogger(config, name, level, cdApp, appArgs, null, null, readOnly);

					rtn.put(name, new Pair<Log, Struct>(las.getLog(false), v));
				}
			}
		}
		return rtn;
	}

	private static Map<String, String> toMap(Struct sct) {
		Map<String, String> map = new ConcurrentHashMap<String, String>(); // TODO does this need to be concurrent??
		if (sct == null) return map;
		Iterator<Entry<Key, Object>> it = sct.entryIterator();
		Entry<Key, Object> e;
		while (it.hasNext()) {
			e = it.next();
			map.put(e.getKey().getLowerString(), Caster.toString(e.getValue(), null));
		}
		return map;
	}

	private static LoggerAndSourceData addLogger(Config config, Collection.Key name, int level, ClassDefinition appender, Map<String, String> appenderArgs, ClassDefinition layout,
			Map<String, String> layoutArgs, boolean readOnly) throws PageException {
		LoggerAndSourceData existing = _loggers.get(name);
		String id = LoggerAndSourceData.id(name.getLowerString(), appender, appenderArgs, layout, layoutArgs, level, readOnly);

		if (existing != null) {
			if (existing.id().equals(id)) {
				return existing;
			}
			existing.close();
		}

		LoggerAndSourceData las = new LoggerAndSourceData(config, id, name.getLowerString(), appender, appenderArgs, layout, layoutArgs, level, readOnly, true).init();
		_loggers.put(name, las);
		return las;
	}

	public Boolean getQoQCaseSensitive() {
		return null;
	}

	public String getQoQEngine() {
		return null;
	}

	/**
	 * default for the attribute "includeSQL" of cfquery (this.query.includeSQL), null if not defined
	 */
	public Boolean getQueryIncludeSQL() {
		return null;
	}


	/**
	 * returns the AI connections defined by the application itself (for example "this.ai" in the Application.cfc), the key is
	 * the name of the connection in lower case. The connections defined in the config are not included.
	 * 
	 * @return the AI connections of the application, never null
	 */
	public Map<String, AIEngine> getAIEngines() {
		return Collections.emptyMap();
	}

	/**
	 * replaces the AI connections defined by the application itself (for example with the attribute
	 * "ai" of the tag cfapplication)
	 * 
	 * @param engines the AI connections, the key is the name of the connection in lower case
	 */
	public void setAIEngines(Map<String, AIEngine> engines) {
	}

	public boolean getVariableNameExpressions() {
		return ((ConfigPro) config).getVariableNameExpressions();
	}

	public void setVariableNameExpressions(boolean variableNameExpressions) {
	}

}
