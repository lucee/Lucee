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
package lucee.runtime.config;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.net.MalformedURLException;
import java.net.URL;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.Version;
import org.w3c.dom.DOMException;
import org.xml.sax.SAXException;

import com.allaire.cfx.CustomTag;

import lucee.commons.digest.MD5;
import lucee.commons.io.FileUtil;
import lucee.commons.io.IOUtil;
import lucee.commons.io.SystemUtil;
import lucee.commons.io.cache.Cache;
import lucee.commons.io.compress.ZipUtil;
import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogEngine;
import lucee.commons.io.log.LogUtil;
import lucee.commons.io.res.Resource;
import lucee.commons.io.res.ResourceProvider;
import lucee.commons.io.res.ResourcesImpl;
import lucee.commons.io.res.filter.ResourceFilter;
import lucee.commons.io.res.filter.ResourceNameFilter;
import lucee.commons.io.res.type.file.FileResourceProvider;
import lucee.commons.io.res.util.FileWrapper;
import lucee.commons.io.res.util.ResourceUtil;
import lucee.commons.lang.ClassException;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.StringUtil;
import lucee.commons.net.HTTPUtil;
import lucee.commons.net.IPRange;
import lucee.commons.net.URLEncoder;
import lucee.commons.net.http.HTTPEngine;
import lucee.commons.net.http.HTTPResponse;
import lucee.commons.net.http.httpclient.HTTPEngine4Impl;
import lucee.commons.security.Credentials;
import lucee.loader.engine.CFMLEngine;
import lucee.loader.engine.CFMLEngineFactory;
import lucee.loader.osgi.BundleCollection;
import lucee.loader.util.ExtensionFilter;
import lucee.runtime.PageContext;
import lucee.runtime.ai.AIEngine;
import lucee.runtime.ai.AIEngineSupport;
import lucee.runtime.cache.CacheConnection;
import lucee.runtime.cache.CacheUtil;
import lucee.runtime.cfx.CFXTagException;
import lucee.runtime.cfx.CFXTagPool;
import lucee.runtime.config.maven.MavenUpdateProvider;
import lucee.runtime.converter.ConverterException;
import lucee.runtime.converter.WDDXConverter;
import lucee.runtime.db.ClassDefinition;
import lucee.runtime.db.DataSource;
import lucee.runtime.db.DataSourceSupport;
import lucee.runtime.db.ParamSyntax;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.ExpressionException;
import lucee.runtime.exp.HTTPException;
import lucee.runtime.exp.PageException;
import lucee.runtime.exp.SecurityException;
import lucee.runtime.extension.ExtensionDefintion;
import lucee.runtime.extension.RHExtension;
import lucee.runtime.functions.other.CreateObject;
import lucee.runtime.functions.other.URLEncodedFormat;
import lucee.runtime.functions.system.IsZipFile;
import lucee.runtime.gateway.GatewayEngineImpl;
import lucee.runtime.gateway.GatewayEntry;
import lucee.runtime.gateway.GatewayEntryImpl;
import lucee.runtime.listener.AppListenerUtil;
import lucee.runtime.monitor.Monitor;
import lucee.runtime.mvn.MavenUtil;
import lucee.runtime.mvn.MavenUtil.GAVSO;
import lucee.runtime.net.proxy.ProxyData;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;
import lucee.runtime.orm.ORMConfiguration;
import lucee.runtime.orm.ORMConfigurationImpl;
import lucee.runtime.orm.ORMEngine;
import lucee.runtime.osgi.BundleBuilderFactory;
import lucee.runtime.osgi.BundleFile;
import lucee.runtime.osgi.BundleInfo;
import lucee.runtime.osgi.OSGiUtil;
import lucee.runtime.osgi.OSGiUtil.BundleDefinition;
import lucee.runtime.reflection.Reflector;
import lucee.runtime.regex.RegexFactory;
import lucee.runtime.schedule.ScheduleTask;
import lucee.runtime.schedule.ScheduleTaskImpl;
import lucee.runtime.search.SearchEngine;
import lucee.runtime.security.SecurityManager;
import lucee.runtime.security.SecurityManagerImpl;
import lucee.runtime.security.SerialNumber;
import lucee.runtime.type.Array;
import lucee.runtime.type.ArrayImpl;
import lucee.runtime.type.Collection;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Query;
import lucee.runtime.type.QueryImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.dt.TimeSpan;
import lucee.runtime.type.util.ArrayUtil;
import lucee.runtime.type.util.ComponentUtil;
import lucee.runtime.type.util.KeyConstants;
import lucee.runtime.type.util.ListUtil;
import lucee.runtime.type.util.UDFUtil;
import lucee.transformer.library.ClassDefinitionImpl;
import lucee.transformer.library.function.FunctionLibException;
import lucee.transformer.library.tag.TagLibException;

// MUST 7 check all admin._store(); in this file, should be followed by a reset

public final class ConfigAdmin {

	private static final BundleInfo[] EMPTY = new BundleInfo[0];
	private static final Set<Key> EXCLUDE_LIST;
	private static final Map<Key, Key> ARRAY_INDEX;
	private ConfigServerImpl config;
	private final Struct root;
	private Password password;
	private boolean optionalPW;


	static {
		// exclude list
		EXCLUDE_LIST = new HashSet<Key>();
		// TODO remove the one not needed
		EXCLUDE_LIST.add(KeyImpl.init("adminSalt"));
		EXCLUDE_LIST.add(KeyImpl.init("salt"));
		EXCLUDE_LIST.add(KeyImpl.init("hspw"));
		EXCLUDE_LIST.add(KeyImpl.init("adminhspw"));
		EXCLUDE_LIST.add(KeyImpl.init("pw"));
		EXCLUDE_LIST.add(KeyImpl.init("password"));
		EXCLUDE_LIST.add(KeyImpl.init("adminpassword"));

		EXCLUDE_LIST.add(KeyImpl.init("default-adminSalt"));
		EXCLUDE_LIST.add(KeyImpl.init("default-salt"));
		EXCLUDE_LIST.add(KeyImpl.init("default-hspw"));
		EXCLUDE_LIST.add(KeyImpl.init("default-adminhspw"));
		EXCLUDE_LIST.add(KeyImpl.init("default-pw"));
		EXCLUDE_LIST.add(KeyImpl.init("default-password"));
		EXCLUDE_LIST.add(KeyImpl.init("default-adminpassword"));
		// TODO does this cover everything?
		ARRAY_INDEX = new HashMap<>();
		ARRAY_INDEX.put(KeyImpl.init("resourceProviders"), KeyImpl.init("scheme"));
		ARRAY_INDEX.put(KeyImpl.init("cacheClasses"), KeyImpl.init("class"));
		ARRAY_INDEX.put(KeyImpl.init("componentMappings"), KeyImpl.init("virtual"));
		ARRAY_INDEX.put(KeyImpl.init("debugTemplates"), KeyImpl.init("id"));
		ARRAY_INDEX.put(KeyImpl.init("defaultResourceProvider"), KeyImpl.init("class"));
		ARRAY_INDEX.put(KeyImpl.init("dumpWriters"), KeyImpl.init("name"));
		ARRAY_INDEX.put(KeyImpl.init("extensions"), KeyImpl.init("id"));
		ARRAY_INDEX.put(KeyImpl.init("scheduledTasks"), KeyImpl.init("name"));
	}

	/**
	 * 
	 * @param config
	 * @param password
	 * @return returns a new instance of the class
	 * @throws IOException
	 * @throws PageException
	 */
	public static ConfigAdmin newInstance(Config config, Password password) throws IOException, PageException {
		return new ConfigAdmin((ConfigPro) config, password);
	}

	public static ConfigAdmin newInstance(Config config, Password password, boolean optionalPW) throws IOException, PageException {
		return new ConfigAdmin((ConfigPro) config, password, optionalPW);
	}

	private void checkWriteAccess() throws SecurityException {
		if (!optionalPW) ConfigUtil.checkGeneralWriteAccess(config, password);
	}

	private void checkReadAccess() throws SecurityException {
		if (!optionalPW) ConfigUtil.checkGeneralReadAccess(config, password);
	}

	/**
	 * @param password
	 * @throws SecurityException
	 * @throws IOException
	 */
	public void setPassword(Password password) throws SecurityException, IOException {
		checkWriteAccess();
		PasswordImpl.writeToStruct(root, password, false);
	}

	/*
	 * public void setVersion(double version) { setVersion(doc,version);
	 * 
	 * }
	 */

	public static void setVersion(Struct root, Version version) {
		root.setEL("version", version.getMajor() + "." + version.getMinor());

	}
	/*
	 * public void setId(String id) {
	 * 
	 * Element root=doc.getDocumentElement(); if(!StringUtil.isEmpty(root.get("id"))) return;
	 * root.setEL("id",id); try { store(config); } catch (Exception e) {} }
	 */

	/**
	 * @param contextPath
	 * @throws FunctionLibException
	 * @throws TagLibException
	 * @throws IOException
	 * @throws SAXException
	 * @throws PageException
	 * @throws BundleException
	 */
	public void removePassword(String contextPath) throws PageException, IOException, TagLibException, FunctionLibException, BundleException, SAXException {
		checkWriteAccess();
		if (contextPath == null || contextPath.length() == 0) {
			// config.setPassword(password); do nothing!
		}
		else {
			ConfigServerImpl cs = config;
			ConfigWebImpl cw = (ConfigWebImpl) cs.getConfigWeb(contextPath);
			if (cw != null) cw.updatePassword(false, cw.getPassword(), null);
		}
	}

	private ConfigAdmin(ConfigPro config, Password password) throws IOException, PageException {
		this.config = ConfigUtil.getConfigServerImpl(config);
		this.password = password;
		root = ConfigFactoryImpl.loadDocument(config, config.getConfigFile());
	}

	private ConfigAdmin(ConfigPro config, Password password, boolean optionalPW) throws IOException, PageException {
		this.config = ConfigUtil.getConfigServerImpl(config);
		this.password = password;
		root = ConfigFactoryImpl.loadDocument(config, config.getConfigFile());
		this.optionalPW = optionalPW;
	}

	public static void checkForChangesInConfigFile(Config config) {
		ConfigPro ci = (ConfigPro) config;
		if (!ci.checkForChangesInConfigFile()) return;

		Resource file = config.getConfigFile();
		long diff = file.lastModified() - ci.lastModified();
		if (diff < 10 && diff > -10) return;
		// reload
		try {
			ConfigAdmin admin = ConfigAdmin.newInstance(ci, null);
			admin.storeAndReload(false, false, true, false);
			LogUtil.log(ThreadLocalPageContext.getConfig(config), Log.LEVEL_INFO, "deploy", ConfigAdmin.class.getName(), "reloaded the configuration [" + file + "] automatically");
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
		}
	}

	protected static void _storeAndReload(ConfigPro config)
			throws PageException, ClassException, IOException, TagLibException, FunctionLibException, BundleException, ConverterException {
		ConfigAdmin admin = new ConfigAdmin(config, null, true);
		admin.storeAndReload(false, true, true, false);
	}

	protected void _storeAndReload() throws PageException, ClassException, IOException, TagLibException, FunctionLibException, BundleException, ConverterException {
		storeAndReload(false, true, true, false);
	}

	public void storeAndReload() throws PageException, ClassException, IOException, TagLibException, FunctionLibException, BundleException, ConverterException {
		storeAndReload(true, true, true, false);
	}

	public void storeAndReload(boolean checkWriteAccess, boolean store, boolean reload, boolean refreshSchedulerWhenReload)
			throws PageException, ClassException, IOException, TagLibException, FunctionLibException, BundleException, ConverterException {
		if (!checkWriteAccess && !store && !reload) return;
		if (checkWriteAccess) checkWriteAccess();
		if (store) _store();
		if (reload) _reload(refreshSchedulerWhenReload);

	}

	public void storeAndReload(boolean refreshScheduler)
			throws PageException, ClassException, IOException, TagLibException, FunctionLibException, BundleException, ConverterException {
		storeAndReload(true, true, true, refreshScheduler);
	}

	private synchronized void _cleanup() {
		removeIf("allowCompression", ConfigPro.DEFAULT_ALLOW_COMPRESSION);
		removeIf("bufferTagBodyOutput", ConfigPro.DEFAULT_BUFFER_TAG_BODY_OUTPUT);
		removeIf("developMode", ConfigPro.DEFAULT_DEVELOP_MODE);
	}

	private void removeIf(String name, Boolean expected) {
		removeIf(KeyImpl.init(name), expected);
	}

	private void removeIf(Collection.Key name, Boolean expected) {
		if (expected.equals(Caster.toBoolean(root.get(name, null), null))) root.removeEL(name);
	}

	private void _store() throws ConverterException, IOException {
		_cleanup();
		ConfigFile.write(config.getConfigFile(), root);

	}
	
	private static Object getScheduleTaskSyncToken(ConfigPro config) {
		return SystemUtil.createToken("ConfigAdmin:schedule", ResourceUtil.getNormalizedPathEL(config.getConfigFile()));
	}

	private void _reload(boolean refreshScheduler) throws PageException, ClassException, IOException, TagLibException, FunctionLibException, BundleException {

		// if(storeInMemoryData)XMLCaster.writeTo(doc,config.getConfigFile());
		CFMLEngine engine = ConfigUtil.getCFMLEngine(config);
		ConfigServerImpl cs = config;
		// we just stored (or detected) a change, so the reload must not be skipped based on the file timestamp
		ConfigFactoryImpl.reloadInstance(engine, cs, true);
		ConfigWeb[] webs = cs.getConfigWebs();
		for (ConfigWeb web: webs) {
			ConfigFactoryImpl.reloadInstance(engine, config, (ConfigWebImpl) web, true);

		}
	}

	public void setTaskMaxThreads(Integer maxThreads) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update task settings");
		Struct mail = _getRootElement("remoteClients");
		mail.setEL("maxThreads", Caster.toString(maxThreads, ""));
	}

	/**
	 * sets Mail Logger to Config
	 * 
	 * @param logFile
	 * @param level
	 * @throws PageException
	 */
	public void setMailLog(Config config, String logFile, String level) throws PageException {
		ConfigPro ci = (ConfigPro) config;
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_MAIL);

		if (!hasAccess) throw new SecurityException("no access to update mail server settings");
		ConfigUtil.getFile(config, config.getRootDirectory(), logFile, FileUtil.TYPE_FILE);

		Struct loggers = ConfigUtil.getAsStruct("loggers", root);
		Struct logger = Caster.toStruct(loggers.get(KeyConstants._mail, null), null);

		if (logger == null) {
			logger = new StructImpl(Struct.TYPE_LINKED);
			loggers.setEL(KeyConstants._mail, logger);
		}
		if ("console".equalsIgnoreCase(logFile)) {
			setLogClass(ci, logger, "appender", ci.getLogEngine().appenderClassDefintion("console"));
			setLogClass(ci, logger, "layout", ci.getLogEngine().layoutClassDefintion("pattern"));
		}
		else {
			setLogClass(ci, logger, "appender", ci.getLogEngine().appenderClassDefintion("resource"));
			setLogClass(ci, logger, "layout", ci.getLogEngine().layoutClassDefintion("classic"));
			logger.setEL("appenderArguments", "path:" + logFile);
		}
		logger.setEL("logLevel", level);
	}

	/**
	 * sets if spool is enable or not
	 * 
	 * @param spoolEnable
	 * @throws SecurityException
	 */
	public void setMailSpoolEnable(Boolean spoolEnable) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_MAIL);

		if (!hasAccess) throw new SecurityException("no access to update mail server settings");
		root.setEL("mailSpoolEnable", Caster.toString(spoolEnable, ""));
	}

	/**
	 * sets the timeout for the spooler for one job
	 * 
	 * @param timeout
	 * @throws SecurityException
	 */
	public void setMailTimeout(Integer timeout) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_MAIL);
		if (!hasAccess) throw new SecurityException("no access to update mail server settings");
		root.setEL("mailConnectionTimeout", Caster.toString(timeout, ""));
	}

	/**
	 * sets the charset for the mail
	 * 
	 * @param charset
	 * @throws SecurityException
	 */
	public void setMailDefaultCharset(String charset) throws PageException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_MAIL);
		if (!hasAccess) throw new SecurityException("no access to update mail server settings");

		if (!StringUtil.isEmpty(charset)) {
			try {
				IOUtil.checkEncoding(charset);
			}
			catch (IOException e) {
				throw Caster.toPageException(e);
			}
		}

		root.setEL("mailDefaultEncoding", charset);
	}

	/**
	 * insert or update a mailserver on system
	 * 
	 * @param hostName
	 * @param username
	 * @param password
	 * @param port
	 * @param ssl
	 * @param tls
	 * @throws PageException
	 */
	public void updateMailServer(int id, String hostName, String username, String password, int port, boolean tls, boolean ssl, long lifeTimeSpan, long idleTimeSpan,
			boolean reuseConnections) throws PageException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_MAIL);
		if (!hasAccess) throw new SecurityException("no access to update mail server settings");

		if (port < 1) port = 21;

		if (hostName == null || hostName.trim().length() == 0) throw new ExpressionException("Host (SMTP) cannot be an empty value");
		hostName = hostName.trim();

		Array children = ConfigUtil.getAsArray("mailServers", root);

		boolean checkId = id > 0;

		// Update
		Struct server = null;
		String _hostName, _username;
		for (int i = 1; i <= children.size(); i++) {
			Struct el = Caster.toStruct(children.get(i, null), null);
			if (el == null) continue;

			if (checkId) {
				if (i == id) {
					server = el;
					break;
				}
			}
			else {
				_hostName = StringUtil.emptyIfNull(Caster.toString(el.get("smtp", null)));
				_username = StringUtil.emptyIfNull(Caster.toString(el.get("username", null)));
				if (_hostName.equalsIgnoreCase(hostName) && _username.equals(StringUtil.emptyIfNull(username))) {
					server = el;
					break;
				}
			}
		}

		// Insert
		if (server == null) {
			server = new StructImpl(Struct.TYPE_LINKED);
			children.appendEL(server);
		}
		server.setEL("smtp", hostName);
		server.setEL(KeyConstants._username, username);
		server.setEL(KeyConstants._password, ConfigUtil.encrypt(password));
		server.setEL(KeyConstants._port, (port));
		server.setEL("tls", (tls));
		server.setEL("ssl", (ssl));
		server.setEL("life", (lifeTimeSpan));
		server.setEL("idle", (idleTimeSpan));
		server.setEL("reuseConnection", (reuseConnections));
	}

	/**
	 * removes a mailserver from system
	 * 
	 * @param hostName
	 * @throws SecurityException
	 */
	public void removeMailServer(String hostName, String username) throws SecurityException {
		checkWriteAccess();
		Array children = ConfigUtil.getAsArray("mailServers", root);
		Key[] keys = children.keys();
		String _hostName, _username;
		if (children.size() > 0) {
			for (int i = keys.length - 1; i >= 0; i--) {
				Key key = keys[i];
				Struct el = Caster.toStruct(children.get(key, null), null);
				if (el == null) continue;
				_hostName = Caster.toString(el.get("smtp", null), null);
				_username = Caster.toString(el.get("username", null), null);
				if (StringUtil.emptyIfNull(_hostName).equalsIgnoreCase(StringUtil.emptyIfNull(hostName))
						&& StringUtil.emptyIfNull(_username).equalsIgnoreCase(StringUtil.emptyIfNull(username))) {
					children.removeEL(key);
				}
			}
		}
	}

	public void removeLogSetting(String name) throws SecurityException {
		checkWriteAccess();
		Struct children = ConfigUtil.getAsStruct("loggers", root);
		if (children.size() > 0) {
			String _name;
			Key[] keys = children.keys();
			for (Key key: keys) {
				_name = key.getString();
				if (_name != null && _name.equalsIgnoreCase(name)) {
					children.removeEL(key);
				}
			}
		}
	}

	protected static void updateMapping(ConfigPro config, String virtual, String physical, String archive, String primary, short inspect, int inspectTemplateIntervalSlow,
			int inspectTemplateIntervalFast, boolean toplevel, int listenerMode, int listenerType, boolean listenerSingleton, boolean readonly, boolean reload)
			throws IOException, PageException, BundleException, ConverterException {
		ConfigAdmin admin = new ConfigAdmin(config, null, true);
		admin._updateMapping(virtual, physical, archive, primary, inspect, inspectTemplateIntervalSlow, inspectTemplateIntervalFast, toplevel, listenerMode, listenerType,
				listenerSingleton, readonly);
		admin.storeAndReload(false, true, false, false);
		ConfigUtil.getConfigWebIfPossible(config).resetMappings();
		admin.storeAndReload(false, false, reload, false);
	}

	protected static void updateComponentMapping(ConfigPro config, String virtual, String physical, String archive, String primary, short inspect, int inspectTemplateIntervalSlow,
			int inspectTemplateIntervalFast, boolean reload) throws IOException, PageException, BundleException, ConverterException {
		ConfigAdmin admin = new ConfigAdmin(config, null, true);
		admin._updateComponentMapping(virtual, physical, archive, primary, inspect, inspectTemplateIntervalSlow, inspectTemplateIntervalFast);
		admin.storeAndReload(false, true, false, false);
		ConfigUtil.getConfigServerImpl(config).resetComponentMappings();
		admin.storeAndReload(false, false, reload, false);
	}

	protected static void updateCustomTagMapping(ConfigPro config, String virtual, String physical, String archive, String primary, short inspect, int inspectTemplateIntervalSlow,
			int inspectTemplateIntervalFast, boolean reload) throws IOException, PageException, BundleException, ConverterException {
		ConfigAdmin admin = new ConfigAdmin(config, null, true);
		admin._updateCustomTag(virtual, physical, archive, primary, inspect, inspectTemplateIntervalSlow, inspectTemplateIntervalFast);
		admin.storeAndReload(false, true, false, false);
		ConfigUtil.getConfigServerImpl(config).resetCustomTagMappings();
		admin.storeAndReload(false, false, reload, false);
	}

	public static Array updateScheduledTask(ConfigPro config, ScheduleTask task, boolean reload) throws IOException, PageException, BundleException, ConverterException {
		synchronized (getScheduleTaskSyncToken(config)) {
			ConfigAdmin admin = new ConfigAdmin(config, null);
			admin._updateScheduledTask(task);
			admin.storeAndReload(false, true, reload, false);
			return admin._getScheduledTasks();
		}
	}

	private void _updateScheduledTask(ScheduleTask task) throws ExpressionException {
		Struct data = _getScheduledTask(task.getTask(), false);

		data.setEL(KeyConstants._name, task.getTask());
		if (task.getResource() != null) data.setEL(KeyConstants._file, task.getResource().getAbsolutePath());
		else if (data.containsKey(KeyConstants._file)) data.removeEL(KeyConstants._file);

		if (task.getStartDate() != null) data.setEL("startDate", task.getStartDate().castToString(null));
		if (task.getStartTime() != null) data.setEL("startTime", task.getStartTime().castToString(null));
		if (task.getEndDate() != null) data.setEL("endDate", task.getEndDate().castToString(null));
		else if (data.containsKey("endDate")) rem(data, "endDate");
		if (task.getEndTime() != null) data.setEL("endTime", task.getEndTime().castToString(null));
		else if (data.containsKey("endTime")) rem(data, "endTime");

		data.setEL(KeyConstants._url, task.getUrl().toExternalForm());
		data.setEL(KeyConstants._port, task.getUrl().getPort());
		data.setEL(KeyConstants._interval, task.getIntervalAsString());
		data.setEL("timeout", (int) task.getTimeout());
		Credentials c = task.getCredentials();
		if (c != null) {
			if (c.getUsername() != null) data.setEL("username", c.getUsername());
			if (c.getPassword() != null) data.setEL("password", c.getPassword());
		}
		else {
			if (data.containsKey("username")) rem(data, "username");
			if (data.containsKey("password")) rem(data, "password");
		}
		ProxyData pd = task.getProxyData();
		if (pd != null) {
			if (!StringUtil.isEmpty(pd.getServer(), true)) data.setEL("proxyHost", pd.getServer());
			else if (data.containsKey("proxyHost")) rem(data, "proxyHost");
			if (!StringUtil.isEmpty(pd.getUsername(), true)) data.setEL("proxyUser", pd.getUsername());
			else if (data.containsKey("proxyUser")) rem(data, "proxyUser");
			if (!StringUtil.isEmpty(pd.getPassword(), true)) data.setEL("proxyPassword", pd.getPassword());
			else if (data.containsKey("proxyPassword")) rem(data, "proxyPassword");
			if (pd.getPort() > 0) data.setEL("proxyPort", pd.getPort());
			else if (data.containsKey("proxyPort")) rem(data, "proxyPort");
		}
		else {
			if (data.containsKey("proxyHost")) rem(data, "proxyHost");
			if (data.containsKey("proxyUser")) rem(data, "proxyUser");
			if (data.containsKey("proxyPassword")) rem(data, "proxyPassword");
			if (data.containsKey("proxyPort")) rem(data, "proxyPort");
		}
		data.setEL("resolveUrl", task.isResolveURL());
		data.setEL("publish", task.isPublish());
		data.setEL("hidden", ((ScheduleTaskImpl) task).isHidden());
		data.setEL("readonly", ((ScheduleTaskImpl) task).isReadonly());
		data.setEL("autoDelete", ((ScheduleTaskImpl) task).isAutoDelete());
		data.setEL("unique", ((ScheduleTaskImpl) task).unique());
		if (((ScheduleTaskImpl) task).getUserAgent() != null) data.setEL("userAgent", ((ScheduleTaskImpl) task).getUserAgent());
		else if (data.containsKey("userAgent")) rem(data, "userAgent");
	}

	public static void pauseScheduledTask(ConfigPro config, String name, boolean pause, boolean throwWhenNotExist, boolean reload)
			throws PageException, IOException, ConverterException, BundleException {
		synchronized (getScheduleTaskSyncToken(config)) {
			ConfigAdmin admin = new ConfigAdmin(config, null);
			Struct data = null;
			try {
				data = admin._getScheduledTask(name, true);
			}
			catch (ExpressionException ee) {
				if (throwWhenNotExist) throw ee;
				return;
			}
			data.setEL("paused", pause);

			admin.storeAndReload(false, true, reload, false);
		}
	}

	public static void removeScheduledTask(ConfigPro config, String name, boolean reload) throws PageException, IOException, ConverterException, BundleException {
		synchronized (getScheduleTaskSyncToken(config)) {
			ConfigAdmin admin = new ConfigAdmin(config, null);
			admin._removeScheduledTask(name);
			admin.storeAndReload(false, true, reload, false);
		}
	}

	/**
	 * insert or update a mapping on system
	 * 
	 * @param virtual
	 * @param physical
	 * @param archive
	 * @param primary
	 * @param inspect
	 * @param inspectTemplateIntervalSlow
	 * @param inspectTemplateIntervalFast
	 * @param toplevel
	 * @param listenerMode
	 * @param listenerType
	 * @param readOnly
	 * @throws ExpressionException
	 * @throws SecurityException
	 */
	public void updateMapping(String virtual, String physical, String archive, String primary, short inspect, int inspectTemplateIntervalSlow, int inspectTemplateIntervalFast,
			boolean toplevel, int listenerMode, int listenerType, Boolean listenerSingleton, boolean readOnly) throws ExpressionException, SecurityException {
		checkWriteAccess();
		_updateMapping(virtual, physical, archive, primary, inspect, inspectTemplateIntervalSlow, inspectTemplateIntervalFast, toplevel, listenerMode, listenerType,
				listenerSingleton, readOnly);
	}

	private void _updateMaven(GAVSO mvnEntry) throws PageException {
		Struct javasettings = _getRootElement("javasettings");
		Array maven = ConfigUtil.getAsArray(config, javasettings, false, "maven", "mvn");

		// update
		GAVSO ex;
		Struct sct;
		Iterator<Object> it = maven.valueIterator();
		Version exVersion, newVersion;

		while (it.hasNext()) {
			sct = Caster.toStruct(it.next());
			ex = MavenUtil.toGAVSO(sct);

			// same GAV
			if (ex.equals(mvnEntry)) {
				LogUtil.logx(config, Log.LEVEL_INFO, "config", "Maven endpoint [" + mvnEntry + "] already exists", "deploy", "application");
				return;
			}

			// same GA, but different V
			if (ex.same(mvnEntry)) {
				newVersion = OSGiUtil.toVersion(mvnEntry.v, null);
				if (newVersion == null) {
					LogUtil.logx(config, Log.LEVEL_WARN, "config", "Skipping update for [" + mvnEntry + "], invalid version format", "deploy", "application");
					return;
				}

				try {
					exVersion = OSGiUtil.toVersion(ex.v);
				}
				catch (BundleException e) {
					throw Caster.toPageException(e);
				}

				// new version is bigger
				int com = OSGiUtil.compare(newVersion, exVersion);
				if (com > 0) {
					LogUtil.logx(config, Log.LEVEL_INFO, "config", "Upgrading Maven endpoint from [" + ex + "] to [" + mvnEntry + "]", "deploy", "application");
					sct.set(KeyConstants._version, mvnEntry.v);
				}
				else if (com == 0) {
					LogUtil.logx(config, Log.LEVEL_INFO, "config", "version [" + ex + "] already installed", "deploy", "application");
				}
				else {
					LogUtil.logx(config, Log.LEVEL_INFO, "config", "Skipping downgrade for [" + ex + "],newer version already installed", "deploy", "application");
				}
				return;
			}
		}

		maven.append(mvnEntry.populate(new StructImpl(Struct.TYPE_LINKED)));
	}

	private void _removeMaven(MavenUtil.GAVSO gavso) {
		// MUST not sure if we really should remove them
	}

	private void _updateMapping(String virtual, String physical, String archive, String primary, short inspect, int inspectTemplateIntervalSlow, int inspectTemplateIntervalFast,
			boolean toplevel, int listenerMode, int listenerType, Boolean listenerSingleton, boolean readOnly) throws ExpressionException, SecurityException {

		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_MAPPING);
		virtual = virtual.trim();
		if (physical == null) physical = "";
		else physical = physical.trim();
		if (archive == null) archive = "";
		else archive = archive.trim();
		primary = primary.trim();
		if (!hasAccess) throw new SecurityException("no access to update mappings");

		// check virtual
		if (virtual == null || virtual.length() == 0) throw new ExpressionException("virtual path cannot be an empty value");
		virtual = virtual.replace('\\', '/');

		if (!virtual.equals("/") && virtual.endsWith("/")) virtual = virtual.substring(0, virtual.length() - 1);

		if (virtual.charAt(0) != '/') throw new ExpressionException("virtual path must start with [/]");
		boolean isArchive = primary.equalsIgnoreCase("archive");

		if ((physical.length() + archive.length()) == 0) throw new ExpressionException("physical or archive must have a value");

		if (isArchive && archive.length() == 0) isArchive = false;

		if (!isArchive && archive.length() > 0 && physical.length() == 0) isArchive = true;

		Struct children = ConfigUtil.getAsStruct("mappings", root);
		Key[] keys = children.keys();
		Struct el = null;
		for (Key key: keys) {
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			String v = key.getString();
			if (!StringUtil.isEmpty(v)) {
				if (!v.equals("/") && v.endsWith("/")) v = v.substring(0, v.length() - 1);

				if (v.equals(virtual)) {
					el = tmp;
					el.remove("trusted");
					break;
				}
			}
		}

		// create element if necessary
		boolean update = el != null;
		if (el == null) {
			el = new StructImpl(Struct.TYPE_LINKED);
			children.setEL(virtual, el);
		}

		// physical
		if (physical.length() > 0) {
			el.setEL("physical", physical);
		}
		else if (el.containsKey("physical")) {
			el.remove("physical");
		}

		// archive
		if (archive.length() > 0) {
			el.setEL("archive", archive);
		}
		else if (el.containsKey("archive")) {
			el.remove("archive");
		}

		// primary
		el.setEL("primary", isArchive ? "archive" : "physical");

		// listener-type
		String type = ConfigUtil.toListenerType(listenerType, null);
		if (type != null) {
			el.setEL("listenerType", type);
		}
		else if (el.containsKey("listenerType")) {
			el.remove("listenerType");
		}

		// listener-mode
		String mode = ConfigUtil.toListenerMode(listenerMode, null);
		if (mode != null) {
			el.setEL("listenerMode", mode);
		}
		else if (el.containsKey("listenerMode")) {
			el.remove("listenerMode");
		}

		// listener-singleton
		if (listenerSingleton != null) {
			el.setEL("listenerSingleton", listenerSingleton);
		}
		else if (el.containsKey("listenerSingleton")) {
			el.remove("listenerSingleton");
		}

		// others
		String str = ConfigUtil.inspectTemplate(inspect, "");
		if (!StringUtil.isEmpty(str)) el.setEL("inspectTemplate", str);
		else el.removeEL(KeyImpl.init("inspectTemplate"));
		if (ConfigPro.INSPECT_INTERVAL_SLOW != inspectTemplateIntervalSlow && ConfigPro.INSPECT_INTERVAL_UNDEFINED != inspectTemplateIntervalSlow)
			el.setEL("inspectTemplateIntervalSlow", Caster.toString(inspectTemplateIntervalSlow, ""));
		else el.removeEL(KeyImpl.init("inspectTemplateIntervalSlow"));
		if (ConfigPro.INSPECT_INTERVAL_FAST != inspectTemplateIntervalFast && ConfigPro.INSPECT_INTERVAL_UNDEFINED != inspectTemplateIntervalFast)
			el.setEL("inspectTemplateIntervalFast", Caster.toString(inspectTemplateIntervalFast, ""));
		else el.removeEL(KeyImpl.init("inspectTemplateIntervalFast"));

		el.setEL("topLevel", Caster.toString(toplevel));
		el.setEL("readOnly", Caster.toString(readOnly));

		// set / to the end
		if (!update) {
			children = ConfigUtil.getAsStruct("mappings", root);
			keys = children.keys();
			for (Key key: keys) {
				Struct tmp = Caster.toStruct(children.get(key, null), null);
				if (tmp == null) continue;

				String v = key.getString();

				if (v != null && v.equals("/")) {
					children.removeEL(key);
					children.setEL(v, tmp);
					return;
				}

			}
		}
		config.resetMappings();
	}

	public void updateRestMapping(String virtual, String physical, boolean _default) throws ExpressionException, SecurityException {
		checkWriteAccess();
		boolean hasAccess = true;
		virtual = virtual.trim();
		physical = physical.trim();
		if (!hasAccess) throw new SecurityException("no access to update REST mapping");

		// check virtual
		if (virtual == null || virtual.length() == 0) throw new ExpressionException("virtual path cannot be an empty value");
		virtual = virtual.replace('\\', '/');
		if (virtual.equals("/")) throw new ExpressionException("virtual path cannot be /");

		if (virtual.endsWith("/")) virtual = virtual.substring(0, virtual.length() - 1);

		if (virtual.charAt(0) != '/') virtual = "/" + virtual;

		if ((physical.length()) == 0) throw new ExpressionException("physical path cannot be an empty value");

		Struct rest = _getRootElement("rest");
		Array children = ConfigUtil.getAsArray("mapping", rest);

		// remove existing default
		if (_default) {
			for (int i = 1; i <= children.size(); i++) {
				Struct tmp = Caster.toStruct(children.get(i, null), null);
				if (tmp == null) continue;

				if (Caster.toBooleanValue(tmp.get("default", null), false)) tmp.setEL("default", "false");
			}
		}

		// Update
		String v;
		Struct el = null;
		for (int i = 1; i <= children.size(); i++) {
			Struct tmp = Caster.toStruct(children.get(i, null), null);
			if (tmp == null) continue;

			v = ConfigUtil.getAsString("virtual", tmp, null);
			if (v != null && v.equals(virtual)) {
				el = tmp;
			}
		}

		// Insert
		if (el == null) {
			el = new StructImpl(Struct.TYPE_LINKED);
			children.appendEL(el);
		}

		el.setEL("virtual", virtual);
		el.setEL("physical", physical);
		el.setEL("default", Caster.toString(_default));
	}

	/**
	 * delete a mapping on system
	 * 
	 * @param virtual
	 * @throws ExpressionException
	 * @throws SecurityException
	 */
	public void removeMapping(String virtual) throws ExpressionException, SecurityException {
		checkWriteAccess();
		_removeMapping(virtual);
	}

	public void _removeMapping(String virtual) throws ExpressionException {
		// check parameters
		if (virtual == null || virtual.length() == 0) throw new ExpressionException("virtual path cannot be an empty value");
		virtual = virtual.replace('\\', '/');

		if (!virtual.equals("/") && virtual.endsWith("/")) virtual = virtual.substring(0, virtual.length() - 1);
		if (virtual.charAt(0) != '/') throw new ExpressionException("virtual path must start with [/]");

		Struct children = ConfigUtil.getAsStruct("mappings", root);
		Key[] keys = children.keys();
		for (Key key: keys) {
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			String v = key.getString();
			if (v != null) {
				if (!v.equals("/") && v.endsWith("/")) v = v.substring(0, v.length() - 1);
				if (v != null && v.equals(virtual)) {
					children.removeEL(key);
				}
			}
		}
	}

	public void removeRestMapping(String virtual) throws ExpressionException, SecurityException {
		checkWriteAccess();
		// check parameters
		if (virtual == null || virtual.length() == 0) throw new ExpressionException("virtual path cannot be an empty value");
		virtual = virtual.replace('\\', '/');
		if (virtual.equals("/")) throw new ExpressionException("virtual path cannot be /");

		if (virtual.endsWith("/")) virtual = virtual.substring(0, virtual.length() - 1);
		if (virtual.charAt(0) != '/') virtual = "/" + virtual;

		Array children = ConfigUtil.getAsArray("rest", "mapping", root);
		Key[] keys = children.keys();
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			String v = ConfigUtil.getAsString("virtual", tmp, null);
			if (v != null) {
				if (!v.equals("/") && v.endsWith("/")) v = v.substring(0, v.length() - 1);
				if (v != null && v.equals(virtual)) {
					children.removeEL(key);
				}
			}
		}
	}

	/**
	 * delete a customtagmapping on system
	 * 
	 * @param virtual
	 * @throws SecurityException
	 */
	public void removeCustomTag(String virtual) throws SecurityException {
		checkWriteAccess();

		Array mappings = ConfigUtil.getAsArray(config, root, true, KeyConstants._virtual, KeyConstants._physical, false, "customTagMappings", "customTagPaths");
		Key[] keys = mappings.keys();
		Struct data;
		String v;
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			data = Caster.toStruct(mappings.get(key, null), null);
			if (data == null) continue;
			v = createVirtual(config, data);

			if (virtual.equals(v)) {
				mappings.removeEL(key);
			}
		}
	}

	private void _removeScheduledTask(String name) throws ExpressionException {
		Array tasks = ConfigUtil.getAsArray("scheduledTasks", root);
		Key[] keys = tasks.keys();
		Struct data;
		String n;
		Boolean exist = false;
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			data = Caster.toStruct(tasks.get(key, null), null);
			if (data == null) continue;
			n = Caster.toString(data.get(KeyConstants._name, null), null);

			if (name.equals(n)) {
				exist = true;
				tasks.removeEL(key);
			}
		}
		if (!exist) throw new ExpressionException("can't delete schedule task [ " + name + " ], task doesn't exist");
	}

	public void removeComponentMapping(String virtual) throws SecurityException {
		checkWriteAccess();

		Array mappings = ConfigUtil.getAsArray(config, root, true, KeyConstants._virtual, KeyConstants._physical, false, "componentMappings", "componentPaths");
		Key[] keys = mappings.keys();
		Struct data;
		String v;
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			data = Caster.toStruct(mappings.get(key, null), null);
			if (data == null) continue;
			v = createVirtual(config, data);

			if (virtual.equals(v)) {
				mappings.removeEL(key);
			}
		}
	}

	/**
	 * insert or update a mapping for Custom Tag
	 * 
	 * @param virtual
	 * @param physical
	 * @param archive
	 * @param primary
	 * @param inspect
	 * @param inspectTemplateIntervalSlow
	 * @param inspectTemplateIntervalFast
	 * @throws ExpressionException
	 * @throws SecurityException
	 */
	public void updateCustomTag(String virtual, String physical, String archive, String primary, short inspect, int inspectTemplateIntervalSlow, int inspectTemplateIntervalFast)
			throws ExpressionException, SecurityException {
		checkWriteAccess();
		_updateCustomTag(virtual, physical, archive, primary, inspect, inspectTemplateIntervalSlow, inspectTemplateIntervalFast);
	}

	private void _updateCustomTag(String virtual, String physical, String archive, String primary, short inspect, int inspectTemplateIntervalSlow, int inspectTemplateIntervalFast)
			throws ExpressionException, SecurityException {
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_CUSTOM_TAG);
		if (!hasAccess) throw new SecurityException("no access to change custom tag settings");
		if (physical == null) physical = "";
		if (archive == null) archive = "";

		// virtual="/custom-tag";
		if (StringUtil.isEmpty(virtual)) virtual = createVirtual(physical, archive);

		boolean isArchive = primary.equalsIgnoreCase("archive");
		if (isArchive && archive.length() == 0) {
			throw new ExpressionException("archive must have a value when primary has value archive");
		}
		if (!isArchive && physical.length() == 0) {
			throw new ExpressionException("physical must have a value when primary has value physical");
		}

		Array mappings = ConfigUtil.getAsArray(config, root, true, KeyConstants._virtual, KeyConstants._physical, false, "customTagMappings", "customTagPaths");
		Key[] keys = mappings.keys();
		// Update
		String v;
		// Element[] children = ConfigWebFactory.getChildren(mappings, "mapping");
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			Struct el = Caster.toStruct(mappings.get(key, null), null);
			if (el == null) continue;
			v = createVirtual(config, el);
			if (virtual.equals(v)) {
				el.setEL("virtual", v);
				el.setEL("physical", physical);
				el.setEL("archive", archive);
				el.setEL("primary", primary.equalsIgnoreCase("archive") ? "archive" : "physical");
				String str = ConfigUtil.inspectTemplate(inspect, "");
				if (!StringUtil.isEmpty(str)) el.setEL("inspectTemplate", str);
				else el.removeEL(KeyImpl.init("inspectTemplate"));
				if (ConfigPro.INSPECT_INTERVAL_SLOW != inspectTemplateIntervalSlow && ConfigPro.INSPECT_INTERVAL_UNDEFINED != inspectTemplateIntervalSlow)
					el.setEL("inspectTemplateIntervalSlow", Caster.toString(inspectTemplateIntervalSlow, ""));
				else el.removeEL(KeyImpl.init("inspectTemplateIntervalSlow"));
				if (ConfigPro.INSPECT_INTERVAL_FAST != inspectTemplateIntervalFast && ConfigPro.INSPECT_INTERVAL_UNDEFINED != inspectTemplateIntervalFast)
					el.setEL("inspectTemplateIntervalFast", Caster.toString(inspectTemplateIntervalFast, ""));
				else el.removeEL(KeyImpl.init("inspectTemplateIntervalFast"));

				el.removeEL(KeyImpl.init("trusted"));
				return;
			}
		}

		// Insert
		Struct el = new StructImpl(Struct.TYPE_LINKED);
		mappings.appendEL(el);
		if (physical.length() > 0) el.setEL("physical", physical);
		if (archive.length() > 0) el.setEL("archive", archive);
		el.setEL("primary", primary.equalsIgnoreCase("archive") ? "archive" : "physical");

		String str = ConfigUtil.inspectTemplate(inspect, "");
		if (!StringUtil.isEmpty(str)) el.setEL("inspectTemplate", ConfigUtil.inspectTemplate(inspect, ""));
		if (ConfigPro.INSPECT_INTERVAL_SLOW != inspectTemplateIntervalSlow && ConfigPro.INSPECT_INTERVAL_UNDEFINED != inspectTemplateIntervalSlow)
			el.setEL("inspectTemplateIntervalSlow", Caster.toString(inspectTemplateIntervalSlow, ""));
		if (ConfigPro.INSPECT_INTERVAL_FAST != inspectTemplateIntervalFast && ConfigPro.INSPECT_INTERVAL_UNDEFINED != inspectTemplateIntervalFast)
			el.setEL("inspectTemplateIntervalFast", Caster.toString(inspectTemplateIntervalFast, ""));
		el.setEL("virtual", StringUtil.isEmpty(virtual) ? createVirtual(config, el) : virtual);

		config.resetCustomTagMappings();
	}

	private Struct _getScheduledTask(String name, boolean throwWhenNotExist) throws ExpressionException {
		Array scheduledTasks = ConfigUtil.getAsArray("scheduledTasks", root);
		Key[] keys = scheduledTasks.keys();
		// Update
		Struct data = null;
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			Struct tmp = Caster.toStruct(scheduledTasks.get(key, null), null);
			if (tmp == null) continue;

			String n = Caster.toString(tmp.get(KeyConstants._name, null), null);
			if (name.equalsIgnoreCase(n)) {
				data = tmp;
				break;
			}
		}

		// Insert
		if (data == null) {
			if (throwWhenNotExist) throw new ExpressionException("scheduled task [" + name + "] does not exist!");
			data = new StructImpl(Struct.TYPE_LINKED);
			scheduledTasks.appendEL(data);
		}
		return data;
	}

	private Array _getScheduledTasks() {
		return ConfigUtil.getAsArray("scheduledTasks", root);
	}

	public void updateComponentMapping(String virtual, String physical, String archive, String primary, short inspect, int inspectTemplateIntervalSlow,
			int inspectTemplateIntervalFast) throws ExpressionException, SecurityException {
		checkWriteAccess();
		_updateComponentMapping(virtual, physical, archive, primary, inspect, inspectTemplateIntervalSlow, inspectTemplateIntervalFast);
	}

	private void _updateComponentMapping(String virtual, String physical, String archive, String primary, short inspect, int inspectTemplateIntervalSlow,
			int inspectTemplateIntervalFast) throws ExpressionException {
		primary = primary.equalsIgnoreCase("archive") ? "archive" : "physical";
		if (physical == null) physical = "";
		else physical = physical.trim();

		if (archive == null) archive = "";
		else archive = archive.trim();

		boolean isArchive = primary.equalsIgnoreCase("archive");
		if (isArchive && archive.length() == 0) {
			throw new ExpressionException("archive must have a value when primary has value archive");
		}
		if (!isArchive && physical.length() == 0) {
			throw new ExpressionException("physical must have a value when primary has value physical");
		}

		Array componentMappings = ConfigUtil.getAsArray(config, root, true, KeyConstants._virtual, KeyConstants._physical, false, "componentMappings", "componentPaths");
		Key[] keys = componentMappings.keys();
		Struct el;

		// Update
		String v;
		Struct data;
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			data = Caster.toStruct(componentMappings.get(key, null), null);
			if (data == null) continue;

			v = createVirtual(config, data);

			if (virtual.equals(v)) {
				data.setEL("virtual", v);
				data.setEL("physical", physical);
				data.setEL("archive", archive);
				data.setEL("primary", primary.equalsIgnoreCase("archive") ? "archive" : "physical");
				String str = ConfigUtil.inspectTemplate(inspect, "");
				if (!StringUtil.isEmpty(str)) data.setEL("inspectTemplate", str);
				else data.removeEL(KeyImpl.init("inspectTemplate"));
				if (ConfigPro.INSPECT_INTERVAL_SLOW != inspectTemplateIntervalSlow && ConfigPro.INSPECT_INTERVAL_UNDEFINED != inspectTemplateIntervalSlow)
					data.setEL("inspectTemplateIntervalSlow", Caster.toString(inspectTemplateIntervalSlow, ""));
				else data.removeEL(KeyImpl.init("inspectTemplateIntervalSlow"));
				if (ConfigPro.INSPECT_INTERVAL_FAST != inspectTemplateIntervalFast && ConfigPro.INSPECT_INTERVAL_UNDEFINED != inspectTemplateIntervalFast)
					data.setEL("inspectTemplateIntervalFast", Caster.toString(inspectTemplateIntervalFast, ""));
				else data.removeEL(KeyImpl.init("inspectTemplateIntervalFast"));
				data.removeEL(KeyImpl.init("trusted"));
				return;
			}
		}

		// Insert
		el = new StructImpl(Struct.TYPE_LINKED);
		componentMappings.appendEL(el);
		if (physical.length() > 0) el.setEL("physical", physical);
		if (archive.length() > 0) el.setEL("archive", archive);
		el.setEL("primary", primary.equalsIgnoreCase("archive") ? "archive" : "physical");
		String str = ConfigUtil.inspectTemplate(inspect, "");
		if (!StringUtil.isEmpty(str)) el.setEL("inspectTemplate", ConfigUtil.inspectTemplate(inspect, ""));
		if (ConfigPro.INSPECT_INTERVAL_SLOW != inspectTemplateIntervalSlow && ConfigPro.INSPECT_INTERVAL_UNDEFINED != inspectTemplateIntervalSlow)
			el.setEL("inspectTemplateIntervalSlow", Caster.toString(inspectTemplateIntervalSlow, ""));
		if (ConfigPro.INSPECT_INTERVAL_FAST != inspectTemplateIntervalFast && ConfigPro.INSPECT_INTERVAL_UNDEFINED != inspectTemplateIntervalFast)
			el.setEL("inspectTemplateIntervalFast", Caster.toString(inspectTemplateIntervalFast, ""));
		el.setEL("virtual", StringUtil.isEmpty(virtual) ? createVirtual(config, el) : virtual);
		config.resetComponentMappings();
	}

	public static String createVirtual(Config config, Struct data) {
		String str = ConfigFactoryImpl.getAttr(config, data, "virtual");
		if (!StringUtil.isEmpty(str)) return str;
		return createVirtual(ConfigFactoryImpl.getAttr(config, data, "physical"), ConfigFactoryImpl.getAttr(config, data, "archive"));
	}

	public static String createVirtual(String physical, String archive) {
		return "/" + MD5.getDigestAsString(physical + ":" + archive, "");
	}

	public void updateJar(Resource resJar) throws IOException, BundleException {
		updateJar(config, resJar, true);
	}

	public static void updateJar(Config config, Resource resJar, boolean reloadWhenClassicJar) throws IOException, BundleException {
		BundleFile bf = BundleFile.getInstance(resJar);

		// resJar is a bundle
		if (bf.isBundle()) {
			bf = installBundle(config, bf);
			OSGiUtil.loadBundle(bf);
			return;
		}

		Resource lib = ((ConfigPro) config).getLibraryDirectory();
		if (!lib.exists()) lib.mkdir();
		Resource fileLib = lib.getRealResource(resJar.getName());

		// if there is an existing, has the file changed?
		if (fileLib.length() != resJar.length()) {
			IOUtil.closeEL(config.getClassLoader());
			ResourceUtil.copy(resJar, fileLib);
			// NEXT if (reloadWhenClassicJar) ConfigUtil.reloadLib(config);
		}
	}

	/*
	 * important! returns null when not a bundle!
	 */
	static BundleFile installBundle(Config config, Resource resJar, String extVersion, boolean convert2bundle) throws IOException, BundleException {

		BundleFile bf = BundleFile.getInstance(resJar);

		// resJar is a bundle
		if (bf.isBundle()) {
			return installBundle(config, bf);
		}

		if (!convert2bundle) return null;

		// name
		String name = bf.getSymbolicName();
		if (StringUtil.isEmpty(name)) name = BundleBuilderFactory.createSymbolicName(resJar);

		// version
		Version version = bf.getVersion();
		if (version == null) version = OSGiUtil.toVersion(extVersion);

		LogUtil.log(ThreadLocalPageContext.getConfig(config), Log.LEVEL_INFO, ConfigAdmin.class.getName(), "failed to load [" + resJar + "] as OSGi Bundle");
		BundleBuilderFactory bbf = new BundleBuilderFactory(resJar, name);
		bbf.setVersion(version);
		bbf.setIgnoreExistingManifest(false);
		bbf.build();

		bf = BundleFile.getInstance(resJar);
		LogUtil.log(ThreadLocalPageContext.getConfig(config), Log.LEVEL_INFO, ConfigAdmin.class.getName(), "converted  [" + resJar + "] to an OSGi Bundle");
		return installBundle(config, bf);
	}

	private static BundleFile installBundle(Config config, BundleFile bf) throws IOException, BundleException {

		// does this bundle already exists
		BundleFile _bf = OSGiUtil.getBundleFile(bf.getSymbolicName(), bf.getVersion(), null, null, false, null);
		if (_bf != null) return _bf;

		CFMLEngine engine = CFMLEngineFactory.getInstance();
		CFMLEngineFactory factory = engine.getCFMLEngineFactory();

		// copy to jar directory
		File jar = new File(factory.getBundleDirectory(), bf.getSymbolicName() + "-" + bf.getVersion().toString() + (".jar"));
		OSGiUtil.writeBundleAtomic(bf.getInputStream(), jar, true);
		return BundleFile.getInstance(jar);
	}

	/**
	 * 
	 * @param config
	 * @param is
	 * @param name
	 * @param extensionVersion if given jar is no bundle the extension version is used for the bundle
	 *            created
	 * @param closeStream
	 * @return
	 * @throws IOException
	 * @throws BundleException
	 */
	static Bundle updateBundle(Config config, InputStream is, String name, String extensionVersion, boolean closeStream) throws IOException, BundleException {
		Object obj = installBundle(config, is, name, extensionVersion, closeStream, false);
		if (!(obj instanceof BundleFile)) throw new BundleException("input is not an OSGi Bundle.");

		BundleFile bf = (BundleFile) obj;
		return OSGiUtil.loadBundle(bf);
	}

	/**
	 * @param config
	 * @param is
	 * @param name
	 * @param extensionVersion
	 * @param closeStream
	 * @param convert2bundle
	 * @return return the Bundle File or the file in case it is not a bundle.
	 * @throws IOException
	 * @throws BundleException
	 */
	public static Object installBundle(Config config, InputStream is, String name, String extensionVersion, boolean closeStream, boolean convert2bundle)
			throws IOException, BundleException {
		Resource tmp = SystemUtil.getTempDirectory().getRealResource(name);
		OutputStream os = tmp.getOutputStream();
		IOUtil.copy(is, os, closeStream, true);

		BundleFile bf = installBundle(config, tmp, extensionVersion, convert2bundle);
		if (bf != null) {
			tmp.delete();
			return bf;
		}
		return tmp;
	}

	static void updateJar(Config config, InputStream is, String name, boolean closeStream) throws IOException, BundleException {
		Resource tmp = SystemUtil.getTempDirectory().getRealResource(name);
		try {
			IOUtil.copy(is, tmp, closeStream);
			updateJar(config, tmp, true);
		}
		finally {
			tmp.delete();
		}
	}

	/**
	 * insert or update a Java CFX Tag
	 * 
	 * @param name
	 * @param cd
	 * @throws PageException
	 */
	public void updateJavaCFX(String name, ClassDefinition cd) throws PageException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_CFX_SETTING);

		if (!hasAccess) throw new SecurityException("no access to change cfx settings");

		if (name == null || name.length() == 0) throw new ExpressionException("class name can't be an empty value");

		Struct cfxs = ConfigUtil.getAsStruct("cfx", root);
		Key[] keys = cfxs.keys();
		// Update
		for (Key key: keys) {
			String n = key.getString();

			if (n != null && n.equalsIgnoreCase(name)) {
				Struct data = Caster.toStruct(cfxs.get(key, null), null);
				if (data == null) continue;
				if (!"java".equalsIgnoreCase(ConfigUtil.getAsString("type", data, ""))) throw new ExpressionException("there is already a c++ cfx tag with this name");
				setClass(data, CustomTag.class, "", cd);
				data.setEL("type", "java");
				return;
			}
		}

		// Insert
		Struct el = new StructImpl(Struct.TYPE_LINKED);
		cfxs.setEL(name, el);
		setClass(el, CustomTag.class, "", cd);
		el.setEL("type", "java");
	}

	public void verifyCFX(String name) throws PageException {
		CFXTagPool pool = config.getCFXTagPool();
		CustomTag ct = null;
		try {
			ct = pool.getCustomTag(name);
		}
		catch (CFXTagException e) {
			throw Caster.toPageException(e);
		}
		finally {
			if (ct != null) pool.releaseCustomTag(ct);
		}

	}

	public void verifyJavaCFX(String name, ClassDefinition cd) throws PageException {
		try {
			Class clazz = cd.getClazz();
			if (!Reflector.isInstaneOf(clazz, CustomTag.class, false))
				throw new ExpressionException("class [" + cd + "] must implement interface [" + CustomTag.class.getName() + "]");
		}
		catch (ClassException e) {
			throw Caster.toPageException(e);
		}
		catch (BundleException e) {
			throw Caster.toPageException(e);
		}

		if (StringUtil.startsWithIgnoreCase(name, "cfx_")) name = name.substring(4);
		if (StringUtil.isEmpty(name)) throw new ExpressionException("class name can't be an empty value");
	}

	/**
	 * remove a CFX Tag
	 * 
	 * @param name
	 * @throws ExpressionException
	 * @throws SecurityException
	 */
	public void removeCFX(String name) throws ExpressionException, SecurityException {
		checkWriteAccess();
		// check parameters
		if (name == null || name.length() == 0) throw new ExpressionException("name for CFX Tag can be an empty value");

		Struct cfxs = ConfigUtil.getAsStruct("cfx", root);
		Key[] keys = cfxs.keys();
		for (Key key: keys) {
			String n = key.getString();
			if (n != null && n.equalsIgnoreCase(name)) {
				cfxs.removeEL(key);
			}
		}
	}

	/**
	 * update or insert new database connection
	 * 
	 * @param id
	 * @param bundleName
	 * @param bundleVersion
	 * @param name
	 * @param newName
	 * @param cd
	 * @param dsn
	 * @param username
	 * @param password
	 * @param host
	 * @param database
	 * @param port
	 * @param connectionLimit
	 * @param idleTimeout
	 * @param liveTimeout
	 * @param metaCacheTimeout
	 * @param blob
	 * @param clob
	 * @param allow
	 * @param validate
	 * @param storage
	 * @param timezone
	 * @param custom
	 * @param dbdriver
	 * @param paramSyntax
	 * @param literalTimestampWithTSOffset
	 * @param alwaysSetTimeout
	 * @param requestExclusive
	 * @param alwaysResetConnections
	 * 
	 * @throws PageException
	 */
	public void updateDataSource(String id, String bundleName, String bundleVersion, String name, String newName, ClassDefinition cd, String dsn, String username, String password,
			String host, String database, int port, int connectionLimit, int idleTimeout, int liveTimeout, int minIdle, int maxIdle, long metaCacheTimeout, boolean blob,
			boolean clob, int allow, boolean validate, boolean storage, String timezone, Struct custom, String dbdriver, ParamSyntax paramSyntax,
			boolean literalTimestampWithTSOffset, boolean alwaysSetTimeout, boolean requestExclusive, boolean alwaysResetConnections) throws PageException {

		checkWriteAccess();
		SecurityManager sm = config.getSecurityManager();
		short access = sm.getAccess(SecurityManager.TYPE_DATASOURCE);
		boolean hasAccess = true;
		boolean hasInsertAccess = true;
		int maxLength = 0;

		if (access == SecurityManager.VALUE_YES) hasAccess = true;
		else if (access == SecurityManager.VALUE_NO) hasAccess = false;
		else if (access >= SecurityManager.VALUE_1 && access <= SecurityManager.VALUE_10) {
			int existingLength = getDatasourceLength(config);
			maxLength = access - SecurityManager.NUMBER_OFFSET;
			hasInsertAccess = maxLength > existingLength;
		}
		if (!hasAccess) throw new SecurityException("no access to update datasource connections");

		// check parameters
		if (name == null || name.length() == 0) throw new ExpressionException("name can't be an empty value");

		Struct children = ConfigUtil.getAsStruct("dataSources", root);
		Key[] keys = children.keys();

		boolean isUpdate = false;
		boolean isNameUpdate = !StringUtil.isEmpty(newName) && !newName.equals(name);
		Struct el = new StructImpl(Struct.TYPE_LINKED);

		for (Key key: keys) {

			if (key.getString().equalsIgnoreCase(name)) {
				Struct tmp = Caster.toStruct(children.get(key, null), null);
				if (tmp == null) continue;
				el = tmp;
				isUpdate = true;
				if (password.equalsIgnoreCase("****************")) password = ConfigUtil.getAsString("password", el, null);

				if (isNameUpdate) el.setEL("name", newName);
				setClass(el, null, "", cd);

				if (!StringUtil.isEmpty(id)) el.setEL(KeyConstants._id, id);
				else if (el.containsKey(KeyConstants._id)) el.removeEL(KeyConstants._id);

				if (!StringUtil.isEmpty(bundleName)) el.setEL(KeyConstants._bundleName, bundleName);

				if (!StringUtil.isEmpty(bundleVersion)) el.setEL(KeyConstants._bundleVersion, bundleVersion);

				el.setEL(KeyConstants._dsn, dsn);
				el.setEL(KeyConstants._username, username);
				el.setEL(KeyConstants._password, ConfigUtil.encrypt(password));

				el.setEL(KeyConstants._host, host);
				if (!StringUtil.isEmpty(timezone)) el.setEL(KeyConstants._timezone, timezone);
				else if (el.containsKey(KeyConstants._timezone)) el.removeEL(KeyConstants._timezone);
				el.setEL(KeyConstants._database, database);
				el.setEL(KeyConstants._port, Caster.toString(port));
				el.setEL(KeyConstants._connectionLimit, Caster.toString(connectionLimit));
				el.setEL(KeyConstants._connectionTimeout, Caster.toString(idleTimeout));
				el.setEL(KeyConstants._liveTimeout, Caster.toString(liveTimeout));
				if (minIdle > 0) el.setEL("minIdle", Caster.toString(minIdle));
				else if (el.containsKey("minIdle")) el.removeEL(KeyImpl.init("minIdle"));
				if (maxIdle > 0) el.setEL("maxIdle", Caster.toString(maxIdle));
				else if (el.containsKey("maxIdle")) el.removeEL(KeyImpl.init("maxIdle"));
				el.setEL(KeyConstants._metaCacheTimeout, Caster.toString(metaCacheTimeout));
				el.setEL(KeyConstants._blob, Caster.toString(blob));
				el.setEL(KeyConstants._clob, Caster.toString(clob));
				el.setEL(KeyConstants._allow, Caster.toString(allow));
				el.setEL(KeyConstants._validate, Caster.toString(validate));
				el.setEL(KeyConstants._storage, Caster.toString(storage));
				el.setEL(KeyConstants._custom, custom);

				if (!StringUtil.isEmpty(dbdriver)) el.setEL("dbdriver", Caster.toString(dbdriver));

				// Param Syntax
				el.setEL("paramDelimiter", (paramSyntax.getDelimiter()));
				el.setEL("paramLeadingDelimiter", (paramSyntax.getLeadingDelimiter()));
				el.setEL("paramSeparator", (paramSyntax.getSeparator()));

				if (literalTimestampWithTSOffset) el.setEL("literalTimestampWithTSOffset", "true");
				else if (el.containsKey("literalTimestampWithTSOffset")) el.removeEL(KeyImpl.init("literalTimestampWithTSOffset"));

				if (alwaysSetTimeout) el.setEL("alwaysSetTimeout", "true");
				else if (el.containsKey("alwaysSetTimeout")) el.removeEL(KeyImpl.init("alwaysSetTimeout"));

				if (requestExclusive) el.setEL("requestExclusive", "true");
				else if (el.containsKey("requestExclusive")) el.removeEL(KeyImpl.init("requestExclusive"));

				if (alwaysResetConnections) el.setEL("alwaysResetConnections", "true");
				else if (el.containsKey("alwaysResetConnections")) el.removeEL(KeyImpl.init("alwaysResetConnections"));

				break;
			}
		}
		if (isUpdate) {
			if (isNameUpdate) {
				children.setEL(newName, el);
				children.removeEL(KeyImpl.init(name));
			}
			return;
		}

		if (!hasInsertAccess) throw new SecurityException("Unable to add a datasource connection, the maximum count of [" + maxLength + "] datasources has been reached. "
				+ " This can be configured in the Server Admin, under Security, Access");

		// Insert
		children.setEL(!StringUtil.isEmpty(newName) ? newName : name, el);
		setClass(el, null, "", cd);
		el.setEL("dsn", dsn);
		if (!StringUtil.isEmpty(bundleName)) el.setEL(KeyConstants._bundleName, bundleName);

		if (!StringUtil.isEmpty(bundleVersion)) el.setEL(KeyConstants._bundleVersion, bundleVersion);

		if (!StringUtil.isEmpty(id)) el.setEL(KeyConstants._id, id);
		else if (el.containsKey(KeyConstants._id)) el.removeEL(KeyConstants._id);

		el.setEL(KeyConstants._username, username);
		el.setEL(KeyConstants._password, ConfigUtil.encrypt(password));

		el.setEL("host", host);
		if (!StringUtil.isEmpty(timezone)) el.setEL("timezone", timezone);
		el.setEL("database", database);
		if (port > -1) el.setEL("port", Caster.toString(port));
		el.setEL("connectionLimit", Caster.toString(connectionLimit));
		if (idleTimeout > -1) el.setEL("connectionTimeout", Caster.toString(idleTimeout));
		if (liveTimeout > -1) el.setEL("liveTimeout", Caster.toString(liveTimeout));
		if (metaCacheTimeout > -1) el.setEL("metaCacheTimeout", Caster.toString(metaCacheTimeout));

		el.setEL("blob", Caster.toString(blob));
		el.setEL("clob", Caster.toString(clob));
		el.setEL("validate", Caster.toString(validate));
		el.setEL("storage", Caster.toString(storage));
		if (allow > -1) el.setEL("allow", Caster.toString(allow));
		el.setEL("custom", custom);

		if (!StringUtil.isEmpty(dbdriver)) el.setEL("dbdriver", Caster.toString(dbdriver));

		// Param Syntax
		el.setEL("paramDelimiter", (paramSyntax.getDelimiter()));
		el.setEL("paramLeadingDelimiter", (paramSyntax.getLeadingDelimiter()));
		el.setEL("paramSeparator", (paramSyntax.getSeparator()));

		if (literalTimestampWithTSOffset) el.setEL("literalTimestampWithTSOffset", "true");
		if (alwaysSetTimeout) el.setEL("alwaysSetTimeout", "true");
		if (requestExclusive) el.setEL("requestExclusive", "true");
		if (alwaysResetConnections) el.setEL("alwaysResetConnections", "true");

	}

	protected static void removeJDBCDriver(ConfigPro config, ClassDefinition cd, boolean reload) throws IOException, PageException, BundleException, ConverterException {
		ConfigAdmin admin = new ConfigAdmin(config, null, true);
		admin._removeJDBCDriver(cd);
		admin.storeAndReload(false, true, reload, false);
	}

	private void _removeJDBCDriver(ClassDefinition cd) throws PageException {

		if ( !cd.isBundle() && !( cd instanceof ClassDefinitionImpl && ( (ClassDefinitionImpl) cd ).isMaven() ) ) {
			throw new ApplicationException( "missing bundle name or maven coordinates" );
		}

		Struct children = ConfigUtil.getAsStruct("jdbcDrivers", root);
		Key[] keys = children.keys();
		// Remove
		for (Key key: keys) {
			if (key.getString().equalsIgnoreCase(cd.getClassName())) {
				children.removeEL(key);
				break;
			}
		}

		// now unload (maybe not necessary)
		if (cd.isBundle()) {
			Bundle bl = OSGiUtil.getBundleLoaded(cd.getName(), cd.getVersion(), null);
			if (bl != null) {
				try {
					OSGiUtil.uninstall(bl);
				}
				catch (BundleException e) {}
				// datasources may still hold a driver instance from the uninstalled bundle
				flushDatasourcesUsingDriver(cd.getClassName());
			}
		}
	}

	private void flushDatasourcesUsingDriver(String className) {
		// drop the cached driver of the configured datasources
		DataSource[] dataSources = config.getDataSources();
		if (dataSources != null) {
			for (DataSource ds: dataSources) {
				if (usesDriver(ds, className)) ((DataSourceSupport) ds).resetDriver();
			}
		}

		// close the pools of all datasources (including application defined ones) using that driver
		List<DataSource> affected = new ArrayList<>();
		for (DatasourceConnPool pool: new ArrayList<>(config.getDatasourceConnectionPools())) {
			DataSource ds = pool.getFactory().getDatasource();
			if (usesDriver(ds, className)) affected.add(ds);
		}
		for (DataSource ds: affected) {
			((DataSourceSupport) ds).resetDriver();
			try {
				config.removeDatasourceConnectionPool(ds.getName());
			}
			catch (Exception e) {
				LogUtil.log(config, "datasource", e, Log.LEVEL_ERROR, "application");
			}
		}
	}

	private static boolean usesDriver(DataSource ds, String className) {
		if (!(ds instanceof DataSourceSupport)) return false;
		ClassDefinition dsCD = ds.getClassDefinition();
		return dsCD != null && dsCD.isClassNameEqualTo(className);
	}

	private void _removeStartupHook(ClassDefinitionImpl cd) throws PageException {
		if (!cd.isBundle() && !cd.isMaven()) throw new ApplicationException("Cannot remove extension startup hook [" + cd + "]: missing bundle name or maven coordinates");

		Array children = ConfigUtil.getAsArray("startupHooks", root);
		Key[] keys = children.keys();
		// Remove
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			String n = ConfigUtil.getAsString("class", tmp, "");
			if (n.equalsIgnoreCase(cd.getClassName())) {
				children.removeEL(key);
				break;
			}
		}

		// now unload (maybe not necessary)
		unloadStartupIfNecessary(config, cd, true);
		if (cd.isBundle()) {
			Bundle bl = OSGiUtil.getBundleLoaded(cd.getName(), cd.getVersion(), null);
			if (bl != null) {
				try {
					OSGiUtil.uninstall(bl);
				}
				catch (BundleException e) {}
			}
		}
	}

	private void _removeStartupHook(String component) {

		Array children = ConfigUtil.getAsArray("startupHooks", root);
		Key[] keys = children.keys();
		// Remove
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			String n = Caster.toString(tmp.get(KeyConstants._component, null), null);
			if (n != null && n.equalsIgnoreCase(component)) {
				children.removeEL(key);
				break;
			}
		}
	}

	private void unloadStartupIfNecessary(ConfigPro config, ClassDefinition<?> cd, boolean force) {
		ConfigBase.Startup startup = config.getStartups().get(cd.getClassName());
		if (startup == null) return;
		if (startup.cd.equals(cd) && !force) return;

		try {
			lucee.transformer.dynamic.meta.Method fin = Reflector.getMethod(startup.instance.getClass(), "finalize", new Class[0], true, null);
			if (fin != null) {
				fin.invoke(startup.instance, new Object[0]);
			}
			config.getStartups().remove(cd.getClassName());
		}
		catch (Exception e) {}
	}

	public void updateJDBCDriver(String label, String id, ClassDefinition cd, String connectionString) throws PageException {
		checkWriteAccess();
		_updateJDBCDriver(label, id, cd, connectionString);
	}

	private void _updateJDBCDriver(String label, String id, ClassDefinition cd, String connectionString) throws PageException {

		// check if label exists
		if (StringUtil.isEmpty(label)) throw new ApplicationException("missing label for jdbc driver [" + cd.getClassName() + "]");
		// check if it is a bundle or maven coordinates
		if ( !cd.isBundle() && !( cd instanceof ClassDefinitionImpl && ( (ClassDefinitionImpl) cd ).isMaven() ) ) {
			throw new ApplicationException( "missing bundle name or maven coordinates for [" + label + "]" );
		}

		Struct children = ConfigUtil.getAsStruct("jdbcDrivers", root);
		Key[] keys = children.keys();
		// Update
		Struct child = null;
		for (Key key: keys) {
			String n = key.getString();
			if (key.getString().equalsIgnoreCase(cd.getClassName())) {
				Struct tmp = Caster.toStruct(children.get(key, null), null);
				if (tmp == null) continue;
				child = tmp;
				break;
			}
		}

		// Insert
		if (child == null) {
			child = new StructImpl(Struct.TYPE_LINKED);
			children.setEL(cd.getClassName(), child);
		}

		child.setEL("label", label);
		if (!StringUtil.isEmpty(connectionString, true)) child.setEL("connectionString", connectionString);

		if (!StringUtil.isEmpty(id)) child.setEL(KeyConstants._id, id);
		else child.removeEL(KeyConstants._id);
		// make sure the class exists
		setClass(child, null, "", cd);
		child.removeEL(KeyConstants._class);

		// now unload again, JDBC driver can be loaded when necessary
		if (cd.isBundle()) {
			Bundle bl = OSGiUtil.getBundleLoaded(cd.getName(), cd.getVersion(), null);
			if (bl != null) {
				try {
					OSGiUtil.uninstall(bl);
				}
				catch (BundleException e) {}
			}
		}
	}

	private void _updateStartupHook(ClassDefinitionImpl cd) throws PageException {
		unloadStartupIfNecessary(config, cd, false);
		// check if it is a bundle or maven
		if (!cd.isBundle() && !cd.isMaven()) throw new ApplicationException("Cannot register extension startup hook [" + cd + "]: missing bundle name or maven coordinates");

		Array children = ConfigUtil.getAsArray("startupHooks", root);

		// Update
		Struct child = null;
		for (int i = 1; i <= children.size(); i++) {
			Struct tmp = Caster.toStruct(children.get(i, null), null);
			if (tmp == null) continue;

			String n = ConfigUtil.getAsString("class", tmp, null);
			if (n.equalsIgnoreCase(cd.getClassName())) {
				child = tmp;
				break;
			}
		}

		// Insert
		if (child == null) {
			child = new StructImpl(Struct.TYPE_LINKED);
			children.appendEL(child);
		}

		// make sure the class exists
		setClass(child, null, "", cd);
		// Note: Unlike JDBC drivers, startup hooks are NOT lazy-loaded - they are instantiated
		// immediately via resetStartups().getStartups(). Do not uninstall the bundle here.
	}

	private void _updateStartupHook(String component) {
		// unloadStartupIfNecessary(config, cd, false);

		Array children = ConfigUtil.getAsArray("startupHooks", root);

		// Update
		Struct child = null;
		for (int i = 1; i <= children.size(); i++) {
			Struct tmp = Caster.toStruct(children.get(i, null), null);
			if (tmp == null) continue;

			String n = ConfigUtil.getAsString("component", tmp, null);
			if (n.equalsIgnoreCase(component)) {
				child = tmp;
				break;
			}
		}

		// Insert
		if (child == null) {
			child = new StructImpl(Struct.TYPE_LINKED);
			children.appendEL(child);
		}

		// make sure the class exists
		child.setEL(KeyConstants._component, component);
	}

	public void updateGatewayEntry(String id, ClassDefinition cd, String componentPath, String listenerCfcPath, int startupMode, Struct custom, boolean readOnly)
			throws PageException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_GATEWAY);
		if (!hasAccess) throw new SecurityException("no access to update gateway entry");

		_updateGatewayEntry(id, cd, componentPath, listenerCfcPath, startupMode, custom, readOnly);
	}

	void _updateGatewayEntry(String id, ClassDefinition cd, String componentPath, String listenerCfcPath, int startupMode, Struct custom, boolean readOnly) throws PageException {

		// check parameters
		id = id.trim();
		if (StringUtil.isEmpty(id)) throw new ExpressionException("id can't be an empty value");

		if ((cd == null || StringUtil.isEmpty(cd.getClassName())) && StringUtil.isEmpty(componentPath)) throw new ExpressionException("you must define className or componentPath");

		Struct children = ConfigUtil.getAsStruct("gateways", root);
		Key[] keys = children.keys();

		// Update
		for (Key key: keys) {
			Struct el = Caster.toStruct(children.get(key, null), null);
			if (el == null) continue;

			String n = key.getString();
			if (n.equalsIgnoreCase(id)) {
				setClass(el, null, "", cd);
				el.setEL("cfcPath", componentPath);
				el.setEL("listenerCFCPath", listenerCfcPath);
				el.setEL("startupMode", GatewayEntryImpl.toStartup(startupMode, "automatic"));
				el.setEL("custom", custom);
				el.setEL("readOnly", Caster.toString(readOnly));
				return;
			}
		}

		// Insert
		Struct el = new StructImpl(Struct.TYPE_LINKED);
		children.setEL(id, el);
		el.setEL("cfcPath", componentPath);
		el.setEL("listenerCFCPath", listenerCfcPath);
		el.setEL("startupMode", GatewayEntryImpl.toStartup(startupMode, "automatic"));
		setClass(el, null, "", cd);
		el.setEL("custom", custom);
		el.setEL("readOnly", Caster.toString(readOnly));
	}

	protected static void removeSearchEngine(ConfigPro config, boolean reload) throws IOException, PageException, BundleException, ConverterException {
		ConfigAdmin admin = new ConfigAdmin(config, null, true);
		admin._removeSearchEngine();
		admin.storeAndReload(false, true, false, false);
		ConfigUtil.getConfigServerImpl(config).resetSearchEngineClassDefinition().resetSearchEngineDirectory();
		admin.storeAndReload(false, false, reload, false);
	}

	private void _removeSearchEngine() {
		Struct orm = _getRootElement("search");
		removeClass(orm, "engine");
	}

	public void updateSearchEngine(ClassDefinition cd) throws PageException {
		checkWriteAccess();
		_updateSearchEngine(cd);

	}

	private void _updateSearchEngine(ClassDefinition cd) throws PageException {
		Struct orm = _getRootElement("search");
		setClass(orm, SearchEngine.class, "engine", cd);
	}

	public void removeSearchEngine() throws SecurityException {
		checkWriteAccess();

		Struct orm = _getRootElement("search");
		removeClass(orm, "engine");

	}

	protected static void removeORMEngine(ConfigPro config, boolean reload) throws IOException, PageException, BundleException, ConverterException {
		ConfigAdmin admin = new ConfigAdmin(config, null, true);
		admin._removeORMEngine();
		admin.storeAndReload(false, true, false, false);
		ConfigUtil.getConfigServerImpl(config).resetORMEngineClassDefintion().resetORMConfig();
		admin.storeAndReload(false, false, reload, false);
	}

	private void _removeORMEngine() {
		Struct orm = _getRootElement("orm");
		removeClass(orm, "engine");
		removeClass(orm, "");// in the beginning we had no prefix
	}

	private void _removeWebserviceHandler() {
		Struct orm = _getRootElement("webservice");
		removeClass(orm, "");
	}

	public void removeORMEngine() throws SecurityException {
		checkWriteAccess();
		_removeORMEngine();
	}

	public void updateORMEngine(ClassDefinition cd) throws PageException {
		checkWriteAccess();
		_updateORMEngine(cd);

	}

	private void _updateORMEngine(ClassDefinition cd) throws PageException {
		Struct orm = _getRootElement("orm");
		removeClass(orm, "");// in the beginning we had no prefix
		setClass(orm, ORMEngine.class, "engine", cd);
	}

	private void _updateWebserviceHandler(ClassDefinition cd) throws PageException {
		Struct orm = _getRootElement("webservice");
		setClass(orm, null, "", cd);
	}

	public void updateAIConnection(String name, ClassDefinition cd, String _default, Struct custom) throws PageException {

		checkWriteAccess();

		// check parameters
		name = name.trim();
		if (StringUtil.isEmpty(name)) throw new ExpressionException("name can't be an empty value");

		try {
			Class clazz = cd.getClazz();

			if (!Reflector.isInstaneOf(clazz, AIEngine.class, false))
				throw new ExpressionException("class [" + clazz.getName() + "] is not of type [" + AIEngine.class.getName() + "]");
		}
		catch (Exception e) {
			ApplicationException ae = new ApplicationException("AI connection [" + name + "] " + e.getMessage());
			ExceptionUtil.initCauseEL(ae, e);
			throw ae;
		}

		// statics only, no I/O: offline machines can still save
		if (custom != null) {
			try {
				String url = Caster.toStringTrim(custom.get(KeyConstants._URL, null), null);
				if (!StringUtil.isEmpty(url, true)) AIEngineSupport.checkUrl(url);
				String charset = Caster.toStringTrim(custom.get(KeyConstants._charset, null), null);
				if (!StringUtil.isEmpty(charset, true)) AIEngineSupport.checkCharset(charset);
				AIEngineSupport.checkTemperature(custom.get(KeyConstants._temperature, null));
			}
			catch (ApplicationException e) {
				ApplicationException ae = new ApplicationException("AI connection [" + name + "] " + e.getMessage());
				ExceptionUtil.initCauseEL(ae, e);
				throw ae;
			}
		}

		Struct parent = _getRootElement("ai");

		// remove matching default on existing records
		if (!StringUtil.isEmpty(_default, true)) {
			_default = _default.trim().toLowerCase();
			Iterator<Object> it = parent.valueIterator();
			Object v;
			while (it.hasNext()) {
				v = it.next();
				Struct el = Caster.toStruct(v);
				if (_default.equalsIgnoreCase(Caster.toString(el.get(KeyConstants._default, null), null))) {
					el.removeEL(KeyConstants._default);
				}
			}
		}

		// Update
		Iterator<Entry<Key, Object>> it = parent.entryIterator();
		Entry<Key, Object> e;
		while (it.hasNext()) {
			e = it.next();
			if (e.getKey().getString().equalsIgnoreCase(name)) {
				Struct el = Caster.toStruct(e.getValue());
				setClass(el, null, "", cd);
				el.setEL(KeyConstants._custom, custom);
				if (!StringUtil.isEmpty(_default, true)) el.setEL(KeyConstants._default, _default);
				else el.removeEL(KeyConstants._default);
				return;
			}

		}

		// Insert
		Struct data = new StructImpl(Struct.TYPE_LINKED);
		parent.setEL(name, data);
		setClass(data, null, "", cd);
		data.setEL(KeyConstants._custom, custom);
		if (!StringUtil.isEmpty(_default, true)) data.setEL(KeyConstants._default, _default);

	}

	public void updateCacheConnection(String name, ClassDefinition cd, int _default, Struct custom, boolean readOnly, boolean storage) throws PageException {

		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_CACHE);
		if (!hasAccess) throw new SecurityException("no access to update cache connection");

		// check parameters
		name = name.trim();
		if (StringUtil.isEmpty(name)) throw new ExpressionException("name can't be an empty value");
		// else if(name.equals("template") || name.equals("object"))
		// throw new ExpressionException("name ["+name+"] is not allowed for a cache connection, the
		// following names are reserved words [object,template]");

		if (!cd.isBundle()) {
			ClassDefinition _cd = config.getCacheDefinition(cd.getClassName());
			if (_cd != null) cd = _cd;
		}

		try {
			Class clazz = cd.getClazz();
			if (!Reflector.isInstaneOf(clazz, Cache.class, false)) throw new ExpressionException("class [" + clazz.getName() + "] is not of type [" + Cache.class.getName() + "]");
		}
		catch (ClassException | BundleException e) {
			throw Caster.toPageException(e);
		}

		Struct parent = _getRootElement("cache");

		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultTemplate", null), null))) rem(parent, "defaultTemplate");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultObject", null), null))) rem(parent, "defaultObject");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultQuery", null), null))) rem(parent, "defaultQuery");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultResource", null), null))) rem(parent, "defaultResource");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultFunction", null), null))) rem(parent, "defaultFunction");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultInclude", null), null))) rem(parent, "defaultInclude");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultHttp", null), null))) rem(parent, "defaultHttp");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultFile", null), null))) rem(parent, "defaultFile");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultWebservice", null), null))) rem(parent, "defaultWebservice");

		if (_default == ConfigPro.CACHE_TYPE_OBJECT) {
			parent.setEL("defaultObject", name);
		}
		else if (_default == ConfigPro.CACHE_TYPE_TEMPLATE) {
			parent.setEL("defaultTemplate", name);
		}
		else if (_default == ConfigPro.CACHE_TYPE_QUERY) {
			parent.setEL("defaultQuery", name);
		}
		else if (_default == ConfigPro.CACHE_TYPE_RESOURCE) {
			parent.setEL("defaultResource", name);
		}
		else if (_default == ConfigPro.CACHE_TYPE_FUNCTION) {
			parent.setEL("defaultFunction", name);
		}
		else if (_default == ConfigPro.CACHE_TYPE_INCLUDE) {
			parent.setEL("defaultInclude", name);
		}
		else if (_default == ConfigPro.CACHE_TYPE_HTTP) {
			parent.setEL("defaultHttp", name);
		}
		else if (_default == ConfigPro.CACHE_TYPE_FILE) {
			parent.setEL("defaultFile", name);
		}
		else if (_default == ConfigPro.CACHE_TYPE_WEBSERVICE) {
			parent.setEL("defaultWebservice", name);
		}

		// Update
		// boolean isUpdate=false;
		Struct conns = ConfigUtil.getAsStruct("caches", root);
		Iterator<Key> it = conns.keyIterator();
		Key key;
		while (it.hasNext()) {
			key = it.next();
			if (key.getString().equalsIgnoreCase(name)) {
				Struct el = Caster.toStruct(conns.get(key, null), null);
				setClass(el, null, "", cd);
				el.setEL("custom", custom);
				el.setEL("readOnly", Caster.toString(readOnly));
				el.setEL("storage", Caster.toString(storage));
				return;
			}
		}

		// Insert
		Struct data = new StructImpl(Struct.TYPE_LINKED);
		conns.setEL(name, data);
		setClass(data, null, "", cd);
		data.setEL("custom", custom);
		data.setEL("readOnly", Caster.toString(readOnly));
		data.setEL("storage", Caster.toString(storage));

	}

	private void rem(Struct sct, String key) {
		sct.removeEL(KeyImpl.init(key));
	}

	public void removeCacheDefaultConnection(int type) throws PageException {
		checkWriteAccess();

		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_CACHE);
		if (!hasAccess) throw new SecurityException("no access to update cache connections");

		Struct parent = _getRootElement("cache");
		if (type == ConfigPro.CACHE_TYPE_OBJECT) {
			rem(parent, "defaultObject");
		}
		else if (type == ConfigPro.CACHE_TYPE_TEMPLATE) {
			rem(parent, "defaultTemplate");
		}
		else if (type == ConfigPro.CACHE_TYPE_QUERY) {
			rem(parent, "defaultQuery");
		}
		else if (type == ConfigPro.CACHE_TYPE_RESOURCE) {
			rem(parent, "defaultResource");
		}
		else if (type == ConfigPro.CACHE_TYPE_FUNCTION) {
			rem(parent, "defaultFunction");
		}
		else if (type == ConfigPro.CACHE_TYPE_INCLUDE) {
			rem(parent, "defaultInclude");
		}
		else if (type == ConfigPro.CACHE_TYPE_HTTP) {
			rem(parent, "defaultHttp");
		}
		else if (type == ConfigPro.CACHE_TYPE_FILE) {
			rem(parent, "defaultFile");
		}
		else if (type == ConfigPro.CACHE_TYPE_WEBSERVICE) {
			rem(parent, "defaultWebservice");
		}
	}

	public void updateCacheDefaultConnection(int type, String name) throws PageException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_CACHE);

		if (!hasAccess) throw new SecurityException("no access to update cache default connections");

		Struct parent = _getRootElement("cache");
		if (type == ConfigPro.CACHE_TYPE_OBJECT) {
			parent.setEL("defaultObject", name);
		}
		else if (type == ConfigPro.CACHE_TYPE_TEMPLATE) {
			parent.setEL("defaultTemplate", name);
		}
		else if (type == ConfigPro.CACHE_TYPE_QUERY) {
			parent.setEL("defaultQuery", name);
		}
		else if (type == ConfigPro.CACHE_TYPE_RESOURCE) {
			parent.setEL("defaultResource", name);
		}
		else if (type == ConfigPro.CACHE_TYPE_FUNCTION) {
			parent.setEL("defaultFunction", name);
		}
		else if (type == ConfigPro.CACHE_TYPE_INCLUDE) {
			parent.setEL("defaultInclude", name);
		}
		else if (type == ConfigPro.CACHE_TYPE_HTTP) {
			parent.setEL("defaultHttp", name);
		}
		else if (type == ConfigPro.CACHE_TYPE_FILE) {
			parent.setEL("defaultFile", name);
		}
		else if (type == ConfigPro.CACHE_TYPE_WEBSERVICE) {
			parent.setEL("defaultWebservice", name);
		}
	}

	public void removeResourceProvider(String scheme) throws PageException {
		checkWriteAccess();
		SecurityManager sm = config.getSecurityManager();
		short access = sm.getAccess(SecurityManager.TYPE_FILE);
		boolean hasAccess = access == SecurityManager.VALUE_YES;

		if (!hasAccess) throw new SecurityException("no access to remove resource provider");

		_removeResourceProvider(scheme);
	}

	public void _removeResourceProvider(String scheme) {

		Array children = ConfigUtil.getAsArray("resourceProviders", root);
		Key[] keys = children.keys();

		// remove
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			String elScheme = ConfigUtil.getAsString("scheme", tmp, "");
			if (elScheme.equalsIgnoreCase(scheme)) {
				children.removeEL(key);
				break;
			}
		}
	}

	public void updateResourceProvider(String scheme, ClassDefinition cd, Struct arguments) throws PageException {
		checkWriteAccess();
		SecurityManager sm = config.getSecurityManager();
		short access = sm.getAccess(SecurityManager.TYPE_FILE);
		boolean hasAccess = access == SecurityManager.VALUE_YES;

		if (!hasAccess) throw new SecurityException("no access to update resources");
		_updateResourceProvider(scheme, cd, arguments);
	}

	public void _updateResourceProvider(String scheme, ClassDefinition cd, Struct arguments) throws PageException {

		// check parameters
		if (StringUtil.isEmpty(scheme)) throw new ExpressionException("scheme can't be an empty value");

		Array children = ConfigUtil.getAsArray("resourceProviders", root);

		// Update
		for (int i = 1; i <= children.size(); i++) {
			Struct el = Caster.toStruct(children.get(i, null), null);
			if (el == null) continue;

			String elScheme = ConfigUtil.getAsString("scheme", el, null);
			if (elScheme.equalsIgnoreCase(scheme)) {
				setClass(el, null, "", cd);
				el.setEL("scheme", scheme);
				el.setEL("arguments", arguments);
				return;
			}
		}
		// Insert
		Struct el = new StructImpl();
		children.appendEL(el);
		el.setEL("scheme", scheme);
		el.setEL("arguments", arguments);
		setClass(el, null, "", cd);
	}

	public void updateDefaultResourceProvider(ClassDefinition cd, String arguments) throws PageException {
		checkWriteAccess();
		SecurityManager sm = config.getSecurityManager();
		short access = sm.getAccess(SecurityManager.TYPE_FILE);
		boolean hasAccess = access == SecurityManager.VALUE_YES;

		if (!hasAccess) throw new SecurityException("no access to update resources");

		Array children = ConfigUtil.getAsArray("defaultResourceProviders", root);

		// Update
		for (int i = 1; i <= children.size(); i++) {
			Struct el = Caster.toStruct(children.get(i, null), null);
			if (el == null) continue;

			el.setEL("arguments", arguments);
			return;
		}

		// Insert
		Struct el = new StructImpl(Struct.TYPE_LINKED);
		children.appendEL(el);
		el.setEL("arguments", arguments);
		setClass(el, null, "", cd);
	}

	private int getDatasourceLength(ConfigPro config) {
		Map ds = config.getDataSourcesAsMap();
		Iterator it = ds.keySet().iterator();
		int len = 0;

		while (it.hasNext()) {
			if (!((DataSource) ds.get(it.next())).isReadOnly()) len++;
		}
		return len;
	}

	private static String encode(String str) {
		try {
			return URLEncodedFormat.invoke(str, "UTF-8", false);
		}
		catch (PageException e) {
			return URLEncoder.encode(str);
		}
	}

	public Query getResourceProviders() throws PageException {
		checkReadAccess();
		// check parameters
		Array elProviders = ConfigUtil.getAsArray("resourceProviders", root);
		Array elDefaultProviders = ConfigUtil.getAsArray("defaultResourceProvider", root);

		ResourceProvider[] providers = config.getResourceProviders();
		ResourceProvider defaultProvider = config.getDefaultResourceProvider();

		Query qry = new QueryImpl(new String[] { "support", "scheme", "caseSensitive", "default", "class", "bundleName", "bundleVersion", "arguments" },
				elProviders.size() + elDefaultProviders.size(), "resourceproviders");
		int row = 1;
		for (int i = 1; i <= elDefaultProviders.size(); i++) {
			Struct tmp = Caster.toStruct(elDefaultProviders.get(i, null), null);
			if (tmp == null) continue;
			getResourceProviders(new ResourceProvider[] { defaultProvider }, qry, tmp, row++, Boolean.TRUE);
		}
		for (int i = 1; i <= elProviders.size(); i++) {
			Struct tmp = Caster.toStruct(elProviders.get(i, null), null);
			if (tmp == null) continue;
			getResourceProviders(providers, qry, tmp, row++, Boolean.FALSE);
		}
		return qry;
	}

	private void getResourceProviders(ResourceProvider[] providers, Query qry, Struct p, int row, Boolean def) throws PageException {
		Array support = new ArrayImpl();
		String cn = ConfigUtil.getAsString("class", p, null);
		String name = ConfigUtil.getAsString("bundleName", p, null);
		String version = ConfigUtil.getAsString("bundleVersion", p, null);
		ClassDefinition cd = ClassDefinitionImpl.toClassDefinitionImpl(p, null, false, ThreadLocalPageContext.getConfig().getIdentification());
		String scheme = Caster.toString(p.get("scheme", null), null);
		if (StringUtil.isEmpty(scheme)) {
			try {
				scheme = ((ResourceProvider) cd.getClazz().newInstance()).getScheme();
			}
			catch (Exception e) {
				// patchi
				if (FileResourceProvider.class.getName().equals(cd.getClassName())) scheme = "file";
			}
		}
		qry.setAt("scheme", row, scheme);
		qry.setAt("arguments", row, p.get("arguments", null));

		qry.setAt("class", row, cd.getClassName());
		qry.setAt("bundleName", row, cd.getName());
		qry.setAt("bundleVersion", row, cd.getVersionAsString());
		for (int i = 0; i < providers.length; i++) {
			if (providers[i].getClass().getName().equals(cd.getClassName())) {
				if (providers[i].isAttributesSupported()) support.append("attributes");
				if (providers[i].isModeSupported()) support.append("mode");
				qry.setAt("support", row, ListUtil.arrayToList(support, ","));
				qry.setAt("scheme", row, providers[i].getScheme());
				qry.setAt("caseSensitive", row, Caster.toBoolean(providers[i].isCaseSensitive()));
				qry.setAt("default", row, def);
				break;
			}
		}
	}

	public void removeJDBCDriver(String className) throws ExpressionException, SecurityException {
		checkWriteAccess();
		// check parameters
		if (StringUtil.isEmpty(className)) throw new ExpressionException("class name for jdbc driver cannot be empty");

		Struct children = ConfigUtil.getAsStruct("jdbcDrivers", root);
		Key[] keys = children.keys();
		for (Key key: keys) {
			if (key.getString().equalsIgnoreCase(className)) {
				children.removeEL(key);
			}
		}
	}

	/**
	 * remove a DataSource Connection
	 * 
	 * @param name
	 * @throws ExpressionException
	 * @throws SecurityException
	 */
	public void removeDataSource(String name) throws ExpressionException, SecurityException {
		checkWriteAccess();
		// check parameters
		if (name == null || name.length() == 0) throw new ExpressionException("name for Datasource Connection can be an empty value");

		Struct children = ConfigUtil.getAsStruct("dataSources", root);
		Key[] keys = children.keys();
		for (Key key: keys) {
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			if (key.getString().equalsIgnoreCase(name)) {
				children.removeEL(key);
				config.removeDatasourceConnectionPool(name);
			}
		}
	}

	public void removeCacheConnection(String name) throws ExpressionException, SecurityException {
		checkWriteAccess();

		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_CACHE);
		if (!hasAccess) throw new SecurityException("no access to remove cache connection");

		// check parameters
		if (StringUtil.isEmpty(name)) throw new ExpressionException("name for Cache Connection can not be an empty value");

		Struct parent = _getRootElement("cache");

		// remove default flag
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultObject", null), null))) rem(parent, "defaultObject");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultTemplate", null), null))) rem(parent, "defaultTemplate");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultQuery", null), null))) rem(parent, "defaultQuery");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultResource", null), null))) rem(parent, "defaultResource");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultFunction", null), null))) rem(parent, "defaultFunction");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultInclude", null), null))) rem(parent, "defaultInclude");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultHttp", null), null))) rem(parent, "defaultHttp");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultFile", null), null))) rem(parent, "defaultFile");
		if (name.equalsIgnoreCase(Caster.toString(parent.get("defaultWebservice", null), null))) rem(parent, "defaultWebservice");

		// remove element
		Struct children = ConfigUtil.getAsStruct("caches", root);
		Key[] keys = children.keys();
		for (Key key: keys) {
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;
			String n = key.getString();
			if (n != null && n.equalsIgnoreCase(name)) {
				Map<String, CacheConnection> conns = config.getCacheConnections();
				CacheConnection cc = conns.get(n.toLowerCase());
				if (cc != null) {
					CacheUtil.releaseEL(cc);
					// CacheUtil.removeEL( config instanceof ConfigWeb ? (ConfigWeb) config : null, cc );
				}

				children.removeEL(key);
			}
		}
	}

	public void removeAIConnection(String name) throws ExpressionException, SecurityException {
		checkWriteAccess();
		// check parameters
		if (StringUtil.isEmpty(name, true)) throw new ExpressionException("name for AI Connection can not be an empty value");
		name = name.trim();
		Struct parent = _getRootElement("ai");
		parent.removeEL(KeyImpl.init(name));
	}

	public boolean cacheConnectionExists(String name) throws ExpressionException, SecurityException {
		checkReadAccess();
		if (!ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_CACHE)) throw new SecurityException("no access to check cache connection");
		if (name == null || name.isEmpty()) throw new ExpressionException("name for Cache Connection can not be an empty value");

		Array children = ConfigUtil.getAsArray("cache", "connection", root);
		for (int i = 1; i <= children.size(); i++) {
			Struct tmp = Caster.toStruct(children.get(i, null), null);
			if (tmp == null) continue;

			String n = ConfigUtil.getAsString("name", tmp, null);
			if (n != null && n.equalsIgnoreCase(name)) return true;
		}
		return false;
	}

	public void removeGatewayEntry(String name) throws PageException {
		checkWriteAccess();

		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_GATEWAY);
		if (!hasAccess) throw new SecurityException("no access to remove gateway entry");

		_removeGatewayEntry(name);
	}

	protected void _removeGatewayEntry(String name) throws PageException {
		if (StringUtil.isEmpty(name)) throw new ExpressionException("name for Gateway Id can be an empty value");

		Struct children = ConfigUtil.getAsStruct("gateways", root);
		Key[] keys = children.keys();
		// remove element
		for (Key key: keys) {
			String n = key.getString();
			if (n != null && n.equalsIgnoreCase(name)) {

				ConfigWeb[] cws = config.getConfigWebs();
				for (ConfigWeb cw: cws) {
					_removeGatewayEntry((ConfigWebPro) cw, name);
				}

				children.removeEL(key);
			}
		}
	}

	private void _removeGatewayEntry(ConfigWebPro cw, String name) throws PageException {
		GatewayEngineImpl engine = (GatewayEngineImpl) cw.getGatewayEngine();
		Map<String, GatewayEntry> conns = engine.getEntries();
		GatewayEntry ge = conns.get(name);
		if (ge != null) {
			engine.remove(ge);
		}
	}

	public void removeRemoteClient(String url) throws ExpressionException, SecurityException {
		checkWriteAccess();

		// SNSN

		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_REMOTE);
		if (!hasAccess) throw new SecurityException("no access to remove remote client settings");

		// check parameters
		if (StringUtil.isEmpty(url)) throw new ExpressionException("url for Remote Client can be an empty value");

		Array children = ConfigUtil.getAsArray("remoteClients", "remoteClient", root);
		Key[] keys = children.keys();
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			String n = ConfigUtil.getAsString("url", tmp, null);
			if (n != null && n.equalsIgnoreCase(url)) {
				children.removeEL(key);
			}
		}
	}

	/**
	 * update PSQ State, the value is stored as "preserveSingleQuote" in the root. Because a setting
	 * inside "dataSources" overrides the root (LDEV-6751), "dataSources.psq" and
	 * "dataSources.preserveSingleQuote" are removed, so they cannot mask the value set here.
	 * 
	 * @param psq Preserver Single Quote, null resets the setting to the default (false)
	 * @throws SecurityException
	 */
	public void updatePSQ(Boolean psq) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_DATASOURCE);

		if (!hasAccess) throw new SecurityException("no access to update datasource connections");

		Struct dataSources = Caster.toStruct(root.get(KeyConstants._datasources, null), null);
		if (dataSources != null) {
			dataSources.removeEL(KeyConstants._psq);
			dataSources.removeEL(KeyConstants._preservesinglequote);
		}

		if (psq == null) {
			root.removeEL(KeyConstants._preservesinglequote);
			root.removeEL(KeyImpl.init("datasourcePreserveSingleQuotes"));
		}
		else root.setEL("preserveSingleQuote", psq.booleanValue());
	}

	public void updateInspectTemplate(String inspectTemplate, int inspectTemplateIntervalSlow, int inspectTemplateIntervalFast) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update");

		root.setEL("inspectTemplate", inspectTemplate);
		root.setEL("inspectTemplateIntervalSlow", inspectTemplateIntervalSlow);
		root.setEL("inspectTemplateIntervalFast", inspectTemplateIntervalFast);

	}

	public void updateTypeChecking(Boolean typeChecking) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update");

		if (typeChecking == null) rem(root, "typeChecking");
		else root.setEL("typeChecking", Caster.toString(typeChecking.booleanValue()));

	}

	public void updateCachedAfterTimeRange(TimeSpan ts) throws SecurityException, ApplicationException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update");

		if (ts == null) rem(root, "cachedAfter");
		else {
			if (ts.getMillis() < 0) throw new ApplicationException("value cannot be a negative number");
			root.setEL("cachedAfter", ts.getDay() + "," + ts.getHour() + "," + ts.getMinute() + "," + ts.getSecond());
		}
	}

	/**
	 * sets the scope cascading type
	 * 
	 * @param type (SCOPE_XYZ)
	 * @throws SecurityException
	 */
	public void updateScopeCascadingType(String type) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		if (type.equalsIgnoreCase("strict")) root.setEL("scopeCascading", "strict");
		else if (type.equalsIgnoreCase("small")) root.setEL("scopeCascading", "small");
		else if (type.equalsIgnoreCase("standard")) root.setEL("scopeCascading", "standard");
		else root.setEL("scopeCascading", "standard");

	}

	/**
	 * sets the scope cascading type
	 * 
	 * @param type (SCOPE_XYZ)
	 * @throws SecurityException
	 */
	public void updateScopeCascadingType(short type) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		if (type == ConfigWeb.SCOPE_STRICT) root.setEL("scopeCascading", "strict");
		else if (type == ConfigWeb.SCOPE_SMALL) root.setEL("scopeCascading", "small");
		else if (type == ConfigWeb.SCOPE_STANDARD) root.setEL("scopeCascading", "standard");

	}

	/**
	 * sets if allowed implicid query call
	 * 
	 * @param allow
	 * @throws SecurityException
	 */
	public void updateAllowImplicidQueryCall(Boolean allow) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("cascadeToResultset", allow);

	}

	public void updateMergeFormAndUrl(Boolean merge) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("mergeUrlForm", merge);

	}

	/**
	 * updates request timeout value
	 * 
	 * @param span
	 * @throws SecurityException
	 * @throws ApplicationException
	 */
	public void updateRequestTimeout(TimeSpan span) throws SecurityException, ApplicationException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		if (span != null) {
			if (span.getMillis() <= 0) throw new ApplicationException("value must be a positive number");
			root.setEL("requestTimeout", span.getDay() + "," + span.getHour() + "," + span.getMinute() + "," + span.getSecond());
		}
		else rem(root, "requestTimeout");
	}

	public void updateApplicationPathTimeout(TimeSpan span) throws SecurityException, ApplicationException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		if (span != null) {
			if (span.getMillis() < 0) throw new ApplicationException("value must be 0 or a positive number");
			root.setEL("applicationPathTimeout", span.getDay() + "," + span.getHour() + "," + span.getMinute() + "," + span.getSecond());
		}
		else rem(root, "applicationPathTimeout");
	}

	/**
	 * updates session timeout value
	 * 
	 * @param span
	 * @throws SecurityException
	 */
	public void updateSessionTimeout(TimeSpan span) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		if (span != null) root.setEL("sessiontimeout", span.getDay() + "," + span.getHour() + "," + span.getMinute() + "," + span.getSecond());
		else rem(root, "sessiontimeout");
	}

	public void updateClientStorage(String storage) throws SecurityException, ApplicationException {
		updateStorage("client", storage);
	}

	public void updateSessionStorage(String storage) throws SecurityException, ApplicationException {
		updateStorage("session", storage);
	}

	private void updateStorage(String storageName, String storage) throws SecurityException, ApplicationException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");
		storage = validateStorage(storage);

		if (!StringUtil.isEmpty(storage, true)) root.setEL(storageName + "Storage", storage);
		else rem(root, storageName + "Storage");
	}

	private String validateStorage(String storage) throws ApplicationException {
		storage = storage.trim().toLowerCase();

		// empty
		if (StringUtil.isEmpty(storage, true)) return "";

		// standard storages
		if ("cookie".equals(storage) || "memory".equals(storage) || "file".equals(storage)) return storage;

		// aliases
		if ("ram".equals(storage)) return "memory";
		if ("registry".equals(storage)) return "file";

		// datasource
		DataSource ds = config.getDataSource(storage, null);
		if (ds != null) {
			if (ds.isStorage()) return storage;
			throw new ApplicationException("datasource [" + storage + "] is not enabled to be used as session/client storage");
		}

		// cache
		CacheConnection cc = CacheUtil.getCacheConnection(ThreadLocalPageContext.get(config), storage, null);
		if (cc != null) {
			if (cc.isStorage()) return storage;
			throw new ApplicationException("cache [" + storage + "] is not enabled to be used as session/client storage");
		}

		String sdx = StringUtil.soundex(storage);

		// check if a datasource has a similar name
		DataSource[] sources = config.getDataSources();
		for (int i = 0; i < sources.length; i++) {
			if (StringUtil.soundex(sources[i].getName()).equals(sdx))
				throw new ApplicationException("no matching storage for [" + storage + "] found, did you mean [" + sources[i].getName() + "]");
		}

		// check if a cache has a similar name
		Iterator<String> it = config.getCacheConnections().keySet().iterator();
		String name;
		while (it.hasNext()) {
			name = it.next();
			if (StringUtil.soundex(name).equals(sdx)) throw new ApplicationException("no matching storage for [" + storage + "] found, did you mean [" + name + "]");
		}

		throw new ApplicationException("no matching storage for [" + storage + "] found");
	}

	/**
	 * updates session timeout value
	 * 
	 * @param span
	 * @throws SecurityException
	 */
	public void updateClientTimeout(TimeSpan span) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		if (span != null) root.setEL("clientTimeout", span.getDay() + "," + span.getHour() + "," + span.getMinute() + "," + span.getSecond());
		else rem(root, "clientTimeout");
	}

	public void updateCFMLWriterType(String writerType) throws SecurityException, ApplicationException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		writerType = writerType.trim();

		// remove
		if (StringUtil.isEmpty(writerType)) {
			if (root.containsKey("cfmlWriter")) rem(root, "cfmlWriter");
			return;
		}

		if ("smart".equalsIgnoreCase(writerType)) writerType = "white-space-pref";
		else if (Decision.isBoolean(writerType)) {
			writerType = Caster.toBooleanValue(writerType, false) ? "white-space" : "regular";
		}

		// update
		if (!"white-space".equalsIgnoreCase(writerType) && !"white-space-pref".equalsIgnoreCase(writerType) && !"regular".equalsIgnoreCase(writerType))
			throw new ApplicationException("invalid writer type definition [" + writerType + "], valid types are [white-space, white-space-pref, regular]");

		root.setEL("cfmlWriter", writerType.toLowerCase());
	}

	public void updateSuppressContent(Boolean value) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("suppressContent", Caster.toString(value, ""));
	}

	public void updateShowVersion(Boolean value) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("showVersion", Caster.toString(value, ""));
	}

	public void updateAllowCompression(Boolean value) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("allowCompression", value);
	}

	public void updateContentLength(Boolean value) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("showContentLength", Caster.toString(value, ""));
	}

	public void updateBufferOutput(Boolean value) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("bufferTagBodyOutput", value);
	}

	/**
	 * updates request timeout value
	 * 
	 * @param span
	 * @throws SecurityException
	 */
	public void updateApplicationTimeout(TimeSpan span) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		if (span != null) root.setEL("applicationTimeout", span.getDay() + "," + span.getHour() + "," + span.getMinute() + "," + span.getSecond());
		else rem(root, "applicationTimeout");
	}

	public void updateApplicationListener(String type, String mode, Boolean singleton) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update listener type");

		root.setEL("listenerType", type.toLowerCase().trim());
		root.setEL("listenerMode", mode.toLowerCase().trim());
		if (singleton != null) root.setEL(KeyConstants._listenerSingleton, singleton);
		else root.removeEL(KeyConstants._listenerSingleton);
	}

	public void updateCachedWithin(int type, Object value) throws SecurityException, ApplicationException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update cachedwithin setting");

		String t = AppListenerUtil.toCachedWithinType(type, "");
		if (t == null) throw new ApplicationException("invalid cachedwithin type definition");
		String v = Caster.toString(value, null);
		if (v != null) root.setEL("cachedWithin" + StringUtil.ucFirst(t), v);
		else rem(root, "cachedWithin" + StringUtil.ucFirst(t));
	}

	public void updateProxy(boolean enabled, String server, int port, String username, String password) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update listener type");

		Struct proxy = _getRootElement("proxy");
		proxy.setEL("enabled", Caster.toString(enabled));
		if (!StringUtil.isEmpty(server)) proxy.setEL("server", server);
		if (port > 0) proxy.setEL("port", Caster.toString(port));
		if (!StringUtil.isEmpty(username)) proxy.setEL("username", username);
		if (!StringUtil.isEmpty(password)) proxy.setEL("password", password);
	}

	/**
	 * enable or desable session management
	 * 
	 * @param sessionManagement
	 * @throws SecurityException
	 */
	public void updateSessionManagement(Boolean sessionManagement) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("sessionManagement", Caster.toString(sessionManagement, ""));
	}

	/**
	 * enable or desable client management
	 * 
	 * @param clientManagement
	 * @throws SecurityException
	 */
	public void updateClientManagement(Boolean clientManagement) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);

		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("clientManagement", Caster.toString(clientManagement, ""));
	}

	/**
	 * set if client cookies are enabled or not
	 * 
	 * @param clientCookies
	 * @throws SecurityException
	 */
	public void updateClientCookies(Boolean clientCookies) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("clientCookies", clientCookies);
	}

	/**
	 * set if it's develop mode or not
	 * 
	 * @param developmode
	 * @throws SecurityException
	 */
	public void updateMode(Boolean developmode) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("developMode", Caster.toString(developmode, ""));
	}

	/**
	 * set if domain cookies are enabled or not
	 * 
	 * @param domainCookies
	 * @throws SecurityException
	 */
	public void updateDomaincookies(Boolean domainCookies) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		root.setEL("domainCookies", Caster.toString(domainCookies, ""));
	}

	/**
	 * update the locale
	 * 
	 * @param locale
	 * @throws SecurityException
	 */
	public void updateLocale(String locale) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update regional setting");

		root.setEL("locale", locale.trim());
	}

	public void updateMonitorEnabled(boolean updateMonitorEnabled) throws SecurityException {
		checkWriteAccess();
		_updateMonitorEnabled(updateMonitorEnabled);
	}

	void _updateMonitorEnabled(boolean updateMonitorEnabled) {
		Struct monitoring = ConfigUtil.getAsStruct("monitoring", root);
		monitoring.setEL(KeyConstants._enabled, updateMonitorEnabled);
	}

	public void updateScriptProtect(String strScriptProtect) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update script protect");

		root.setEL("scriptProtect", strScriptProtect.trim());
	}

	public void updateAllowURLRequestTimeout(Boolean allowURLRequestTimeout) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update AllowURLRequestTimeout");

		root.setEL("requestTimeoutInURL", Caster.toString(allowURLRequestTimeout, ""));
	}

	public void updateScriptProtect(int scriptProtect) throws SecurityException {
		updateScriptProtect(AppListenerUtil.translateScriptProtect(scriptProtect));
	}

	/**
	 * update the timeZone
	 * 
	 * @param timeZone
	 * @throws SecurityException
	 */
	public void updateTimeZone(String timeZone) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update regional setting");

		root.setEL("timezone", timeZone.trim());

	}

	public void updateComponentDeepSearch(Boolean deepSearch) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update component setting");
		if (deepSearch != null) root.setEL("componentDeepSearch", Caster.toString(deepSearch.booleanValue()));
		else {
			if (root.containsKey("componentDeepSearch")) rem(root, "componentDeepSearch");
		}

	}

	public void updateComponentDefaultImport(String componentDefaultImport) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update component setting");
		root.setEL("componentAutoImport", componentDefaultImport);
	}

	public void updateReturnFormat(String returnFormat) throws SecurityException, ExpressionException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update component setting");
		root.setEL("returnFormat", UDFUtil.toReturnFormat(UDFUtil.toReturnFormat(returnFormat))); // i make a double toReturnFormat to validate the input
	}

	/**
	 * update the Component Data Member default access type
	 * 
	 * @param strAccess
	 * @throws SecurityException
	 * @throws ApplicationException
	 */
	public void updateComponentDataMemberDefaultAccess(String strAccess) throws SecurityException, ApplicationException {
		checkWriteAccess();

		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update component setting");

		if (StringUtil.isEmpty(strAccess)) {
			root.setEL("componentDataMemberAccess", "");
		}
		else {
			root.setEL("componentDataMemberAccess", ComponentUtil.toStringAccess(ComponentUtil.toIntAccess(strAccess)));
		}
	}

	/**
	 * update the Component Data Member default access type
	 * 
	 * @param triggerDataMember
	 * @throws SecurityException
	 */
	public void updateTriggerDataMember(Boolean triggerDataMember) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update trigger-data-member");

		root.setEL("componentImplicitNotation", Caster.toString(triggerDataMember, ""));
	}

	public void updateComponentUseShadow(Boolean useShadow) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update use-shadow");

		root.setEL("componentUseVariablesScope", Caster.toString(useShadow, ""));
	}

	public void updateComponentLocalSearch(Boolean componentLocalSearch) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update component Local Search");

		root.setEL("componentLocalSearch", Caster.toString(componentLocalSearch, ""));
	}

	public void updateComponentPathCache(Boolean componentPathCache) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update component Cache Path");

		if (!Caster.toBooleanValue(componentPathCache, false)) config.clearComponentCache();
		root.setEL("componentUseCachePath", Caster.toString(componentPathCache, ""));
	}

	public void updateCTPathCache(Boolean ctPathCache) throws SecurityException {
		checkWriteAccess();
		if (!ConfigUtil.hasAccess(config, SecurityManager.TYPE_CUSTOM_TAG)) throw new SecurityException("no access to update custom tag setting");

		if (!Caster.toBooleanValue(ctPathCache, false)) config.clearCTCache();
		root.setEL("customTagUseCachePath", Caster.toString(ctPathCache, ""));
	}

	public void updateSecurity(String varUsage, Boolean limitEvaluation) throws SecurityException {
		checkWriteAccess();
		Struct el = _getRootElement("security");

		if (el != null) {
			if (!StringUtil.isEmpty(varUsage)) el.setEL("variableUsage", Caster.toString(varUsage));
			else rem(el, "variableUsage");

			if (limitEvaluation != null) el.setEL("limitEvaluation", limitEvaluation);
			else rem(el, "limitEvaluation");
		}

	}

	/**
	 * updates if debugging or not
	 * 
	 * @param debug if value is null server setting is used
	 * @throws SecurityException
	 */
	public void updateDebug(Boolean debug, Boolean template, Boolean database, Boolean exception, Boolean tracing, Boolean dump, Boolean timer, Boolean implicitAccess,
			Boolean queryUsage, Boolean thread) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_DEBUGGING);
		if (!hasAccess) throw new SecurityException("no access to change debugging settings");

		if (debug != null) root.setEL("debuggingEnabled", debug.booleanValue());
		else rem(root, "debuggingEnabled");

		if (database != null) root.setEL("debuggingDatabase", database.booleanValue());
		else rem(root, "debuggingDatabase");

		if (template != null) root.setEL("debuggingTemplate", template.booleanValue());
		else rem(root, "debuggingTemplate");

		if (exception != null) root.setEL("debuggingException", exception.booleanValue());
		else rem(root, "debuggingException");

		if (tracing != null) root.setEL("debuggingTracing", tracing.booleanValue());
		else rem(root, "debuggingTracing");

		if (dump != null) root.setEL("debuggingDump", dump.booleanValue());
		else rem(root, "debuggingDump");

		if (timer != null) root.setEL("debuggingTimer", timer.booleanValue());
		else rem(root, "debuggingTimer");

		if (implicitAccess != null) root.setEL("debuggingImplicitAccess", implicitAccess.booleanValue());
		else rem(root, "debuggingImplicitAccess");

		if (queryUsage != null) root.setEL("debuggingQueryUsage", queryUsage.booleanValue());
		else rem(root, "debuggingQueryUsage");

		if (thread != null) root.setEL("debuggingThread", thread.booleanValue());
		else rem(root, "debuggingThread");
	}

	public void updateMonitoring(Boolean debug, Boolean metric, Boolean doc, Boolean test) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_DEBUGGING);
		if (!hasAccess) throw new SecurityException("no access to change monitoring settings");

		if (debug != null) root.setEL("showDebug", debug.booleanValue());
		else rem(root, "showDebug");

		if (metric != null) root.setEL("showMetric", metric.booleanValue());
		else rem(root, "showMetric");

		if (doc != null) root.setEL("showDoc", doc.booleanValue());
		else rem(root, "showDoc");

		if (test != null) root.setEL("showTest", test.booleanValue());
		else rem(root, "showTest");
	}

	/**
	 * updates the ErrorTemplate
	 * 
	 * @param template
	 * @throws SecurityException
	 */
	public void updateErrorTemplate(int statusCode, String template) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to change error settings");

		if (statusCode == 404) root.setEL("errorMissingTemplate", template);
		else root.setEL("errorGeneralTemplate", template);
	}

	public void updateErrorStatusCode(Boolean doStatusCode) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to change error settings");

		root.setEL("errorStatusCode", Caster.toString(doStatusCode, ""));
	}

	public void updateRegexType(String type) throws PageException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to change regex settings");

		if (StringUtil.isEmpty(type)) rem(root, "regexType");
		else root.setEL("regexType", RegexFactory.toType(RegexFactory.toType(type), "perl"));
	}

	/**
	 * updates the DebugTemplate
	 * 
	 * @param template
	 * @throws SecurityException
	 */
	public void updateComponentDumpTemplate(String template) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update component setting");

		root.setEL("componentDumpTemplate", template);
	}

	private Struct _getRootElement(String name) {
		return ConfigUtil.getAsStruct(name, root);
	}

	/**
	 * @param setting
	 * @param file
	 * @param directJavaAccess
	 * @param mail
	 * @param datasource
	 * @param mapping
	 * @param customTag
	 * @param cfxSetting
	 * @param cfxUsage
	 * @param debugging
	 * @param search
	 * @param scheduledTasks
	 * @param tagExecute
	 * @param tagImport
	 * @param tagObject
	 * @param tagRegistry
	 * @throws SecurityException
	 */
	public void updateDefaultSecurity(short setting, short file, Resource[] fileAccess, short directJavaAccess, short mail, short datasource, short mapping, short remote,
			short customTag, short cfxSetting, short cfxUsage, short debugging, short search, short scheduledTasks, short tagExecute, short tagImport, short tagObject,
			short tagRegistry, short cache, short gateway, short orm, short accessRead, short accessWrite) throws SecurityException {
		checkWriteAccess();

		Struct security = _getRootElement("security");
		updateSecurityFileAccess(security, fileAccess, file);
		security.setEL("setting", SecurityManagerImpl.toStringAccessValue(setting));
		security.setEL("file", SecurityManagerImpl.toStringAccessValue(file));
		security.setEL("direct_java_access", SecurityManagerImpl.toStringAccessValue(directJavaAccess));
		security.setEL("mail", SecurityManagerImpl.toStringAccessValue(mail));
		security.setEL("datasource", SecurityManagerImpl.toStringAccessValue(datasource));
		security.setEL("mapping", SecurityManagerImpl.toStringAccessValue(mapping));
		security.setEL("remote", SecurityManagerImpl.toStringAccessValue(remote));
		security.setEL("custom_tag", SecurityManagerImpl.toStringAccessValue(customTag));
		security.setEL("cfx_setting", SecurityManagerImpl.toStringAccessValue(cfxSetting));
		security.setEL("cfx_usage", SecurityManagerImpl.toStringAccessValue(cfxUsage));
		security.setEL("debugging", SecurityManagerImpl.toStringAccessValue(debugging));
		security.setEL("search", SecurityManagerImpl.toStringAccessValue(search));
		security.setEL("scheduled_task", SecurityManagerImpl.toStringAccessValue(scheduledTasks));

		security.setEL("tag_execute", SecurityManagerImpl.toStringAccessValue(tagExecute));
		security.setEL("tag_import", SecurityManagerImpl.toStringAccessValue(tagImport));
		security.setEL("tag_object", SecurityManagerImpl.toStringAccessValue(tagObject));
		security.setEL("tag_registry", SecurityManagerImpl.toStringAccessValue(tagRegistry));
		security.setEL("cache", SecurityManagerImpl.toStringAccessValue(cache));
		security.setEL("gateway", SecurityManagerImpl.toStringAccessValue(gateway));
		security.setEL("orm", SecurityManagerImpl.toStringAccessValue(orm));

		security.setEL("access_read", SecurityManagerImpl.toStringAccessRWValue(accessRead));
		security.setEL("access_write", SecurityManagerImpl.toStringAccessRWValue(accessWrite));

	}

	public void updateDefaultSecurity(short file, Resource[] fileAccess, short directJavaAccess, short cfxUsage, short tagExecute, short tagImport, short tagObject,
			short tagRegistry, short accessRead, short accessWrite) throws SecurityException {
		checkWriteAccess();

		Struct security = _getRootElement("security");
		updateSecurityFileAccess(security, fileAccess, file);
		security.setEL("file", SecurityManagerImpl.toStringAccessValue(file));
		security.setEL("direct_java_access", SecurityManagerImpl.toStringAccessValue(directJavaAccess));
		security.setEL("cfx_usage", SecurityManagerImpl.toStringAccessValue(cfxUsage));
		security.setEL("tag_execute", SecurityManagerImpl.toStringAccessValue(tagExecute));
		security.setEL("tag_import", SecurityManagerImpl.toStringAccessValue(tagImport));
		security.setEL("tag_object", SecurityManagerImpl.toStringAccessValue(tagObject));
		security.setEL("tag_registry", SecurityManagerImpl.toStringAccessValue(tagRegistry));
		security.setEL("access_read", SecurityManagerImpl.toStringAccessRWValue(accessRead));
		security.setEL("access_write", SecurityManagerImpl.toStringAccessRWValue(accessWrite));
	}

	public void updateDefaultSecurity(short accessRead, short accessWrite) throws SecurityException {
		checkWriteAccess();

		Struct security = _getRootElement("security");

		security.setEL("access_read", SecurityManagerImpl.toStringAccessRWValue(accessRead));
		security.setEL("access_write", SecurityManagerImpl.toStringAccessRWValue(accessWrite));

	}

	private void removeSecurityFileAccess(Struct parent) {
		Array children = ConfigUtil.getAsArray("fileAccess", parent);
		Key[] keys = children.keys();
		// remove existing
		if (children.size() > 0) {
			for (int i = keys.length - 1; i >= 0; i--) {
				Key key = keys[i];
				children.removeEL(key);
			}
		}
	}

	private void updateSecurityFileAccess(Struct parent, Resource[] fileAccess, short file) {
		removeSecurityFileAccess(parent);

		// insert
		if (!ArrayUtil.isEmpty(fileAccess) && file != SecurityManager.VALUE_ALL) {
			Struct fa;
			Array children = ConfigUtil.getAsArray("fileAccess", parent);
			for (int i = 0; i < fileAccess.length; i++) {
				fa = new StructImpl();
				fa.setEL("path", fileAccess[i].getAbsolutePath());
				children.appendEL(fa);
			}
		}

	}

	/**
	 * update a security manager that match the given id
	 * 
	 * @param id
	 * @param setting
	 * @param file
	 * @param fileAccess
	 * @param directJavaAccess
	 * @param mail
	 * @param datasource
	 * @param mapping
	 * @param customTag
	 * @param cfxSetting
	 * @param cfxUsage
	 * @param debugging
	 * @param search
	 * @param scheduledTasks
	 * @param tagExecute
	 * @param tagImport
	 * @param tagObject
	 * @param tagRegistry
	 * @throws SecurityException
	 * @throws ApplicationException
	 */
	public void updateSecurity(String id, short setting, short file, Resource[] fileAccess, short directJavaAccess, short mail, short datasource, short mapping, short remote,
			short customTag, short cfxSetting, short cfxUsage, short debugging, short search, short scheduledTasks, short tagExecute, short tagImport, short tagObject,
			short tagRegistry, short cache, short gateway, short orm, short accessRead, short accessWrite) throws SecurityException, ApplicationException {
		checkWriteAccess();

		Struct security = _getRootElement("security");
		Array children = ConfigUtil.getAsArray("accessor", security);
		Struct accessor = null;
		for (int i = 1; i <= children.size(); i++) {
			Struct tmp = Caster.toStruct(children.get(i, null), null);
			if (tmp == null) continue;

			if (id.equals(tmp.get("id", ""))) {
				accessor = tmp;
			}
		}
		if (accessor == null) throw new ApplicationException("there is no Security Manager for id [" + id + "]");
		updateSecurityFileAccess(accessor, fileAccess, file);

		accessor.setEL("setting", SecurityManagerImpl.toStringAccessValue(setting));
		accessor.setEL("file", SecurityManagerImpl.toStringAccessValue(file));
		accessor.setEL("direct_java_access", SecurityManagerImpl.toStringAccessValue(directJavaAccess));
		accessor.setEL("mail", SecurityManagerImpl.toStringAccessValue(mail));
		accessor.setEL("datasource", SecurityManagerImpl.toStringAccessValue(datasource));
		accessor.setEL("mapping", SecurityManagerImpl.toStringAccessValue(mapping));
		accessor.setEL("remote", SecurityManagerImpl.toStringAccessValue(remote));
		accessor.setEL("custom_tag", SecurityManagerImpl.toStringAccessValue(customTag));
		accessor.setEL("cfx_setting", SecurityManagerImpl.toStringAccessValue(cfxSetting));
		accessor.setEL("cfx_usage", SecurityManagerImpl.toStringAccessValue(cfxUsage));
		accessor.setEL("debugging", SecurityManagerImpl.toStringAccessValue(debugging));
		accessor.setEL("search", SecurityManagerImpl.toStringAccessValue(search));
		accessor.setEL("scheduled_task", SecurityManagerImpl.toStringAccessValue(scheduledTasks));
		accessor.setEL("cache", SecurityManagerImpl.toStringAccessValue(cache));
		accessor.setEL("gateway", SecurityManagerImpl.toStringAccessValue(gateway));
		accessor.setEL("orm", SecurityManagerImpl.toStringAccessValue(orm));

		accessor.setEL("tag_execute", SecurityManagerImpl.toStringAccessValue(tagExecute));
		accessor.setEL("tag_import", SecurityManagerImpl.toStringAccessValue(tagImport));
		accessor.setEL("tag_object", SecurityManagerImpl.toStringAccessValue(tagObject));
		accessor.setEL("tag_registry", SecurityManagerImpl.toStringAccessValue(tagRegistry));

		accessor.setEL("access_read", SecurityManagerImpl.toStringAccessRWValue(accessRead));
		accessor.setEL("access_write", SecurityManagerImpl.toStringAccessRWValue(accessWrite));
	}

	/**
	 * @return returns the default password
	 * @throws SecurityException
	 */
	public Password getDefaultPassword() throws SecurityException {
		checkReadAccess();
		return config.getDefaultPassword();
	}

	/**
	 * @param password
	 * @throws SecurityException
	 * @throws IOException
	 * @throws DOMException
	 */
	public void updateDefaultPassword(String password) throws SecurityException, IOException {
		// MUST this is not very good, make it better
		checkWriteAccess();
		config.setDefaultPassword(PasswordImpl.writeToStruct(root, password, true));
	}

	public void removeDefaultPassword() throws SecurityException {
		checkWriteAccess();
		PasswordImpl.removeFromStruct(root, true);
		config.resetDefaultPassword();
	}

	/**
	 * session type update
	 * 
	 * @param type
	 * @throws SecurityException
	 */
	public void updateSessionType(String type) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		type = type.toLowerCase().trim();

		root.setEL("sessionType", type);
	}

	public void updateLocalMode(String mode) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("no access to update scope setting");

		mode = mode.toLowerCase().trim();
		root.setEL("localScopeMode", mode);
	}

	public void updateRestList(Boolean list) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = true;
		if (!hasAccess) throw new SecurityException("no access to update rest setting");

		Struct rest = _getRootElement("rest");
		if (list == null) {
			if (rest.containsKey("list")) rem(rest, "list");
		}
		else rest.setEL("list", Caster.toString(list.booleanValue()));
	}

	/**
	 * updates update settingd for Lucee
	 * 
	 * @param type
	 * @param location
	 * @throws SecurityException
	 */
	public void updateUpdate(String type, String location) throws SecurityException {
		checkWriteAccess();

		root.setEL("updateType", type);
		try {
			location = HTTPUtil.toURL(location, HTTPUtil.ENCODED_AUTO).toString();
		}
		catch (Throwable e) {
			ExceptionUtil.rethrowIfNecessary(e);
		}
		root.setEL("updateLocation", location);
	}

	/**
	 * creates an individual security manager based on the default security manager
	 * 
	 * @param id
	 * @throws DOMException
	 * @throws PageException
	 */
	public void createSecurityManager(Password password, String id) throws PageException {
		checkWriteAccess();
		ConfigServerImpl cs = (ConfigServerImpl) ConfigUtil.getConfigServer(config, password);
		SecurityManagerImpl dsm = (SecurityManagerImpl) cs.getDefaultSecurityManager().cloneSecurityManager();
		cs.setSecurityManager(id, dsm);

		Struct security = _getRootElement("security");
		Struct accessor = null;

		Array children = ConfigUtil.getAsArray("accessor", security);
		for (int i = 1; i <= children.size(); i++) {
			Struct tmp = Caster.toStruct(children.get(i, null), null);
			if (tmp == null) continue;

			if (id.equals(tmp.get("id"))) {
				accessor = tmp;
			}
		}
		if (accessor == null) {
			accessor = new StructImpl(Struct.TYPE_LINKED);
			children.appendEL(accessor);
		}

		updateSecurityFileAccess(accessor, dsm.getCustomFileAccess(), dsm.getAccess(SecurityManager.TYPE_FILE));

		accessor.setEL("id", id);
		accessor.setEL("setting", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_SETTING)));
		accessor.setEL("file", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_FILE)));
		accessor.setEL("direct_java_access", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_DIRECT_JAVA_ACCESS)));
		accessor.setEL("mail", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_MAIL)));
		accessor.setEL("datasource", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_DATASOURCE)));
		accessor.setEL("mapping", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_MAPPING)));
		accessor.setEL("custom_tag", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_CUSTOM_TAG)));
		accessor.setEL("cfx_setting", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_CFX_SETTING)));
		accessor.setEL("cfx_usage", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_CFX_USAGE)));
		accessor.setEL("debugging", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_DEBUGGING)));
		accessor.setEL("cache", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManagerImpl.TYPE_CACHE)));
		accessor.setEL("gateway", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManagerImpl.TYPE_GATEWAY)));
		accessor.setEL("orm", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManagerImpl.TYPE_ORM)));

		accessor.setEL("tag_execute", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_TAG_EXECUTE)));
		accessor.setEL("tag_import", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_TAG_IMPORT)));
		accessor.setEL("tag_object", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_TAG_OBJECT)));
		accessor.setEL("tag_registry", SecurityManagerImpl.toStringAccessValue(dsm.getAccess(SecurityManager.TYPE_TAG_REGISTRY)));

	}

	/**
	 * remove security manager matching given id
	 * 
	 * @param id
	 * @throws PageException
	 */
	public void removeSecurityManager(Password password, String id) throws PageException {
		checkWriteAccess();
		((ConfigServerImpl) ConfigUtil.getConfigServer(config, password)).removeSecurityManager(id);

		Array children = ConfigUtil.getAsArray("security", "accessor", root);
		Key[] keys = children.keys();
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			String n = ConfigUtil.getAsString("id", tmp, "");
			if (id.equals(n)) {
				children.removeEL(key);
			}
		}
	}

	/**
	 * LDEV-7027: updates the core to the newest version available for the current version, the update
	 * is resolved and downloaded with the Maven classes (no longer the update provider). Does nothing
	 * when there is no newer version.
	 */
	public void runUpdate(Password password) throws PageException {
		checkWriteAccess();
		ConfigServerImpl cs = (ConfigServerImpl) ConfigUtil.getConfigServer(config, password);
		lucee.runtime.config.maven.Version available = getCoreUpdate(cs);
		if (available == null) return;
		mvnChangeVersionTo(available, password, cs.getIdentification());
	}

	/**
	 * LDEV-7027: the running core version as Maven version
	 */
	public static lucee.runtime.config.maven.Version getCurrentCoreVersion(Config config) throws IOException {
		return lucee.runtime.config.maven.Version.parseVersion(ConfigUtil.getConfigServerImpl(config).getEngine().getInfo().getVersion().toString());
	}

	/**
	 * LDEV-7027: all core versions in the repositories used for an update of the running version
	 */
	public static java.util.List<lucee.runtime.config.maven.Version> listCoreVersionsForUpdate(Config config) throws PageException {
		try {
			lucee.runtime.config.maven.Version current = getCurrentCoreVersion(config);
			return new MavenUpdateProvider(MavenUpdateProvider.getCoreUpdateRepositories(current), MavenUpdateProvider.DEFAULT_GROUP, MavenUpdateProvider.DEFAULT_ARTIFACT).list();
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	/**
	 * LDEV-7027: the newest core version available (from the Maven repositories) for the running
	 * version, or null if there is none
	 */
	public static lucee.runtime.config.maven.Version getCoreUpdate(Config config) throws PageException {
		try {
			return MavenUpdateProvider.updateFor(config, getCurrentCoreVersion(config));
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	/**
	 * run update from cfml engine
	 * 
	 * @throws PageException
	 */
	public void removeLatestUpdate(Password password) throws PageException {
		_removeUpdate(password, true);
	}

	public void removeUpdate(Password password) throws PageException {
		_removeUpdate(password, false);
	}

	private void _removeUpdate(Password password, boolean onlyLatest) throws PageException {
		checkWriteAccess();

		ConfigServerImpl cs = (ConfigServerImpl) ConfigUtil.getConfigServer(config, password);

		try {
			CFMLEngineFactory factory = cs.getEngine().getCFMLEngineFactory();

			if (onlyLatest) {
				factory.removeLatestUpdate(cs.getPassword());
			}
			else factory.removeUpdate(cs.getPassword());

		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	/**
	 * LDEV-7027: same as {@link #mvnChangeVersionTo}, the core is loaded with the Maven classes
	 */
	public void changeVersionTo(Version version, Password password, Identification id) throws PageException {
		lucee.runtime.config.maven.Version v = toVersion(version.toString(), null);
		if (v == null) throw new ApplicationException("Invalid version [" + version + "]");
		mvnChangeVersionTo(v, password, id);
	}

	public static lucee.runtime.config.maven.Version toVersion(String version, final lucee.runtime.config.maven.Version defaultValue) {
		// remove extension if there is any
		final int rIndex = version.lastIndexOf(".lco");
		if (rIndex != -1) version = version.substring(0, rIndex);
		return lucee.runtime.config.maven.Version.parseVersion(version, defaultValue);
	}

	public void mvnChangeVersionTo(lucee.runtime.config.maven.Version version, Password password, Identification id) throws PageException {
		checkWriteAccess();
		ConfigServerImpl cs = (ConfigServerImpl) ConfigUtil.getConfigServer(config, password);

		Log logger = cs.getLog("deploy");

		try {
			CFMLEngineFactory factory = cs.getEngine().getCFMLEngineFactory();
			cleanUp(factory, cs);
			// do we have the core file?
			final File patchDir = factory.getPatchDirectory();
			File localPath = new File(version.toString() + ".lco");

			if (!localPath.isFile()) {
				localPath = null;
				lucee.runtime.config.maven.Version v;
				final File[] patches = patchDir.listFiles(new ExtensionFilter(new String[] { ".lco" }));
				for (final File patch: patches) {
					v = toVersion(patch.getName(), null);
					// not a valid file get deleted
					if (v == null) {
						patch.delete();
					}
					else {
						if (v.equals(version)) { // match!
							localPath = patch;
						}
						// delete newer files
						else if (lucee.runtime.config.maven.Version.compare(v, version) > 0) {
							patch.delete();
						}
					}
				}
			}

			// download patch
			if (localPath == null) {

				mvnDownloadCore(factory, version, id);
			}

			logger.log(Log.LEVEL_INFO, "Update-Engine", "Installing Lucee version [" + version + "] (previous version was [" + cs.getEngine().getInfo().getVersion() + "])");

			factory.restart(password);
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	private void cleanUp(CFMLEngineFactory factory, ConfigServerImpl cs) throws IOException {
		cs.shutdown();
		final File patchDir = factory.getPatchDirectory();
		final File[] patches = patchDir.listFiles(new ExtensionFilter(new String[] { ".lco" }));
		for (final File patch: patches) {
			if (!IsZipFile.invoke(patch)) patch.delete();
		}
	}

	private File mvnDownloadCore(CFMLEngineFactory factory, lucee.runtime.config.maven.Version version, Identification id) throws IOException, PageException {
		try {
			// LDEV-7027: resolved, downloaded and verified by the Maven classes
			return new MavenUpdateProvider(MavenUpdateProvider.getCoreUpdateRepositories(version), MavenUpdateProvider.DEFAULT_GROUP, MavenUpdateProvider.DEFAULT_ARTIFACT)
					.downloadCore(version, factory.getPatchDirectory());
		}
		catch (PageException | IOException e) {
			throw e;
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	/**
	 * run update from cfml engine
	 * 
	 * @throws PageException
	 */
	public void restart(Password password) throws PageException {
		checkWriteAccess();
		ConfigServerImpl cs = (ConfigServerImpl) ConfigUtil.getConfigServer(config, password);
		CFMLEngineFactory factory = cs.getEngine().getCFMLEngineFactory();

		synchronized (factory) {
			try {
				cleanUp(factory, cs);
				factory.restart(cs.getPassword());
			}
			catch (Exception e) {
				throw Caster.toPageException(e);
			}
		}
	}

	public void restart(ConfigServerImpl cs) throws PageException {
		CFMLEngineFactory factory = cs.getCFMLEngine().getCFMLEngineFactory();

		synchronized (factory) {
			try {
				cs.shutdown();

				// Get a lookup instance for accessing private methods
				MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(factory.getClass(), MethodHandles.lookup());

				// Define the method type (return type and parameter types)
				MethodType methodType = MethodType.methodType(boolean.class);

				// Find the private method handle
				MethodHandle restartHandle = lookup.findVirtual(factory.getClass(), "_restart", methodType);

				// Invoke the method handle
				restartHandle.invoke(factory);
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
				throw Caster.toPageException(t);
			}
		}
	}

	public void updateWebCharset(String charset) throws PageException {
		checkWriteAccess();

		if (StringUtil.isEmpty(charset)) {
			root.setEL("webCharset", "UTF-8");
		}
		else {
			charset = checkCharset(charset);
			root.setEL("webCharset", charset);
		}
	}

	public void updateResourceCharset(String charset) throws PageException {
		checkWriteAccess();

		if (StringUtil.isEmpty(charset)) {
			rem(root, "resourceCharset");
		}
		else {
			charset = checkCharset(charset);
			root.setEL("resourceCharset", charset);
		}
	}

	public void updateTemplateCharset(String charset) throws PageException {

		checkWriteAccess();

		if (StringUtil.isEmpty(charset, true)) {
			rem(root, "templateCharset");
		}
		else {
			charset = checkCharset(charset);
			root.setEL("templateCharset", charset);
		}
	}

	private String checkCharset(String charset) throws PageException {
		charset = charset.trim();
		if ("system".equalsIgnoreCase(charset)) charset = SystemUtil.getCharset().name();
		else if ("jre".equalsIgnoreCase(charset)) charset = SystemUtil.getCharset().name();
		else if ("os".equalsIgnoreCase(charset)) charset = SystemUtil.getCharset().name();

		// check access
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) {
			throw new SecurityException("Access Denied to update regional setting");
		}

		// check encoding
		try {
			IOUtil.checkEncoding(charset);
		}
		catch (IOException e) {
			throw Caster.toPageException(e);
		}
		return charset;
	}

	private Resource getStoragDir(Config config) {
		Resource storageDir = config.getConfigDir().getRealResource("storage");
		if (!storageDir.exists()) storageDir.mkdirs();
		return storageDir;
	}

	public void storageSet(Config config, String key, Object value) throws ConverterException, IOException, SecurityException {
		checkWriteAccess();
		Resource storageDir = getStoragDir(config);
		Resource storage = storageDir.getRealResource(key + ".wddx");

		WDDXConverter converter = new WDDXConverter(config.getTimeZone(), true, true);
		String wddx = converter.serialize(value);
		IOUtil.write(storage, wddx, "UTF-8", false);
	}

	public Object storageGet(Config config, String key) throws ConverterException, IOException, SecurityException {
		checkReadAccess();
		Resource storageDir = getStoragDir(config);
		Resource storage = storageDir.getRealResource(key + ".wddx");
		if (!storage.exists()) throw new IOException("There is no storage named [" + key + "]");
		WDDXConverter converter = new WDDXConverter(config.getTimeZone(), true, true);
		return converter.deserialize(IOUtil.toString(storage, "UTF-8"), true);
	}

	public void updateCustomTagDeepSearch(boolean customTagDeepSearch) throws SecurityException {
		checkWriteAccess();
		if (!ConfigUtil.hasAccess(config, SecurityManager.TYPE_CUSTOM_TAG)) throw new SecurityException("Access Denied to update custom tag setting");

		root.setEL("customTagDeepSearch", Caster.toString(customTagDeepSearch));
	}

	public void resetId() throws PageException {
		checkWriteAccess();
		Resource res = config.getConfigDir().getRealResource("id");
		try {
			if (res.exists()) res.remove(false);
		}
		catch (IOException e) {
			throw Caster.toPageException(e);
		}

	}

	public void updateCustomTagLocalSearch(boolean customTagLocalSearch) throws SecurityException {
		checkWriteAccess();
		if (!ConfigUtil.hasAccess(config, SecurityManager.TYPE_CUSTOM_TAG)) throw new SecurityException("Access Denied to update custom tag setting");
		root.setEL("customTagLocalSearch", Caster.toString(customTagLocalSearch));
	}

	public void updateCustomTagExtensions(String extensions) throws PageException {
		checkWriteAccess();
		if (!ConfigUtil.hasAccess(config, SecurityManager.TYPE_CUSTOM_TAG)) throw new SecurityException("Access Denied to update custom tag setting");

		// check
		Array arr = ListUtil.listToArrayRemoveEmpty(extensions, ',');
		ListUtil.trimItems(arr);
		// throw new ApplicationException("you must define at least one extension");

		// update charset
		root.setEL("customTagExtensions", ListUtil.arrayToList(arr, ","));
	}

	public void updateRemoteClient(String label, String url, String type, String securityKey, String usage, String adminPassword, String serverUsername, String serverPassword,
			String proxyServer, String proxyUsername, String proxyPassword, String proxyPort) throws PageException {
		checkWriteAccess();

		// SNSN

		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_REMOTE);
		if (!hasAccess) throw new SecurityException("Access Denied to update remote client settings");

		Struct clients = _getRootElement("remoteClients");

		if (StringUtil.isEmpty(url)) throw new ExpressionException("[url] cannot be empty");
		if (StringUtil.isEmpty(securityKey)) throw new ExpressionException("[securityKey] cannot be empty");
		if (StringUtil.isEmpty(adminPassword)) throw new ExpressionException("[adminPassword] can not be empty");
		url = url.trim();
		securityKey = securityKey.trim();
		adminPassword = adminPassword.trim();

		Array children = ConfigUtil.getAsArray("remoteClient", clients);

		// Update
		for (int i = 1; i <= children.size(); i++) {
			Struct el = Caster.toStruct(children.get(i, null), null);
			if (el == null) continue;

			String _url = ConfigUtil.getAsString("url", el, "");
			if (_url != null && _url.equalsIgnoreCase(url)) {
				el.setEL("label", label);
				el.setEL("type", type);
				el.setEL("usage", usage);
				el.setEL("serverUsername", serverUsername);
				el.setEL("proxyServer", proxyServer);
				el.setEL("proxyUsername", proxyUsername);
				el.setEL("proxyPort", proxyPort);
				el.setEL("securityKey", ConfigUtil.encrypt(securityKey));
				el.setEL("adminPassword", ConfigUtil.encrypt(adminPassword));
				el.setEL("serverPassword", ConfigUtil.encrypt(serverPassword));
				el.setEL("proxyPassword", ConfigUtil.encrypt(proxyPassword));
				return;
			}
		}

		// Insert
		Struct el = new StructImpl(Struct.TYPE_LINKED);

		el.setEL("label", label);
		el.setEL("url", url);
		el.setEL("type", type);
		el.setEL("usage", usage);
		el.setEL("serverUsername", serverUsername);
		el.setEL("proxyServer", proxyServer);
		el.setEL("proxyUsername", proxyUsername);
		el.setEL("proxyPort", proxyPort);
		el.setEL("securityKey", ConfigUtil.encrypt(securityKey));
		el.setEL("adminPassword", ConfigUtil.encrypt(adminPassword));
		el.setEL("serverPassword", ConfigUtil.encrypt(serverPassword));
		el.setEL("proxyPassword", ConfigUtil.encrypt(proxyPassword));
		children.appendEL(el);
	}

	public void updateUpdateAdminMode(String mode, boolean merge, boolean keep) throws PageException {
		checkWriteAccess();

		if (StringUtil.isEmpty(mode, true)) return;
		mode = mode.trim();

		if (mode.equalsIgnoreCase("m") || mode.equalsIgnoreCase("multi") || mode.equalsIgnoreCase("multiple")) mode = "multi";
		else if (mode.equalsIgnoreCase("s") || mode.equalsIgnoreCase("single")) mode = "single";
		else throw new ApplicationException("invalid mode [" + mode + "], valid modes are [single,multi]");

		root.setEL(KeyConstants._mode, mode);
	}

	/*
	 * public static void main(String[] args) {
	 * 
	 * Struct server = new StructImpl(); { Array arr = new ArrayImpl();
	 * server.setEL("resourceProviders", arr);
	 * 
	 * Struct sct = new StructImpl(); sct.setEL("scheme", "susi2"); sct.setEL("aaa", "AAA1");
	 * sct.setEL("bbb", "BBB"); arr.appendEL(sct);
	 * 
	 * sct = new StructImpl(); sct.setEL("scheme", "susi"); sct.setEL("aaa", "AAA1"); sct.setEL("bbb",
	 * "BBB"); arr.appendEL(sct); }
	 * 
	 * Struct web = new StructImpl(); { Array arr = new ArrayImpl(); web.setEL("resourceProviders",
	 * arr);
	 * 
	 * Struct sct = new StructImpl(); sct.setEL("scheme", "susi"); sct.setEL("aaa", "AAA2");
	 * sct.setEL("ccc", "ccc"); arr.appendEL(sct);
	 * 
	 * sct = new StructImpl(); sct.setEL("scheme", "susi2"); sct.setEL("aaa", "AAA2"); sct.setEL("ccc",
	 * "ccc"); arr.appendEL(sct);
	 * 
	 * sct = new StructImpl(); sct.setEL("scheme", "susi3"); sct.setEL("aaa", "AAA2"); sct.setEL("ccc",
	 * "ccc"); arr.appendEL(sct); }
	 * 
	 * merge(server, web, ConfigAdmin.EXCLUDE_LIST, ARRAY_INDEX); }
	 */

	private static void merge(Struct server, Struct web, Set<Key> exludeList, Map<Key, Key> arrayIndex) {
		Iterator<Object> itt, ittt;
		Iterator<Entry<Key, Object>> it = web.entryIterator();
		while (it.hasNext()) {
			Entry<Key, Object> e = it.next();
			Key key = e.getKey();
			if (exludeList != null && exludeList.contains(key)) {
				continue;
			}
			Object exServer = server.get(key, null);
			Object exWeb = e.getValue();

			if (exServer instanceof Struct) {
				if (exWeb instanceof Struct) merge((Struct) exServer, (Struct) exWeb, null, null);
				else LogUtil.log(Log.LEVEL_ERROR, "merging", "cannot merge the key [" + key + "] into the server.json, because it is not a struct");
			}
			else if (exServer instanceof Array) {
				if (exWeb instanceof Array) {
					itt = ((Array) exWeb).valueIterator();
					Array trg = (Array) exServer;
					Key index = arrayIndex.get(key);

					boolean append = true;
					while (itt.hasNext()) {
						append = true;
						Object vWeb = itt.next();
						if (index != null) {
							Struct srcSct = Caster.toStruct(vWeb, null);
							String indexValueWeb = extractIndexValue(srcSct, index);
							if (indexValueWeb != null) {
								Iterator<Entry<Key, Object>> trgIt = trg.entryIterator();
								while (trgIt.hasNext()) {
									Entry<Key, Object> ee = trgIt.next();
									Struct trgSct = Caster.toStruct(ee.getValue(), null);
									String indexValueServer = extractIndexValue(trgSct, index);
									if (indexValueServer != null && indexValueWeb.equalsIgnoreCase(indexValueServer)) {
										trgSct.clear();
										merge(trgSct, srcSct, null, null);
										append = false;
									}
								}
							}

						}
						if (append) trg.appendEL(vWeb); // TODO some array have indexes, like for example "resourceprovider" has "Scheme", they need to be
						// observed when merging
					}
				}
				else LogUtil.log(Log.LEVEL_ERROR, "merging", "cannot merge the key [" + key + "] into the server.json, because it is not an array");
			}
			// can be null
			else {
				server.setEL(key, exWeb);
			}
		}

	}

	private static String extractIndexValue(Struct sct, Key index) {
		if (sct == null) return null;
		return Caster.toString(sct.get(index, null), null);
	}

	public void updateMonitor(ClassDefinition cd, String type, String name, boolean logEnabled) throws PageException {
		checkWriteAccess();
		_updateMonitor(cd, type, name, logEnabled);
	}

	void _updateMonitor(ClassDefinition cd, String type, String name, boolean logEnabled) throws PageException {
		stopMonitor(ConfigUtil.toMonitorType(type, Monitor.TYPE_INTERVAL), name);
		Struct parent = ConfigUtil.getAsStruct("monitoring", root);
		Array children = ConfigUtil.getAsArray("monitor", parent);

		Struct monitor = null;
		// Update
		Iterator<Object> it = children.valueIterator();
		while (it.hasNext()) {
			Struct el = Caster.toStruct(it.next(), null);
			if (el == null) continue;

			String _name = Caster.toString(el.get(KeyConstants._name, null), null);
			if (_name != null && _name.equalsIgnoreCase(name)) {
				monitor = el;
				break;
			}
		}

		// Insert
		if (monitor == null) {
			monitor = new StructImpl(Struct.TYPE_LINKED);
			children.appendEL(monitor);
		}
		setClass(monitor, null, "", cd);
		monitor.setEL("type", type);
		monitor.setEL("name", name);
		monitor.setEL("log", Caster.toString(logEnabled));
	}

	private void stopMonitor(int type, String name) {
		Monitor monitor = null;
		try {
			if (Monitor.TYPE_ACTION == type) monitor = config.getActionMonitor(name);
			else if (Monitor.TYPE_REQUEST == type) monitor = config.getRequestMonitor(name);
			else if (Monitor.TYPE_REQUEST == type) monitor = config.getIntervallMonitor(name);
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
		}
		IOUtil.closeEL(monitor);
	}

	protected static void removeCacheHandler(ConfigPro config, String id, boolean reload) throws IOException, PageException, BundleException, ConverterException {
		ConfigAdmin admin = new ConfigAdmin(config, null, true);
		admin._removeCacheHandler(id);
		admin.storeAndReload(false, true, false, false);
		ConfigUtil.getConfigServerImpl(config).resetCacheHandlers();
		admin.storeAndReload(false, false, reload, false);
	}

	private void _removeCache(ClassDefinition cd) {
		Array children = ConfigUtil.getAsArray("cacheClasses", root);
		Key[] keys = children.keys();
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			Struct el = Caster.toStruct(children.get(key, null), null);
			if (el == null) continue;

			String _class = ConfigUtil.getAsString("virtual", el, null);
			if (_class != null && _class.equalsIgnoreCase(cd.getClassName())) {
				children.removeEL(key);
				break;
			}
		}
	}

	private void _removeCacheHandler(String id) {
		Struct handlers = ConfigUtil.getAsStruct("cacheHandlers", root);
		Key[] keys = handlers.keys();
		for (Key key: keys) {
			String _id = key.getString();
			if (_id.equalsIgnoreCase(id)) {
				Struct el = Caster.toStruct(handlers.get(key, null), null);
				if (el == null) continue;
				handlers.removeEL(key);
				break;
			}
		}
	}

	public void updateCacheHandler(String id, ClassDefinition cd) throws PageException {
		checkWriteAccess();
		_updateCacheHandler(id, cd);
	}

	private void _updateCache(ClassDefinition cd) throws PageException {
		Array children = ConfigUtil.getAsArray("cacheClasses", root);
		Struct ch = null;
		// Update
		for (int i = 1; i <= children.size(); i++) {
			Struct el = Caster.toStruct(children.get(i, null), null);
			if (el == null) continue;

			String _class = ConfigUtil.getAsString("class", el, null);
			if (_class != null && _class.equalsIgnoreCase(cd.getClassName())) {
				ch = el;
				break;
			}
		}

		// Insert
		if (ch == null) {
			ch = new StructImpl(Struct.TYPE_LINKED);
			children.appendEL(ch);
		}
		setClass(ch, null, "", cd);
	}

	private void _updateCacheHandler(String id, ClassDefinition cd) throws PageException {
		Struct handlers = ConfigUtil.getAsStruct("cacheHandlers", root);
		Iterator<Entry<Key, Object>> it = handlers.entryIterator();
		Struct ch = null;
		// Update
		Entry<Key, Object> entry;
		while (it.hasNext()) {
			entry = it.next();
			String _id = entry.getKey().getString();
			if (_id != null && _id.equalsIgnoreCase(id)) {
				Struct el = Caster.toStruct(entry.getValue(), null);
				if (el == null) continue;
				ch = el;
				break;
			}
		}

		// Insert
		if (ch == null) {
			ch = new StructImpl(Struct.TYPE_LINKED);
			handlers.setEL(id, ch);
		}
		setClass(ch, null, "", cd);
	}

	public void updateExecutionLog(ClassDefinition cd, Struct args, boolean enabled) throws PageException {
		Struct el = _getRootElement("executionLog");
		setClass(el, null, "", cd);
		el.setEL("arguments", args);
		el.setEL("enabled", Caster.toString(enabled));
	}

	public void removeMonitor(String type, String name) throws SecurityException {
		checkWriteAccess();
		_removeMonitor(type, name);
	}

	void _removeMonitor(String type, String name) {

		stopMonitor(ConfigUtil.toMonitorType(type, Monitor.TYPE_INTERVAL), name);

		Array children = ConfigUtil.getAsArray("monitors", root);
		Key[] keys = children.keys();
		for (Key key: keys) {
			String _name = key.getString();
			if (_name != null && _name.equalsIgnoreCase(name)) {
				children.removeEL(key);
			}
		}
	}

	public void removeCacheHandler(String id) {
		Struct handlers = ConfigUtil.getAsStruct("cacheHandlers", root);
		Key[] keys = handlers.keys();
		for (Key key: keys) {
			String _id = key.getString();
			if (_id.equalsIgnoreCase(id)) {
				Struct el = Caster.toStruct(handlers.get(key, null), null);
				if (el == null) continue;
				handlers.removeEL(key);
				break;
			}
		}
	}

	public void updateExtensionInfo(boolean enabled) {
		root.setEL("extensionEnabled", enabled);
	}

	public void updateRHExtensionProvider(String strUrl) throws MalformedURLException, PageException {
		updateExtensionProvider(strUrl);
	}

	public void updateExtensionProvider(String strUrl) throws MalformedURLException, PageException {
		Array children = ConfigUtil.getAsArray("extensionProviders", root);
		strUrl = strUrl.trim();

		URL _url = HTTPUtil.toURL(strUrl, HTTPUtil.ENCODED_NO);
		strUrl = _url.toExternalForm();

		// Update
		String url;
		for (int i = 1; i <= children.size(); i++) {
			url = Caster.toString(children.get(i, null), null);
			if (url == null) continue;

			if (url.trim().equalsIgnoreCase(strUrl)) {
				return;
			}
		}

		// Insert
		children.prepend(strUrl);
	}

	public void removeExtensionProvider(String strUrl) {
		Array children = ConfigUtil.getAsArray("extensionProviders", root);
		Key[] keys = children.keys();
		strUrl = strUrl.trim();
		String url;
		for (int i = keys.length - 1; i >= 0; i--) {
			Key key = keys[i];
			url = Caster.toString(children.get(key, null), null);
			if (url == null) continue;

			if (url.trim().equalsIgnoreCase(strUrl)) {
				children.removeEL(key);
				return;
			}
		}
	}

	public void removeRHExtensionProvider(String strUrl) {
		removeExtensionProvider(strUrl);
	}

	public void resetORMSetting() throws SecurityException {
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_ORM);

		if (!hasAccess) throw new SecurityException("Access Denied to update ORM Settings");

		Object obj = root.get("orm", null);
		if (!(obj instanceof Struct)) {
			if (obj != null) rem(root, "orm");
			return;
		}
		Struct orm = (Struct) obj;

		// only the settings are reset, the engine definition installed by the ORM extension is kept
		for (Key key: orm.keys()) {
			if (!isORMEngineKey(key.getLowerString())) orm.removeEL(key);
		}
		if (orm.isEmpty()) rem(root, "orm");
	}

	private static boolean isORMEngineKey(String key) {
		// "engine" prefix, or without prefix as written by older versions
		return key.startsWith("engine") || key.equals("class") || key.equals("classname") || key.equals("class-name") || key.equals("maven") || key.equals("component")
				|| key.equals("bundlename") || key.equals("bundle-name") || key.equals("bundleversion") || key.equals("bundle-version");
	}

	public void updateORMSetting(ORMConfiguration oc) throws SecurityException {
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManagerImpl.TYPE_ORM);

		if (!hasAccess) throw new SecurityException("Access Denied to update ORM Settings");

		Struct orm = _getRootElement("orm");
		orm.setEL("autogenmap", Caster.toString(oc.autogenmap(), "true"));
		orm.setEL("eventHandler", Caster.toString(oc.eventHandler(), ""));
		orm.setEL("eventHandling", Caster.toString(oc.eventHandling(), "false"));
		orm.setEL("namingStrategy", Caster.toString(oc.namingStrategy(), ""));
		orm.setEL("flushAtRequestEnd", Caster.toString(oc.flushAtRequestEnd(), "true"));
		orm.setEL("cacheProvider", Caster.toString(oc.getCacheProvider(), ""));
		orm.setEL("cacheConfig", Caster.toString(oc.getCacheConfig(), "true"));
		orm.setEL("catalog", Caster.toString(oc.getCatalog(), ""));
		orm.setEL("dbCreate", ORMConfigurationImpl.dbCreateAsString(oc.getDbCreate()));
		orm.setEL("dialect", Caster.toString(oc.getDialect(), ""));
		orm.setEL("schema", Caster.toString(oc.getSchema(), ""));
		orm.setEL("logSql", Caster.toString(oc.logSQL(), "false"));
		orm.setEL("saveMapping", Caster.toString(oc.saveMapping(), "false"));
		orm.setEL("secondaryCacheEnabled", Caster.toString(oc.secondaryCacheEnabled(), "false"));
		orm.setEL("useDbForMapping", Caster.toString(oc.useDBForMapping(), "true"));
		orm.setEL("ormConfig", Caster.toString(oc.getOrmConfig(), ""));
		// misspelled keys written by older versions, they were never read
		rem(orm, "secondaryCacheEnable");
		rem(orm, "sqlCcript");

		if (oc.isDefaultCfcLocation()) {
			rem(orm, "cfcLocation");
		}
		else {
			Resource[] locations = oc.getCfcLocations();
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < locations.length; i++) {
				if (i != 0) sb.append(",");
				sb.append(locations[i].getAbsolutePath());
			}
			orm.setEL("cfcLocation", sb.toString());
		}

		orm.setEL("sqlScript", Caster.toString(oc.getSqlScript(), "true"));

	}

	public static void updateArchive(ConfigPro config, Resource arc, boolean reload) throws PageException {
		try {
			ConfigAdmin admin = new ConfigAdmin(config, null);
			admin.updateArchive(config, arc);
			admin.storeAndReload(false, true, reload, false);
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			throw Caster.toPageException(t);
		}
	}

	public static void updateCore(ConfigServerImpl config, Resource core, boolean reload) throws PageException {
		try {
			// get patches directory
			CFMLEngine engine = ConfigUtil.getEngine(config);
			ConfigServerImpl cs = config;
			Version v;
			v = CFMLEngineFactory.toVersion(core.getName(), null);
			Log logger = cs.getLog("deploy");
			File f = engine.getCFMLEngineFactory().getResourceRoot();
			Resource res = ResourcesImpl.getFileResourceProvider().getResource(f.getAbsolutePath());
			Resource pd = res.getRealResource("patches");
			if (!pd.exists()) pd.mkdirs();
			Resource pf = pd.getRealResource(core.getName());

			// move to patches directory
			core.moveTo(pf);
			core = pf;
			logger.log(Log.LEVEL_INFO, "Update-Engine", "Installing Lucee [" + v + "] (previous version was [" + cs.getEngine().getInfo().getVersion() + "] )");
			//
			ConfigAdmin admin = new ConfigAdmin(config, null);
			admin.restart(config);
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			DeployHandler.moveToFailedFolder(config.getDeployDirectory(), core);
			throw Caster.toPageException(t);
		}
	}

	public void updateArchive(Config config, Resource archive) throws PageException {
		Log logger = ThreadLocalPageContext.getLog(config, "deploy");
		String type = null, virtual = null, name = null;
		boolean readOnly, topLevel, hidden, physicalFirst;
		short inspect;
		Boolean singleton;
		int listMode, listType, inspectTemplateIntervalSlow, inspectTemplateIntervalFast;
		InputStream is = null;
		ZipFile file = null;
		try {
			file = new ZipFile(FileWrapper.toFile(archive));
			ZipEntry entry = file.getEntry("META-INF/MANIFEST.MF");

			// no manifest
			if (entry == null) {
				DeployHandler.moveToFailedFolder(config.getDeployDirectory(), archive);
				throw new ApplicationException("Cannot deploy " + Constants.NAME + " Archive [" + archive + "], file is to old, the file does not have a MANIFEST.");
			}

			is = file.getInputStream(entry);
			Manifest manifest = new Manifest(is);
			Attributes attr = manifest.getMainAttributes();

			// id = unwrap(attr.getValue("mapping-id"));
			type = StringUtil.unwrap(attr.getValue("mapping-type"));
			virtual = StringUtil.unwrap(attr.getValue("mapping-virtual-path"));
			name = ListUtil.trim(virtual, "/");
			readOnly = Caster.toBooleanValue(StringUtil.unwrap(attr.getValue("mapping-readonly")), false);
			topLevel = Caster.toBooleanValue(StringUtil.unwrap(attr.getValue("mapping-top-level")), false);

			listMode = ConfigUtil.toListenerMode(StringUtil.unwrap(attr.getValue("mapping-listener-mode")), -1);
			listType = ConfigUtil.toListenerType(StringUtil.unwrap(attr.getValue("mapping-listener-type")), -1);
			singleton = Caster.toBoolean(StringUtil.unwrap(attr.getValue("mapping-listener-singleton")), null);
			inspect = ConfigUtil.inspectTemplate(StringUtil.unwrap(attr.getValue("mapping-inspect")), Config.INSPECT_UNDEFINED);
			if (inspect == Config.INSPECT_UNDEFINED) {
				Boolean trusted = Caster.toBoolean(StringUtil.unwrap(attr.getValue("mapping-trusted")), null);
				if (trusted != null) {
					if (trusted.booleanValue()) inspect = ConfigPro.INSPECT_AUTO;
					else inspect = Config.INSPECT_ALWAYS;
				}
			}

			inspectTemplateIntervalSlow = Caster.toIntValue(StringUtil.unwrap(attr.getValue("mapping-inspect-interval-slow")), -1);
			inspectTemplateIntervalFast = Caster.toIntValue(StringUtil.unwrap(attr.getValue("mapping-inspect-interval-fast")), -1);

			hidden = Caster.toBooleanValue(StringUtil.unwrap(attr.getValue("mapping-hidden")), false);
			physicalFirst = Caster.toBooleanValue(StringUtil.unwrap(attr.getValue("mapping-physical-first")), false);
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			DeployHandler.moveToFailedFolder(config.getDeployDirectory(), archive);
			throw Caster.toPageException(t);
		}

		finally {
			try {
				IOUtil.close(is);
			}
			catch (IOException e) {
				throw Caster.toPageException(e);
			}
			ZipUtil.close(file);
		}
		try {
			Resource trgDir = config.getConfigDir().getRealResource("archives").getRealResource(type).getRealResource(name);
			Resource trgFile = trgDir.getRealResource(archive.getName());
			trgDir.mkdirs();

			// delete existing files

			ResourceUtil.deleteContent(trgDir, null);
			ResourceUtil.moveTo(archive, trgFile, true);
			logger.log(Log.LEVEL_INFO, "archive", "Add " + type + " mapping [" + virtual + "] with archive [" + trgFile.getAbsolutePath() + "]");
			if ("regular".equalsIgnoreCase(type)) _updateMapping(virtual, null, trgFile.getAbsolutePath(), "archive", inspect, inspectTemplateIntervalSlow,
					inspectTemplateIntervalFast, topLevel, listMode, listType, singleton, readOnly);
			else if ("cfc".equalsIgnoreCase(type))
				_updateComponentMapping(virtual, null, trgFile.getAbsolutePath(), "archive", inspect, inspectTemplateIntervalSlow, inspectTemplateIntervalFast);
			else if ("ct".equalsIgnoreCase(type))
				_updateCustomTag(virtual, null, trgFile.getAbsolutePath(), "archive", inspect, inspectTemplateIntervalSlow, inspectTemplateIntervalFast);
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			DeployHandler.moveToFailedFolder(config.getDeployDirectory(), archive);
			throw Caster.toPageException(t);
		}
	}

	public static RHExtension _updateRHExtension(ConfigPro config, ExtensionDefintion ext, ResetFilter filter, boolean reload, boolean force, short action) throws PageException {
		try {
			ConfigAdmin admin = new ConfigAdmin(config, null, true);
			return admin.updateRHExtension(config, ext, filter, reload, force, action);
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	public static RHExtension _updateRHExtension(ConfigPro config, Resource ext, ResetFilter filter, boolean reload, boolean force, short action) throws PageException {
		try {
			ConfigAdmin admin = new ConfigAdmin(config, null, true);
			return admin.updateRHExtension(config, ext, filter, reload, force, action);
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	protected static void _updateRHExtension(ConfigPro config, RHExtension rhext, ResetFilter filter, boolean reload, boolean force) throws PageException {
		try {
			ConfigAdmin admin = new ConfigAdmin(config, null, true);
			admin.updateExtension(config, rhext, filter, reload, force);
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	public RHExtension updateRHExtension(Config config, ExtensionDefintion ext, ResetFilter filter, boolean reload, boolean force, short action) throws PageException {
		RHExtension rhext = RHExtension.getInstance(config, ext);
		synchronized (SystemUtil.createToken("updateExtension", rhext.getId())) {
			try {
				rhext = RHExtension.getInstance(config, ext);
				if (RHExtension.ACTION_COPY == action) rhext.copyToInstalled(config);
				else if (RHExtension.ACTION_MOVE == action) rhext.moveToInstalled(config);
				rhext.validate(config);
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
				throw Caster.toPageException(t);
			}
			unSyncUpdateExtension(config, rhext, filter, reload, force);
		}
		return rhext;
	}

	public RHExtension updateRHExtension(Config config, Resource ext, ResetFilter filter, boolean reload, boolean force, short action) throws PageException {
		RHExtension rhext = RHExtension.getInstance(config, ext);
		synchronized (SystemUtil.createToken("updateExtension", rhext.getId())) {
			try {
				if (RHExtension.ACTION_COPY == action) rhext.copyToInstalled(config);
				else if (RHExtension.ACTION_MOVE == action) rhext.moveToInstalled(config);
				rhext.validate(config);
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
				if (ext != null) DeployHandler.moveToFailedFolder(ext.getParentResource(), ext);
				throw Caster.toPageException(t);
			}
			unSyncUpdateExtension(config, rhext, filter, reload, force);
		}
		return rhext;
	}

	private void updateExtension(Config config, RHExtension rhext, ResetFilter filter, boolean reload, boolean force) throws PageException {
		synchronized (SystemUtil.createToken("updateExtension", rhext.getId())) {
			unSyncUpdateExtension(config, rhext, filter, reload, force);
		}
	}

	private void unSyncUpdateExtension(Config config, RHExtension rhext, ResetFilter filter, boolean reload, boolean force) throws PageException {

		// MUST 7 rest all values set
		try {
			if (!force && _hasRHExtensionInstalled((ConfigPro) config, rhext.toExtensionDefinition()) != null) {

				throw new AlreadyInstalledExtension(rhext);
			}
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}

		ConfigPro ci = (ConfigPro) config;
		Log logger = ThreadLocalPageContext.getLog(ci, "deploy");
		String type = ci instanceof ConfigWeb ? "web" : "server";
		// load already installed previous version and uninstall the parts no longer needed
		String installedVersion = getInstalledExtensionVersion(ci, rhext.getId(), null);

		if (installedVersion != null && installedVersion.compareTo(rhext.getVersion()) != 0) {
			try {
				RHExtension existingRH = RHExtension.getInstance(config, rhext.getId(), installedVersion);
				synchronized (SystemUtil.createToken("updateExtension", existingRH.getId())) {
					unSyncRemoveExtension(config, existingRH, rhext, filter, true);
				}
				filter.add("resetExtensionDefinitions", "resetRHExtensions");

			}
			catch (Exception e) {
				logger.error("extension", e);
			}
		}

		// INSTALL
		try {

			// boolean clearTags=false,clearFunction=false;
			boolean reloadNecessary = false;

			// store to xml
			RHExtension.removeDuplicates(ConfigUtil.getAsArray("extensions", root));
			BundleDefinition[] existing = _updateExtension(ci, rhext);

			// this must happen after "store"
			cleanBundles(rhext, ci, existing);// clean after populating the new ones
			// ConfigWebAdmin.updateRHExtension(ci,rhext);

			ZipInputStream zis = new ZipInputStream(IOUtil.toBufferedInputStream(rhext.getExtensionFile().getInputStream()));
			ZipEntry entry;
			String path;
			String fileName;
			while ((entry = zis.getNextEntry()) != null) {
				path = entry.getName();
				fileName = fileName(entry);
				// jars
				if (!entry.isDirectory() && (startsWith(path, type, "jars") || startsWith(path, type, "jar") || startsWith(path, type, "bundles")
						|| startsWith(path, type, "bundle") || startsWith(path, type, "lib") || startsWith(path, type, "libs")) && (StringUtil.endsWithIgnoreCase(path, ".jar"))) {

					Object obj = ConfigAdmin.installBundle(config, zis, fileName, rhext.getVersion(), false, false);
					// jar is not a bundle, only a regular jar
					if (!(obj instanceof BundleFile)) {
						Resource tmp = (Resource) obj;
						Resource tmpJar = tmp.getParentResource().getRealResource(ListUtil.last(path, "\\/"));
						tmp.moveTo(tmpJar);
						ConfigAdmin.updateJar(config, tmpJar, false);
					}
				}

				// flds
				if (!entry.isDirectory() && startsWith(path, type, "flds") && (StringUtil.endsWithIgnoreCase(path, ".fld") || StringUtil.endsWithIgnoreCase(path, ".fldx"))) {
					logger.log(Log.LEVEL_INFO, "extension", "Deploy fld [" + fileName + "]");
					updateFLD(zis, fileName, false);
					filter.add("resetFLDs");
					reloadNecessary = true;
				}
				// tlds
				if (!entry.isDirectory() && startsWith(path, type, "tlds") && (StringUtil.endsWithIgnoreCase(path, ".tld") || StringUtil.endsWithIgnoreCase(path, ".tldx"))) {
					logger.log(Log.LEVEL_INFO, "extension", "Deploy tld/tldx [" + fileName + "]");
					updateTLD(zis, fileName, false);
					filter.add("resetTLDs");
					reloadNecessary = true;
				}

				// tags
				if (!entry.isDirectory() && startsWith(path, type, "tags")) {
					String sub = subFolder(entry);
					logger.log(Log.LEVEL_INFO, "extension", "Deploy tag [" + sub + "]");
					updateTag(zis, sub, false);
					filter.add("resetTLDs");
					reloadNecessary = true;
				}

				// functions
				if (!entry.isDirectory() && startsWith(path, type, "functions")) {
					String sub = subFolder(entry);
					logger.log(Log.LEVEL_INFO, "extension", "Deploy function [" + sub + "]");
					updateFunction(zis, sub, false);
					filter.add("resetFLDs");
					reloadNecessary = true;
				}

				// mappings
				if (!entry.isDirectory() && (startsWith(path, type, "archives") || startsWith(path, type, "mappings"))) {
					String sub = subFolder(entry);
					logger.log(Log.LEVEL_INFO, "extension", "deploy mapping " + sub);
					updateArchive(zis, sub, false);
					filter.add("resetMappings");
					reloadNecessary = true;
				}

				// event-gateway
				if (!entry.isDirectory() && (startsWith(path, type, "event-gateways") || startsWith(path, type, "eventGateways"))
						&& (StringUtil.endsWithIgnoreCase(path, "." + Constants.getCFMLComponentExtension()))) {
					String sub = subFolder(entry);
					logger.log(Log.LEVEL_INFO, "extension", "Deploy event-gateway [" + sub + "]");
					updateEventGateway(zis, sub, false);
					filter.add("resetGatewayEntries");
				}

				// context
				String realpath;
				if (!entry.isDirectory() && startsWith(path, type, "context") && !StringUtil.startsWith(fileName(entry), '.')) {
					realpath = path.substring(8);
					logger.log(Log.LEVEL_INFO, "extension", "Deploy context [" + realpath + "]");
					updateContext(zis, realpath, false, false);
				}
				// web contextS (same as "context", exists for backward compatibility to old extensions)
				boolean first;
				if (!entry.isDirectory() && ((first = startsWith(path, type, "webcontexts")) || startsWith(path, type, "web.contexts"))
						&& !StringUtil.startsWith(fileName(entry), '.')) {
					realpath = path.substring(first ? 12 : 13);
					logger.log(Log.LEVEL_INFO, "extension", "Deploy context [" + realpath + "]");
					updateContext(zis, realpath, false, false);
				}
				// maven
				if (!entry.isDirectory() && ((first = startsWith(path, type, "mvn")) || startsWith(path, type, "maven")) && !StringUtil.startsWith(fileName(entry), '.')) {
					realpath = path.substring(first ? 4 : 6);
					logger.log(Log.LEVEL_INFO, "extension", "Deploy maven library bundled with extension [" + realpath + "]");
					updateMaven(zis, realpath, false, false, logger);
				}
				// applications
				if (!entry.isDirectory() && (startsWith(path, type, "applications") || startsWith(path, type, "web.applications") || startsWith(path, type, "web"))
						&& !StringUtil.startsWith(fileName(entry), '.')) {
					int index;
					if (startsWith(path, type, "applications")) index = 13;
					else if (startsWith(path, type, "web.applications")) index = 17;
					else index = 4; // web

					realpath = path.substring(index);
					logger.log(Log.LEVEL_INFO, "extension", "Deploy application [" + realpath + "]");
					updateApplication(zis, realpath, false);
				}
				// configs
				if (!entry.isDirectory() && (startsWith(path, type, "config")) && !StringUtil.startsWith(fileName(entry), '.')) {
					realpath = path.substring(7);
					logger.log(Log.LEVEL_INFO, "extension", "Deploy config [" + realpath + "]");
					updateConfigs(zis, realpath, false, false);
				}
				// components
				if (!entry.isDirectory() && (startsWith(path, type, "components")) && !StringUtil.startsWith(fileName(entry), '.')) {
					realpath = path.substring(11);
					logger.log(Log.LEVEL_INFO, "extension", "Deploy component [" + realpath + "]");
					updateComponent(zis, realpath, false, false);
				}

				// plugins
				if (!entry.isDirectory() && (startsWith(path, type, "plugins")) && !StringUtil.startsWith(fileName(entry), '.')) {
					realpath = path.substring(8);
					logger.log(Log.LEVEL_INFO, "extension", "Deploy plugin [" + realpath + "]");
					updatePlugin(zis, realpath, false);
				}

				zis.closeEntry();
			}
			////////////////////////////////////////////

			// load the bundles
			if (rhext.getMetadata().isStartBundles()) {
				rhext.deployBundles(ci, true);

				BundleInfo[] bfs = rhext.getMetadata().getBundles();
				if (bfs != null) {
					for (BundleInfo bf: bfs) {
						OSGiUtil.loadBundleFromLocal(bf.getSymbolicName(), bf.getVersion(), null, false, null);
					}
				}
			}

			// update cache
			List<Map<String, String>> caches = rhext.getMetadata().getCaches();
			if (!ArrayUtil.isEmpty(caches)) {
				Iterator<Map<String, String>> itl = caches.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					if (cd != null && (cd.isBundle() || (cd instanceof ClassDefinitionImpl && ((ClassDefinitionImpl) cd).isMaven()))) {
						_updateCache(cd);
						filter.add("resetCacheDefinitions");
						filter.add("resetCacheAll");
						reloadNecessary = true;
					}
					logger.info("extension", "Update cache [" + cd + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
				}
			}

			// update cache handler
			List<Map<String, String>> handlers = rhext.getMetadata().getCacheHandlers();
			if (!ArrayUtil.isEmpty(handlers)) {
				Iterator<Map<String, String>> itl = handlers.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					String _id = map.get("id");
					if (!StringUtil.isEmpty(_id) && cd != null && cd.hasClass()) {
						_updateCacheHandler(_id, cd);
						filter.add("resetCacheHandlers");
						reloadNecessary = true;
					}
					logger.info("extension", "Update cache handler [" + cd + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
				}
			}

			// update Search
			List<Map<String, String>> searchs = rhext.getMetadata().getSearchs();
			if (!ArrayUtil.isEmpty(searchs)) {
				Iterator<Map<String, String>> itl = searchs.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					if (cd != null && cd.hasClass()) {
						_updateSearchEngine(cd);
						filter.add("resetSearchEngineClassDefinition", "resetSearchEngineDirectory");
						reloadNecessary = true;
					}
					logger.info("extension", "Update search engine [" + cd + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
				}
			}

			// update Maven
			if (!ArrayUtil.isEmpty(rhext.getMetadata().getMaven())) {
				Iterator<GAVSO> itl = rhext.getMetadata().getMaven().iterator();
				GAVSO gavso;
				while (itl.hasNext()) {
					gavso = itl.next();
					if (gavso != null) {
						_updateMaven(gavso);
						filter.add("resetJavaSettings");
						reloadNecessary = true;
					}
					logger.info("extension", "Update maven endpoint [" + gavso + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
				}
			}

			// update Resource
			List<Map<String, String>> resources = rhext.getMetadata().getResources();
			boolean resetResources = false;
			if (!ArrayUtil.isEmpty(resources)) {
				Iterator<Map<String, String>> itl = resources.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					String scheme = map.get("scheme");
					if (cd != null && cd.hasClass() && !StringUtil.isEmpty(scheme)) {
						Struct args = new StructImpl(Struct.TYPE_LINKED);
						copyButIgnoreClassDef(map, args);
						args.remove("scheme");
						_updateResourceProvider(scheme, cd, args);
						resetResources = true;
						filter.add("resetResources");
						reloadNecessary = true;
					}
					logger.info("extension", "Update resource provider [" + scheme + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
				}
			}

			// update orm
			List<Map<String, String>> orms = rhext.getMetadata().getOrms();
			if (!ArrayUtil.isEmpty(orms)) {
				Iterator<Map<String, String>> itl = orms.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());

					if (cd != null && cd.hasClass()) {
						_updateORMEngine(cd);
						filter.add("resetORMConfig", "resetORMEngineClassDefintion");
						reloadNecessary = true;
					}
					logger.info("extension", "Update orm engine [" + cd + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
				}
			}

			// update webservice
			List<Map<String, String>> webservices = rhext.getMetadata().getWebservices();
			if (!ArrayUtil.isEmpty(webservices)) {
				Iterator<Map<String, String>> itl = webservices.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());

					if (cd != null && cd.hasClass()) {
						_updateWebserviceHandler(cd);
						reloadNecessary = true;
					}
					logger.info("extension", "Update webservice handler [" + cd + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
				}
			}

			// update monitor
			List<Map<String, String>> monitors = rhext.getMetadata().getMonitors();
			if (!ArrayUtil.isEmpty(monitors)) {
				Iterator<Map<String, String>> itl = monitors.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					if (cd != null && cd.hasClass()) {
						_updateMonitorEnabled(true);
						_updateMonitor(cd, map.get("type"), map.get("name"), true);
						filter.add("resetMonitors", "resetMonitoringEnabled");
						reloadNecessary = true;
					}
					logger.info("extension", "Update monitor engine [" + cd + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
				}
			}

			// update jdbc
			List<Map<String, String>> jdbcs = rhext.getMetadata().getJdbcs();
			if (!ArrayUtil.isEmpty(jdbcs)) {
				Iterator<Map<String, String>> itl = jdbcs.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinitionImpl cd = (ClassDefinitionImpl) ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					String _label = map.get("label");
					String _id = map.get("id");
					String _dsn = map.get("connectionString");
					if (StringUtil.isEmpty(_dsn, true)) _dsn = map.get("dsn");
					if (cd != null && (cd.isBundle() || cd.isMaven())) {
						_updateJDBCDriver(_label, _id, cd, _dsn);
						filter.add("resetJDBCDrivers");
						reloadNecessary = true;
					}
					logger.info("extension", "Update JDBC Driver [" + _label + ":" + cd + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
				}
			}

			// update startup hook
			List<Map<String, String>> startupHooks = rhext.getMetadata().getStartupHooks();
			if (!ArrayUtil.isEmpty(startupHooks)) {
				Iterator<Map<String, String>> itl = startupHooks.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinitionImpl cd = (ClassDefinitionImpl) ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					String cfc = map.get("component");

					// class
					if (cd != null && (cd.isBundle() || cd.isMaven())) {
						_updateStartupHook(cd);
						filter.add("resetStartups");
						reloadNecessary = true;
						logger.info("extension", "Update Startup Hook [" + cd + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
					}
					// component
					else if (!StringUtil.isEmpty(cfc, true)) {
						_updateStartupHook(cfc);
						filter.add("resetStartups");
						reloadNecessary = true;
						logger.info("extension", "Update Startup Hook [" + cfc + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
					}
					// neither valid class nor component - log error
					else {
						logger.error("extension",
								"Startup Hook from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "] could not be registered: class definition [" + cd
										+ "] is not a valid OSGi bundle (missing bundle-name/bundle-version?) and no component specified");
					}
				}
			}

			// update maven
			List<GAVSO> mavens = rhext.getMetadata().getMaven();
			if (!ArrayUtil.isEmpty(mavens)) {
				for (MavenUtil.GAVSO gavso: mavens) {
					_updateMaven(gavso);
					reloadNecessary = true;
					logger.debug("extension", "Update Maven [" + gavso + "]");
				}
			}

			// update mapping
			List<Map<String, String>> mappings = rhext.getMetadata().getMappings();
			if (!ArrayUtil.isEmpty(mappings)) {
				Iterator<Map<String, String>> itl = mappings.iterator();
				Map<String, String> map;

				String virtual, physical, archive, primary;
				short inspect;
				Boolean singleton;
				int lmode, ltype, inspectTemplateIntervalSlow, inspectTemplateIntervalFast;
				boolean toplevel, readonly;
				while (itl.hasNext()) {
					map = itl.next();
					virtual = map.get("virtual");
					physical = map.get("physical");
					archive = map.get("archive");
					primary = map.get("primary");

					// inspect
					inspect = ConfigUtil.inspectTemplate(map.get("inspect"), Config.INSPECT_UNDEFINED);

					// inspect interval slow
					String str = map.get("inspect-interval-slow");
					if (StringUtil.isEmpty(str, true)) str = map.get("inspectintervalslow");
					if (StringUtil.isEmpty(str, true)) str = map.get("inspectIntervalSlow");
					inspectTemplateIntervalSlow = ConfigUtil.toListenerType(str, -1);

					// inspect interval fast
					str = map.get("inspect-interval-fast");
					if (StringUtil.isEmpty(str, true)) str = map.get("inspectintervalfast");
					if (StringUtil.isEmpty(str, true)) str = map.get("inspectIntervalFast");
					inspectTemplateIntervalFast = ConfigUtil.toListenerType(str, -1);

					// mode
					str = map.get("listener-mode");
					if (StringUtil.isEmpty(str, true)) str = map.get("listenermode");
					if (StringUtil.isEmpty(str, true)) str = map.get("listenerMode");
					lmode = ConfigUtil.toListenerMode(str, -1);

					// type
					String strLType = map.get("listener-type");
					if (StringUtil.isEmpty(strLType, true)) strLType = map.get("listenertype");
					if (StringUtil.isEmpty(strLType, true)) strLType = map.get("listenerType");
					ltype = ConfigUtil.toListenerType(strLType, -1);

					// singleton
					String strSingleton = map.get("listener-singleton");
					if (StringUtil.isEmpty(strSingleton, true)) strSingleton = map.get("listenerSingleton");
					if (StringUtil.isEmpty(strSingleton, true)) strSingleton = map.get("listenersingleton");
					singleton = Caster.toBoolean(strSingleton, null);

					toplevel = Caster.toBooleanValue(map.get("toplevel"), false);
					readonly = Caster.toBooleanValue(map.get("readonly"), false);
					_updateMapping(virtual, physical, archive, primary, inspect, inspectTemplateIntervalSlow, inspectTemplateIntervalFast, toplevel, lmode, ltype, singleton,
							readonly);
					ConfigUtil.getConfigWebIfPossible(config).resetMappings();
					reloadNecessary = true;

					logger.debug("extension", "Update Mapping [" + virtual + "]");
				}
			}

			// update event-gateway-instance
			List<Map<String, Object>> egs = rhext.getMetadata().getEventGatewayInstances();
			if (!ArrayUtil.isEmpty(egs)) {
				Iterator<Map<String, Object>> itl = egs.iterator();
				Map<String, Object> map;
				while (itl.hasNext()) {
					map = itl.next();
					// id
					String id = Caster.toString(map.get("id"), null);
					// class
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					// component path
					String cfcPath = Caster.toString(map.get("cfcPath"), null);
					if (StringUtil.isEmpty(cfcPath)) cfcPath = Caster.toString(map.get("cfc-path"), null);
					if (StringUtil.isEmpty(cfcPath)) cfcPath = Caster.toString(map.get("componentPath"), null);
					if (StringUtil.isEmpty(cfcPath)) cfcPath = Caster.toString(map.get("component-path"), null);

					// listener component path
					String listenerCfcPath = Caster.toString(map.get("listenerCFCPath"), null);
					if (StringUtil.isEmpty(listenerCfcPath)) listenerCfcPath = Caster.toString(map.get("listenerComponentPath"), null);
					// startup mode
					String strStartupMode = Caster.toString(map.get("startupMode"), "automatic");
					if (StringUtil.isEmpty(strStartupMode)) strStartupMode = Caster.toString(map.get("startup-mode"), "automatic");
					int startupMode = GatewayEntryImpl.toStartup(strStartupMode, GatewayEntryImpl.STARTUP_MODE_AUTOMATIC);
					// read only
					String strReadOnly = Caster.toString(map.get("readOnly"), null);
					if (StringUtil.isEmpty(strReadOnly)) strReadOnly = Caster.toString(map.get("read-only"), null);
					boolean readOnly = Caster.toBooleanValue(strReadOnly, false);
					// custom
					Struct custom = Caster.toStruct(map.get("custom"), null);

					// print.e("::::::::::::::::::::::::::::::::::::::::::");
					// print.e("id:" + id);
					// print.e("cd:" + cd);
					// print.e("cfc:" + cfcPath);
					// print.e("listener:" + listenerCfcPath);
					// print.e("startupMode:" + startupMode);
					// print.e(custom);

					if (!StringUtil.isEmpty(id) && (!StringUtil.isEmpty(cfcPath) || (cd != null && cd.hasClass()))) {
						reloadNecessary = true;
						_updateGatewayEntry(id, cd, cfcPath, listenerCfcPath, startupMode, custom, readOnly);
						filter.add("resetGatewayEntries");
					}

					logger.info("extension", "Update event gateway entry [" + id + "] from extension [" + rhext.getMetadata().getName() + ":" + rhext.getVersion() + "]");
				}
			}

			// reload
			// if(reloadNecessary){
			reloadNecessary = true;
			storeAndReload(false, true, reload && reloadNecessary, false);

			// Trigger startup hooks if they were added/updated (LDEV-5955)
			if (filter.allow("resetStartups")) {
				((ConfigImpl) config).resetStartups().getStartups();
			}

		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			DeployHandler.moveToFailedFolder(rhext.getExtensionFile().getParentResource(), rhext.getExtensionFile());
			try {
				ConfigAdmin.removeRHExtensions((ConfigPro) config, ThreadLocalPageContext.getLog(config, "deploy"), new String[] { rhext.getId() }, false);
			}
			catch (Throwable t2) {
				ExceptionUtil.rethrowIfNecessary(t2);
			}
			throw Caster.toPageException(t);
		}
	}

	private void copyButIgnoreClassDef(Map<String, String> src, Struct trg) {
		Iterator<Entry<String, String>> it = src.entrySet().iterator();
		Entry<String, String> e;
		String name;
		while (it.hasNext()) {
			e = it.next();
			name = e.getKey();
			if ("class".equals(name) || "bundle-name".equals(name) || "bundlename".equals(name) || "bundleName".equals(name) || "bundle-version".equals(name)
					|| "bundleversion".equals(name) || "bundleVersion".equals(name))
				continue;
			trg.setEL(name, e.getValue());
		}
	}

	public void removeRHExtension(String id) throws PageException {
		checkWriteAccess();
		if (StringUtil.isEmpty(id, true)) return;

		Array children = ConfigUtil.getAsArray("extensions", root);
		int[] keys = children.intKeys();
		Struct child;
		RHExtension rhe;
		int key;
		for (int i = keys.length - 1; i >= 0; i--) {
			key = keys[i];
			child = Caster.toStruct(children.get(key, null), null);
			if (child == null) continue;

			try {
				rhe = RHExtension.getInstance(config, Caster.toString(child.get(KeyConstants._id), null), Caster.toString(child.get(KeyConstants._version), null));
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
				continue;
			}

			if (id.equalsIgnoreCase(rhe.getId()) || id.equalsIgnoreCase(rhe.getMetadata().getSymbolicName())) {
				ResetFilter filter = new ResetFilter();
				try {
					synchronized (SystemUtil.createToken("updateExtension", rhe.getId())) {
						unSyncRemoveExtension(config, rhe, null, filter, true);
					}
				}
				finally {
					filter.resetThrowPageException(config);
				}
				children.removeEL(key);
			}
		}
	}

	public void removeExtension(String provider, String id) throws PageException {
		removeRHExtension(id);
	}

	/**
	 * removes an installed extension from the system
	 * 
	 * @param config
	 * @param rhe extension to remove
	 * @param replacementRH the extension that will replace this extension, so do not remove parts
	 *            defined in this extension.
	 * @throws PageException
	 */
	private void unSyncRemoveExtension(Config config, RHExtension rhe, RHExtension replacementRH, ResetFilter filter, boolean deleteExtension) throws PageException {
		ConfigPro ci = ((ConfigPro) config);
		Log logger = ThreadLocalPageContext.getLog(ci, "deploy");

		// MUST check replacementRH everywhere

		try {
			// remove the bundles
			BundleDefinition[] candidatesToRemove = OSGiUtil.toBundleDefinitions(rhe.getMetadata().getBundles(EMPTY));
			if (replacementRH != null) {
				// spare bundles used in the new extension as well
				Map<String, BundleDefinition> notRemove = toMap(OSGiUtil.toBundleDefinitions(replacementRH.getMetadata().getBundles(EMPTY)));
				List<BundleDefinition> tmp = new ArrayList<OSGiUtil.BundleDefinition>();
				String key;
				for (int i = 0; i < candidatesToRemove.length; i++) {
					key = candidatesToRemove[i].getName() + "|" + candidatesToRemove[i].getVersionAsString();
					if (notRemove.containsKey(key)) continue;
					tmp.add(candidatesToRemove[i]);
				}
				candidatesToRemove = tmp.toArray(new BundleDefinition[tmp.size()]);
			}
			ConfigAdmin.cleanBundles(rhe, ci, candidatesToRemove);

			// FLD
			removeFLDs(logger, rhe.getMetadata().getFlds()); // MUST check if others use one of this fld
			if (!ArrayUtil.isEmpty(rhe.getMetadata().getFlds())) filter.add("resetFLDs");

			// TLD
			removeTLDs(logger, rhe.getMetadata().getTlds()); // MUST check if others use one of this tld

			// Tag
			removeTags(logger, rhe.getMetadata().getTags());

			// Functions
			removeFunctions(logger, rhe.getMetadata().getFunctions());
			if (!ArrayUtil.isEmpty(rhe.getMetadata().getFunctions())) filter.add("resetFLDs");

			// Event Gateway
			removeEventGateways(logger, rhe.getMetadata().getEventGateways());

			// context
			removeContext(config, false, logger, rhe.getMetadata().getContexts()); // MUST check if others use one of this

			// web contextS
			removeWebContexts(config, false, logger, rhe.getMetadata().getWebContexts()); // MUST check if others use one of this

			// applications
			removeApplications(config, logger, rhe.getMetadata().getApplications()); // MUST check if others use one of this

			// plugins
			removePlugins(config, logger, rhe.getMetadata().getPlugins()); // MUST check if others use one of this

			// remove cache handler
			List<Map<String, String>> handlers = rhe.getMetadata().getCacheHandlers();
			if (!ArrayUtil.isEmpty(handlers)) {
				Iterator<Map<String, String>> itl = handlers.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					String _id = map.get("id");

					if (!StringUtil.isEmpty(_id) && cd != null && cd.hasClass()) {
						_removeCacheHandler(_id);
						filter.add("resetCacheHandlers");
					}
					logger.info("extension", "Remove cache handler [" + cd + "] from extension [" + rhe.getMetadata().getName() + ":" + rhe.getVersion() + "]");
				}
			}

			// remove cache
			List<Map<String, String>> caches = rhe.getMetadata().getCaches();
			if (!ArrayUtil.isEmpty(caches)) {
				Iterator<Map<String, String>> itl = caches.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					if (cd != null && cd.isBundle()) {
						_removeCache(cd);
						// reload=true;
					}
					logger.info("extension", "Remove cache handler [" + cd + "] from extension [" + rhe.getMetadata().getName() + ":" + rhe.getVersion() + "]");
				}
			}

			// remove Search
			List<Map<String, String>> searchs = rhe.getMetadata().getSearchs();
			if (!ArrayUtil.isEmpty(searchs)) {
				Iterator<Map<String, String>> itl = searchs.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					if (cd != null && cd.hasClass()) {
						_removeSearchEngine();
						// reload=true;
					}
					logger.info("extension", "Remove search engine [" + cd + "] from extension [" + rhe.getMetadata().getName() + ":" + rhe.getVersion() + "]");
				}
			}
			// TODO remove maven?

			// remove resource
			List<Map<String, String>> resources = rhe.getMetadata().getResources();
			if (!ArrayUtil.isEmpty(resources)) {
				Iterator<Map<String, String>> itl = resources.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					String scheme = map.get("scheme");
					if (cd != null && cd.hasClass()) {
						_removeResourceProvider(scheme);
					}
					logger.info("extension", "Remove resource [" + cd + "] from extension [" + rhe.getMetadata().getName() + ":" + rhe.getVersion() + "]");
				}
			}

			// remove orm
			List<Map<String, String>> orms = rhe.getMetadata().getOrms();
			if (!ArrayUtil.isEmpty(orms)) {
				Iterator<Map<String, String>> itl = orms.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());

					if (cd != null && cd.hasClass()) {
						_removeORMEngine();
						// reload=true;
					}
					logger.info("extension", "Remove orm engine [" + cd + "] from extension [" + rhe.getMetadata().getName() + ":" + rhe.getVersion() + "]");
				}
			}

			// remove webservice
			List<Map<String, String>> webservices = rhe.getMetadata().getWebservices();
			if (!ArrayUtil.isEmpty(webservices)) {
				Iterator<Map<String, String>> itl = webservices.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinition cd = ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());

					if (cd != null && cd.hasClass()) {
						_removeWebserviceHandler();
						// reload=true;
					}
					logger.info("extension", "Remove webservice handler [" + cd + "] from extension [" + rhe.getMetadata().getName() + ":" + rhe.getVersion() + "]");
				}
			}

			// remove monitor
			List<Map<String, String>> monitors = rhe.getMetadata().getMonitors();
			if (!ArrayUtil.isEmpty(monitors)) {
				Iterator<Map<String, String>> itl = monitors.iterator();
				Map<String, String> map;
				String name;
				while (itl.hasNext()) {
					map = itl.next();

					// ClassDefinition cd = RHExtension.toClassDefinition(config,map);

					// if(cd.hasClass()) {
					_removeMonitor(map.get("type"), name = map.get("name"));
					// reload=true;
					// }
					logger.info("extension", "Remove monitor [" + name + "] from extension [" + rhe.getMetadata().getName() + ":" + rhe.getVersion() + "]");
				}
			}

			// remove jdbc
			List<Map<String, String>> jdbcs = rhe.getMetadata().getJdbcs();
			if (!ArrayUtil.isEmpty(jdbcs)) {
				Iterator<Map<String, String>> itl = jdbcs.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinitionImpl cd = (ClassDefinitionImpl) ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					if (cd != null && (cd.isBundle() || cd.isMaven())) {
						_removeJDBCDriver(cd);
					}
					logger.info("extension", "Remove JDBC Driver [" + cd + "] from extension [" + rhe.getMetadata().getName() + ":" + rhe.getVersion() + "]");
				}
			}

			// remove startup hook
			List<Map<String, String>> startupHooks = rhe.getMetadata().getStartupHooks();
			if (!ArrayUtil.isEmpty(startupHooks)) {
				Iterator<Map<String, String>> itl = startupHooks.iterator();
				Map<String, String> map;
				while (itl.hasNext()) {
					map = itl.next();
					ClassDefinitionImpl cd = (ClassDefinitionImpl) ClassDefinitionImpl.toClassDefinition(map, false, config.getIdentification());
					String cfc = map.get("component");

					if (cd != null && (cd.isBundle() || cd.isMaven())) {
						_removeStartupHook(cd);
						filter.add("resetStartups");
					}
					else if (!StringUtil.isEmpty(cfc, true)) {
						_removeStartupHook(cfc);
						filter.add("resetStartups");
					}
					logger.info("extension", "Remove Startup Hook [" + cd + "] from extension [" + rhe.getMetadata().getName() + ":" + rhe.getVersion() + "]");
				}
			}

			// remove maven
			List<GAVSO> mavens = rhe.getMetadata().getMaven();
			if (!ArrayUtil.isEmpty(mavens)) {
				for (GAVSO gavso: mavens) {
					_removeMaven(gavso);
					logger.info("extension", "remove Maven [" + gavso + "]");
				}
			}

			// remove mapping
			List<Map<String, String>> mappings = rhe.getMetadata().getMappings();
			if (!ArrayUtil.isEmpty(mappings)) {
				Iterator<Map<String, String>> itl = mappings.iterator();
				Map<String, String> map;
				String virtual;
				Set<String> usedByOthers = getMappingsUsedByOtherExtensions(ci, rhe);
				while (itl.hasNext()) {
					map = itl.next();
					virtual = map.get("virtual");
					// LDEV-6462 do not remove a mapping another installed extension still declares
					if (usedByOthers.contains(toMappingKey(virtual))) {
						logger.info("extension", "keep Mapping [" + virtual + "], it is also used by another extension");
						continue;
					}
					_removeMapping(virtual);
					logger.info("extension", "remove Mapping [" + virtual + "]");
				}
			}

			// remove event-gateway-instance
			List<Map<String, Object>> egs = rhe.getMetadata().getEventGatewayInstances();
			if (!ArrayUtil.isEmpty(egs)) {
				Iterator<Map<String, Object>> itl = egs.iterator();
				Map<String, Object> map;
				String id;
				while (itl.hasNext()) {
					map = itl.next();
					id = Caster.toString(map.get("id"), null);
					if (!StringUtil.isEmpty(id)) {
						_removeGatewayEntry(id);
						logger.info("extension", "remove event gateway entry [" + id + "]");
					}
				}
			}

			// Loop Files
			ZipInputStream zis = new ZipInputStream(IOUtil.toBufferedInputStream(rhe.getExtensionFile().getInputStream()));
			String type = ci instanceof ConfigWeb ? "web" : "server";
			try {
				ZipEntry entry;
				String path;
				String fileName;
				Resource tmp;
				while ((entry = zis.getNextEntry()) != null) {
					path = entry.getName();
					fileName = fileName(entry);

					// archives
					if (!entry.isDirectory() && (startsWith(path, type, "archives") || startsWith(path, type, "mappings"))) {
						String sub = subFolder(entry);
						logger.log(Log.LEVEL_INFO, "extension", "Remove archive [" + sub + "] registered as a mapping");
						tmp = SystemUtil.getTempFile(".lar", false);
						IOUtil.copy(zis, tmp, false);
						removeArchive(tmp);
					}
					zis.closeEntry();
				}
			}
			finally {
				IOUtil.close(zis);
			}

			// now we can delete the extension
			if (deleteExtension) rhe.getExtensionFile().delete();

		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}

	}

	private Map<String, BundleDefinition> toMap(BundleDefinition[] bundleDefinitions) {
		Map<String, BundleDefinition> rtn = new HashMap<String, OSGiUtil.BundleDefinition>();
		for (int i = 0; i < bundleDefinitions.length; i++) {
			rtn.put(bundleDefinitions[i].getName() + "|" + bundleDefinitions[i].getVersionAsString(), bundleDefinitions[i]);
		}
		return rtn;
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

	public void verifyExtensionProvider(String strUrl) throws PageException {
		HTTPResponse method = null;
		try {
			URL url = HTTPUtil.toURL(strUrl + "?wsdl", HTTPUtil.ENCODED_AUTO);
			method = HTTPEngine4Impl.get(url, null, null, 2000, true, null, null, null, null);
		}
		catch (MalformedURLException e) {
			ApplicationException ae = new ApplicationException("Url definition [" + strUrl + "] is invalid");
			ExceptionUtil.initCauseEL(ae, e);
			throw ae;
		}
		catch (IOException e) {
			ApplicationException ae = new ApplicationException("Can't invoke [" + strUrl + "]");
			ExceptionUtil.initCauseEL(ae, e);
			throw ae;
		}
		catch (GeneralSecurityException e) {
			ApplicationException ae = new ApplicationException("Can't invoke [" + strUrl + "]");
			ExceptionUtil.initCauseEL(ae, e);
		}

		if (method.getStatusCode() != 200) {
			int code = method.getStatusCode();
			String text = method.getStatusText();
			String msg = code + " " + text;
			throw new HTTPException(msg, null, code, text, method.getURL());
		}
		// Object o =
		CreateObject.doWebService(null, strUrl + "?wsdl");
		HTTPEngine.closeEL(method);
	}

	public void updateTLD(Resource resTld) throws IOException {
		updateLD(config.getTldFile(), resTld);
	}

	public void updateFLD(Resource resFld) throws IOException {
		updateLD(config.getFldFile(), resFld);
	}

	private void updateLD(Resource dir, Resource res) throws IOException {
		if (!dir.exists()) dir.createDirectory(true);

		Resource file = dir.getRealResource(res.getName());
		if (file.length() != res.length()) {
			ResourceUtil.copy(res, file);
		}
	}

	public void updateFilesystem(String fldDefaultDirectory, String functionDefaultDirectory, String tagDefaultDirectory, String tldDefaultDirectory,
			String functionAddionalDirectory, String tagAddionalDirectory) throws SecurityException {
		checkWriteAccess();

		Struct fs = ConfigUtil.getAsStruct("fileSystem", root);
		if (!StringUtil.isEmpty(fldDefaultDirectory, true)) {
			fs.setEL(KeyImpl.init("fldDefaultDirectory"), fldDefaultDirectory);
		}
		if (!StringUtil.isEmpty(functionDefaultDirectory, true)) {
			fs.setEL(KeyImpl.init("functionDefaultDirectory"), functionDefaultDirectory);
		}
		if (!StringUtil.isEmpty(tagDefaultDirectory, true)) {
			fs.setEL(KeyImpl.init("tagDefaultDirectory"), tagDefaultDirectory);
		}
		if (!StringUtil.isEmpty(tldDefaultDirectory, true)) {
			fs.setEL(KeyImpl.init("tldDefaultDirectory"), tldDefaultDirectory);
		}
		if (!StringUtil.isEmpty(functionAddionalDirectory, true)) {
			fs.setEL(KeyImpl.init("functionAddionalDirectory"), functionAddionalDirectory);
		}
		if (!StringUtil.isEmpty(tagAddionalDirectory, true)) {
			fs.setEL(KeyImpl.init("tagAddionalDirectory"), tagAddionalDirectory);
		}
	}

	void updateTLD(InputStream is, String name, boolean closeStream) throws IOException {
		write(config.getTldFile(), is, name, closeStream, true);
	}

	void updateFLD(InputStream is, String name, boolean closeStream) throws IOException {
		write(config.getFldFile(), is, name, closeStream, true);
	}

	void updateTag(InputStream is, String name, boolean closeStream) throws IOException {
		write(config.getDefaultTagMapping().getPhysical(), is, name, closeStream, true);
	}

	void updateFunction(InputStream is, String name, boolean closeStream) throws IOException {
		write(config.getDefaultFunctionMapping().getPhysical(), is, name, closeStream, true);
	}

	void updateEventGateway(InputStream is, String name, boolean closeStream) throws IOException {
		write(config.getEventGatewayDirectory(), is, name, closeStream, true);
	}

	void updateArchive(InputStream is, String name, boolean closeStream) throws IOException, PageException {
		Resource res = write(SystemUtil.getTempDirectory(), is, name, closeStream, true);
		// Resource res = write(DeployHandler.getDeployDirectory(config),is,name,closeStream);
		updateArchive(config, res);
	}

	private static Resource write(Resource dir, InputStream is, String name, boolean closeStream, boolean overwrite) throws IOException {
		if (!dir.exists()) dir.createDirectory(true);
		Resource file = dir.getRealResource(name);
		Resource p = file.getParentResource();
		if (!p.exists()) p.createDirectory(true);
		if (overwrite || !file.exists()) {
			IOUtil.copy(is, file.getOutputStream(), closeStream, true);
			return file;
		}
		return null;
	}

	public void removeTLD(String name) throws IOException {
		removeFromDirectory(config.getTldFile(), name);
	}

	public void removeTLDs(Log logger, String[] names) throws IOException {
		if (ArrayUtil.isEmpty(names)) return;
		Resource file = config.getTldFile();
		for (int i = 0; i < names.length; i++) {
			logger.log(Log.LEVEL_INFO, "extension", "Remove TLD file " + names[i]);
			removeFromDirectory(file, names[i]);
		}
	}

	public void removeEventGateways(Log logger, String[] relpath) throws IOException {
		if (ArrayUtil.isEmpty(relpath)) return;
		Resource dir = config.getEventGatewayDirectory();// get Event gateway Directory
		for (int i = 0; i < relpath.length; i++) {
			logger.log(Log.LEVEL_INFO, "extension", "Remove Event Gateway " + relpath[i]);
			removeFromDirectory(dir, relpath[i]);
		}
	}

	public void removeFunctions(Log logger, String[] relpath) throws IOException {
		if (ArrayUtil.isEmpty(relpath)) return;
		Resource file = config.getDefaultFunctionMapping().getPhysical();
		for (int i = 0; i < relpath.length; i++) {
			logger.log(Log.LEVEL_INFO, "extension", "Remove Function " + relpath[i]);
			removeFromDirectory(file, relpath[i]);
		}
	}

	public void removeArchive(Resource archive) throws IOException, PageException {
		Log logger = ThreadLocalPageContext.getLog(config, "deploy");
		String virtual = null, type = null;
		InputStream is = null;
		ZipFile file = null;
		try {
			file = new ZipFile(FileWrapper.toFile(archive));
			ZipEntry entry = file.getEntry("META-INF/MANIFEST.MF");

			// no manifest
			if (entry == null) throw new ApplicationException("Cannot remove " + Constants.NAME + " Archive [" + archive + "], file is to old, the file does not have a MANIFEST.");

			is = file.getInputStream(entry);
			Manifest manifest = new Manifest(is);
			Attributes attr = manifest.getMainAttributes();
			virtual = StringUtil.unwrap(attr.getValue("mapping-virtual-path"));
			type = StringUtil.unwrap(attr.getValue("mapping-type"));
			logger.info("archive", "Remove " + type + " mapping [" + virtual + "]");

			if ("regular".equalsIgnoreCase(type)) removeMapping(virtual);
			else if ("cfc".equalsIgnoreCase(type)) removeComponentMapping(virtual);
			else if ("ct".equalsIgnoreCase(type)) removeCustomTag(virtual);
			else throw new ApplicationException("Invalid type [" + type + "], valid types are [regular, cfc, ct]");
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			throw Caster.toPageException(t);
		}
		finally {
			IOUtil.close(is);
			ZipUtil.close(file);
		}
	}

	public void removeTags(Log logger, String[] relpath) throws IOException {
		if (ArrayUtil.isEmpty(relpath)) return;
		Resource file = config.getDefaultTagMapping().getPhysical();
		for (int i = 0; i < relpath.length; i++) {
			logger.log(Log.LEVEL_INFO, "extension", "Remove Tag [" + relpath[i] + "]");
			removeFromDirectory(file, relpath[i]);
		}
	}

	public void removeFLDs(Log logger, String[] names) throws IOException {
		if (ArrayUtil.isEmpty(names)) return;
		Resource file = config.getFldFile();
		for (int i = 0; i < names.length; i++) {
			logger.log(Log.LEVEL_INFO, "extension", "Remove FLD file [" + names[i] + "]");
			removeFromDirectory(file, names[i]);
		}
	}

	public void removeFLD(String name) throws IOException {
		removeFromDirectory(config.getFldFile(), name);
	}

	private void removeFromDirectory(Resource dir, String relpath) throws IOException {
		if (dir.isDirectory()) {
			Resource file = dir.getRealResource(relpath);
			if (file.isFile()) file.remove(false);
		}
	}

	public void updateRemoteClientUsage(String code, String displayname) {
		Struct usage = config.getRemoteClientUsage();
		usage.setEL(code, displayname);

		Struct extensions = _getRootElement("remoteClients");
		extensions.setEL("usage", usage);

	}

	public void updateAdminSyncClass(ClassDefinition cd) throws PageException {

		if (cd.getClassName() == null) cd = new ClassDefinitionImpl(AdminSyncNotSupported.class.getName());

		setClass(root, AdminSync.class, "adminSync", cd);
	}

	public void removeRemoteClientUsage(String code) {
		Struct usage = config.getRemoteClientUsage();
		usage.removeEL(KeyImpl.init(code));

		Struct extensions = _getRootElement("remoteClients");
		extensions.setEL("usage", usage);

	}

	class MyResourceNameFilter implements ResourceNameFilter {
		private String name;

		public MyResourceNameFilter(String name) {
			this.name = name;
		}

		@Override
		public boolean accept(Resource parent, String name) {
			return name.equals(this.name);
		}
	}

	public void updateSerial(String serial) throws PageException {

		checkWriteAccess();

		if (!StringUtil.isEmpty(serial)) {
			serial = serial.trim();
			if (!new SerialNumber(serial).isValid(serial)) throw new SecurityException("Serial number is invalid");
			root.setEL("serialNumber", serial);
		}
		else {
			try {
				rem(root, "serialNumber");
			}
			catch (Throwable t) {
				ExceptionUtil.rethrowIfNecessary(t);
			}
		}
		try {
			rem(root, "serial");
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
		}
	}

	public boolean updateLabel(String hash, String label) {
		// check
		if (StringUtil.isEmpty(hash, true)) return false;
		if (StringUtil.isEmpty(label, true)) return false;

		hash = hash.trim();
		label = label.trim();

		Array children = ConfigUtil.getAsArray("labels", "label", root);

		// Update
		for (int i = 1; i <= children.size(); i++) {
			Struct tmp = Caster.toStruct(children.get(i, null), null);
			if (tmp == null) continue;

			String h = ConfigUtil.getAsString("id", tmp, null);
			if (h != null) {
				if (h.equals(hash)) {
					if (label.equals(tmp.get("name", null))) return false;
					tmp.setEL("name", label);
					return true;
				}
			}
		}

		// Insert
		Struct el = new StructImpl(Struct.TYPE_LINKED);
		children.appendEL(el);
		el.setEL("id", hash);
		el.setEL("name", label);

		return true;
	}

	public void updateDebugSetting(int maxLogs) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_DEBUGGING);
		if (!hasAccess) throw new SecurityException("Access denied to change debugging settings");

		if (maxLogs == -1) rem(root, "debuggingMaxRecordsLogged");
		else root.setEL("debuggingMaxRecordsLogged", maxLogs);
	}

	public void updateDebugEntry(String type, String iprange, String label, String path, String fullname, Struct custom) throws SecurityException, IOException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_DEBUGGING);
		if (!hasAccess) throw new SecurityException("Access denied to change debugging settings");

		// leave this, this method throws an exception when ip range is not valid
		IPRange.getInstance(iprange);

		String id = MD5.getDigestAsString(label.trim().toLowerCase());
		type = type.trim();
		iprange = iprange.trim();
		label = label.trim();

		Array children = ConfigUtil.getAsArray("debugTemplates", root);

		// Update
		Struct el = null;
		for (int i = 1; i <= children.size(); i++) {
			Struct tmp = Caster.toStruct(children.get(i, null), null);
			if (tmp == null) continue;

			String _id = ConfigUtil.getAsString("id", tmp, null);
			if (_id != null) {
				if (_id.equals(id)) {
					el = tmp;
					break;
				}
			}
		}

		// Insert
		if (el == null) {
			el = new StructImpl(Struct.TYPE_LINKED);
			children.appendEL(el);
			el.setEL("id", id);
		}

		el.setEL("type", type);
		el.setEL("iprange", iprange);
		el.setEL("label", label);
		el.setEL("path", path);
		el.setEL("fullname", fullname);
		el.setEL("custom", custom);
	}

	public void removeDebugEntry(String id) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_DEBUGGING);
		if (!hasAccess) throw new SecurityException("Access denied to change debugging settings");

		Array children = ConfigUtil.getAsArray("debugTemplates", root);
		Key[] keys = children.keys();
		String _id;
		if (children.size() > 0) {
			for (int i = keys.length - 1; i >= 0; i--) {
				Key key = keys[i];
				Struct el = Caster.toStruct(children.get(key, null), null);
				if (el == null) continue;

				_id = ConfigUtil.getAsString("id", el, null);
				if (_id != null && _id.equalsIgnoreCase(id)) {
					children.removeEL(key);
				}
			}
		}
	}

	public void updateLoginSettings(boolean captcha, boolean rememberMe, int delay) {
		root.setEL("loginCaptcha", captcha);
		root.setEL("loginRememberme", rememberMe);
		root.setEL("loginDelay", delay);
	}

	public void updateLogSettings(String name, int level, ClassDefinition appenderCD, Struct appenderArgs, ClassDefinition layoutCD, Struct layoutArgs) throws PageException {
		checkWriteAccess();

		// check parameters
		name = name.trim();
		if (StringUtil.isEmpty(name)) throw new ApplicationException("Log file name cannot be empty");

		if (appenderCD == null || !appenderCD.hasClass()) throw new ExpressionException("Appender class is required");
		if (layoutCD == null || !layoutCD.hasClass()) throw new ExpressionException("Layout class is required");

		try {
			appenderCD.getClazz();
			layoutCD.getClazz();
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
		Struct children = ConfigUtil.getAsStruct("loggers", root);
		Key[] keys = children.keys();
		// Update
		Struct el = null;
		for (Key key: keys) {
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			String n = key.getString();
			if (name.equalsIgnoreCase(n)) {
				el = tmp;
				break;
			}
		}
		// Insert
		if (el == null) {
			el = new StructImpl(Struct.TYPE_LINKED);
			children.setEL(name, el);
		}

		el.setEL("level", LogUtil.levelToString(level, ""));
		setLogClass(config, el, "appender", appenderCD);
		el.setEL("appenderArguments", appenderArgs);
		setLogClass(config, el, "layout", layoutCD);
		el.setEL("layoutArguments", layoutArgs);

		if (el.containsKey("appender")) rem(el, "appender");
		if (el.containsKey("layout")) rem(el, "layout");
	}

	public void updateCompilerSettings(Boolean dotNotationUpperCase, Boolean suppressWSBeforeArg, Boolean nullSupport, Boolean handleUnQuotedAttrValueAsString,
			Integer externalizeStringGTE, Boolean preciseMath) throws PageException {

		// Struct element = _getRootElement("compiler");

		checkWriteAccess();
		if (dotNotationUpperCase == null) {
			if (root.containsKey("dotNotationUpperCase")) rem(root, "dotNotationUpperCase");
		}
		else {
			root.setEL("dotNotationUpperCase", dotNotationUpperCase);
		}

		if (suppressWSBeforeArg == null) {
			if (root.containsKey("suppressWhitespaceBeforeArgument")) rem(root, "suppressWhitespaceBeforeArgument");
		}
		else {
			root.setEL("suppressWhitespaceBeforeArgument", suppressWSBeforeArg);
		}

		// full null support
		if (nullSupport == null) {
			if (root.containsKey("nullSupport")) rem(root, "nullSupport");
		}
		else {
			root.setEL("nullSupport", Caster.toString(nullSupport));
		}

		// externalize-string-gte
		if (externalizeStringGTE == null) {
			if (root.containsKey("externalizeStringGte")) rem(root, "externalizeStringGte");
		}
		else {
			root.setEL("externalizeStringGte", Caster.toString(externalizeStringGTE));
		}

		// handle Unquoted Attribute Values As String
		if (handleUnQuotedAttrValueAsString == null) {
			if (root.containsKey("handleUnquotedAttributeValueAsString")) rem(root, "handleUnquotedAttributeValueAsString");
		}
		else {
			root.setEL("handleUnquotedAttributeValueAsString", Caster.toString(handleUnQuotedAttrValueAsString));
		}

		// preciseMath
		if (preciseMath == null) {
			if (root.containsKey("preciseMath")) rem(root, "preciseMath");
		}
		else {
			root.setEL("preciseMath", Caster.toString(preciseMath));
		}
	}

	void updateMaven(InputStream is, String realpath, boolean closeStream, boolean store, Log log) throws IOException {
		Resource dir = config.getMavenDir();
		Resource localFile = write(config.getMavenDir(), is, realpath, closeStream, false);
		if (localFile != null) {
			log.info("extension", "created file [" + localFile + "] provided by the extension");
		}
	}

	Resource[] updateConfigs(InputStream is, String realpath, boolean closeStream, boolean store) throws PageException, IOException, BundleException, ConverterException {
		List<Resource> filesDeployed = new ArrayList<Resource>();
		_updateConfigs(config, is, realpath, closeStream, filesDeployed, store);
		return filesDeployed.toArray(new Resource[filesDeployed.size()]);
	}

	private static void _updateConfigs(Config config, InputStream is, String realpath, boolean closeStream, List<Resource> filesDeployed, boolean store)
			throws PageException, IOException, BundleException, ConverterException {
		Resource configs = config.getConfigDir(); // MUST get that dynamically
		Resource trg = configs.getRealResource(realpath);
		if (trg.exists()) trg.remove(true);
		Resource p = trg.getParentResource();
		if (!p.isDirectory()) p.createDirectory(true);
		IOUtil.copy(is, trg.getOutputStream(false), closeStream, true);
		filesDeployed.add(trg);
		if (store) _storeAndReload((ConfigPro) config);
	}

	Resource[] updateComponent(InputStream is, String realpath, boolean closeStream, boolean store) throws PageException, IOException, BundleException, ConverterException {
		List<Resource> filesDeployed = new ArrayList<Resource>();
		_updateComponent(config, is, realpath, closeStream, filesDeployed, store);
		return filesDeployed.toArray(new Resource[filesDeployed.size()]);
	}

	private static void _updateComponent(Config config, InputStream is, String realpath, boolean closeStream, List<Resource> filesDeployed, boolean store)
			throws PageException, IOException, BundleException, ConverterException {
		Resource comps = config.getConfigDir().getRealResource("components"); // MUST get that dynamically
		Resource trg = comps.getRealResource(realpath);
		if (trg.exists()) trg.remove(true);
		Resource p = trg.getParentResource();
		if (!p.isDirectory()) p.createDirectory(true);
		IOUtil.copy(is, trg.getOutputStream(false), closeStream, true);
		filesDeployed.add(trg);
		if (store) _storeAndReload((ConfigPro) config);
	}

	Resource[] updateContext(InputStream is, String realpath, boolean closeStream, boolean store) throws PageException, IOException, BundleException, ConverterException {
		List<Resource> filesDeployed = new ArrayList<Resource>();
		_updateContext(config, is, realpath, closeStream, filesDeployed, store);
		return filesDeployed.toArray(new Resource[filesDeployed.size()]);
	}

	private static void _updateContext(Config config, InputStream is, String realpath, boolean closeStream, List<Resource> filesDeployed, boolean store)
			throws PageException, IOException, BundleException, ConverterException {
		Resource trg = config.getConfigDir().getRealResource("context").getRealResource(realpath);
		if (trg.exists()) trg.remove(true);
		Resource p = trg.getParentResource();
		if (!p.isDirectory()) p.createDirectory(true);
		IOUtil.copy(is, trg.getOutputStream(false), closeStream, true);
		filesDeployed.add(trg);
		if (store) _storeAndReload((ConfigPro) config);
	}

	@Deprecated
	static Resource[] updateContextClassic(ConfigPro config, InputStream is, String realpath, boolean closeStream)
			throws PageException, IOException, BundleException, ConverterException {
		List<Resource> filesDeployed = new ArrayList<Resource>();
		ConfigAdmin._updateContextClassic(config, is, realpath, closeStream, filesDeployed);
		return filesDeployed.toArray(new Resource[filesDeployed.size()]);
	}

	@Deprecated
	private static void _updateContextClassic(Config config, InputStream is, String realpath, boolean closeStream, List<Resource> filesDeployed)
			throws PageException, IOException, BundleException, ConverterException {
		if (config instanceof ConfigServer) {
			ConfigWeb[] webs = ((ConfigServer) config).getConfigWebs();
			if (webs.length == 0) return;
			if (webs.length == 1) {
				_updateContextClassic(webs[0], is, realpath, closeStream, filesDeployed);
				return;
			}
			try {
				byte[] barr = IOUtil.toBytes(is);
				for (int i = 0; i < webs.length; i++) {
					_updateContextClassic(webs[i], new ByteArrayInputStream(barr), realpath, true, filesDeployed);
				}
			}
			finally {
				if (closeStream) IOUtil.close(is);
			}
			return;
		}

		// ConfigWeb
		Resource trg = config.getConfigDir().getRealResource("context").getRealResource(realpath);
		if (trg.exists()) trg.remove(true);
		Resource p = trg.getParentResource();
		if (!p.isDirectory()) p.createDirectory(true);
		IOUtil.copy(is, trg.getOutputStream(false), closeStream, true);
		filesDeployed.add(trg);
		_storeAndReload((ConfigPro) config);
	}

	public boolean removeConfigs(Config config, boolean store, String... realpathes) throws PageException, IOException, BundleException, ConverterException {
		if (ArrayUtil.isEmpty(realpathes)) return false;
		boolean force = false;
		for (int i = 0; i < realpathes.length; i++) {
			if (_removeConfigs(config, realpathes[i], store)) force = true;
		}
		return force;
	}

	private boolean _removeConfigs(Config config, String realpath, boolean _store) throws PageException, IOException, BundleException, ConverterException {

		Resource context = config.getConfigDir(); // MUST get dyn
		Resource trg = context.getRealResource(realpath);
		if (trg.exists()) {
			trg.remove(true);
			if (_store) ConfigAdmin._storeAndReload((ConfigPro) config);
			ResourceUtil.removeEmptyFolders(context, null);
			return true;
		}
		return false;
	}

	public boolean removeComponents(Config config, boolean store, String... realpathes) throws PageException, IOException, BundleException, ConverterException {
		if (ArrayUtil.isEmpty(realpathes)) return false;
		boolean force = false;
		for (int i = 0; i < realpathes.length; i++) {
			if (_removeComponent(config, realpathes[i], store)) force = true;
		}
		return force;
	}

	private boolean _removeComponent(Config config, String realpath, boolean _store) throws PageException, IOException, BundleException, ConverterException {

		Resource context = config.getConfigDir().getRealResource("components"); // MUST get dyn
		Resource trg = context.getRealResource(realpath);
		if (trg.exists()) {
			trg.remove(true);
			if (_store) ConfigAdmin._storeAndReload((ConfigPro) config);
			ResourceUtil.removeEmptyFolders(context, null);
			return true;
		}
		return false;
	}

	public boolean removeContext(Config config, boolean store, Log logger, String... realpathes) throws PageException, IOException, BundleException, ConverterException {
		if (ArrayUtil.isEmpty(realpathes)) return false;
		boolean force = false;
		for (int i = 0; i < realpathes.length; i++) {
			logger.log(Log.LEVEL_INFO, "extension", "remove " + realpathes[i]);
			if (_removeContext(config, realpathes[i], store)) force = true;
		}
		return force;
	}

	private boolean _removeContext(Config config, String realpath, boolean _store) throws PageException, IOException, BundleException, ConverterException {

		Resource context = config.getConfigDir().getRealResource("context");
		Resource trg = context.getRealResource(realpath);
		if (trg.exists()) {
			LogUtil.log(config, Log.LEVEL_INFO, "deploy", "_removeContext() removing: " + trg.getAbsolutePath());
			trg.remove(true);
			if (_store) ConfigAdmin._storeAndReload((ConfigPro) config);
			ResourceUtil.removeEmptyFolders(context, null);
			return true;
		}
		return false;
	}

	public boolean removeWebContexts(Config config, boolean store, Log logger, String... realpathes) throws PageException, IOException, BundleException, ConverterException {
		if (ArrayUtil.isEmpty(realpathes)) return false;

		if (config instanceof ConfigWeb) {
			return removeContext(config, store, logger, realpathes);
		}

		boolean force = false;
		for (int i = 0; i < realpathes.length; i++) {
			logger.log(Log.LEVEL_INFO, "extension", "Remove Context [" + realpathes[i] + "]");
			if (_removeWebContexts(config, realpathes[i], store)) force = true;
		}
		return force;
	}

	private boolean _removeWebContexts(Config config, String realpath, boolean _store) throws PageException, IOException, BundleException, ConverterException {

		if (config instanceof ConfigServer) {
			ConfigServer cs = ((ConfigServer) config);

			// remove files from deploy folder
			Resource deploy = cs.getConfigDir().getRealResource("web-context-deployment");
			Resource trg = deploy.getRealResource(realpath);

			if (trg.exists()) {
				trg.remove(true);
				ResourceUtil.removeEmptyFolders(deploy, null);
			}

			// remove files from lucee web context
			boolean store = false;
			ConfigWeb[] webs = cs.getConfigWebs();
			for (int i = 0; i < webs.length; i++) {
				if (_removeContext(webs[i], realpath, _store)) {
					store = true;
				}
			}
			return store;
		}
		return false;
	}

	Resource[] updateApplication(InputStream is, String realpath, boolean closeStream) throws PageException, IOException {
		List<Resource> filesDeployed = new ArrayList<Resource>();
		Resource dir = config.getRootDirectory();

		deployFilesFromStream(config, dir, is, realpath, closeStream, filesDeployed);

		return filesDeployed.toArray(new Resource[filesDeployed.size()]);
	}

	private static void deployFilesFromStream(Config config, Resource root, InputStream is, String realpath, boolean closeStream, List<Resource> filesDeployed)
			throws PageException, IOException {
		// MUST this makes no sense at this point
		if (config instanceof ConfigServer) {
			ConfigWeb[] webs = ((ConfigServer) config).getConfigWebs();
			if (webs.length == 0) return;
			if (webs.length == 1) {
				deployFilesFromStream(webs[0], root, is, realpath, closeStream, filesDeployed);
				return;
			}
			try {
				byte[] barr = IOUtil.toBytes(is);
				for (int i = 0; i < webs.length; i++) {
					deployFilesFromStream(webs[i], root, new ByteArrayInputStream(barr), realpath, true, filesDeployed);
				}
			}
			finally {
				if (closeStream) IOUtil.close(is);
			}
			return;
		}

		// ConfigWeb
		deployFileFromStream(root, is, realpath, closeStream, filesDeployed);
	}

	private static void deployFileFromStream(Resource root, InputStream is, String realpath, boolean closeStream, List<Resource> filesDeployed) throws IOException {
		Resource trg = root.getRealResource(realpath);
		if (trg.exists()) trg.remove(true);
		Resource p = trg.getParentResource();
		if (!p.isDirectory()) p.createDirectory(true);
		IOUtil.copy(is, trg.getOutputStream(false), closeStream, true);
		filesDeployed.add(trg);
	}

	private void removePlugins(Config config, Log logger, String[] realpathes) throws PageException, IOException {
		if (ArrayUtil.isEmpty(realpathes)) return;
		for (int i = 0; i < realpathes.length; i++) {
			logger.log(Log.LEVEL_INFO, "extension", "Remove plugin [" + realpathes[i] + "]");
			removeFiles(config, ((ConfigPro) config).getPluginDirectory(), realpathes[i]);
		}
	}

	private void removeApplications(Config config, Log logger, String[] realpathes) throws PageException, IOException {
		if (ArrayUtil.isEmpty(realpathes)) return;
		for (int i = 0; i < realpathes.length; i++) {
			logger.log(Log.LEVEL_INFO, "extension", "Remove application [" + realpathes[i] + "]");
			removeFiles(config, config.getRootDirectory(), realpathes[i]);
		}
	}

	private void removeFiles(Config config, Resource root, String realpath) throws PageException, IOException {
		if (config instanceof ConfigServer) {
			ConfigWeb[] webs = ((ConfigServer) config).getConfigWebs();
			for (int i = 0; i < webs.length; i++) {
				removeFiles(webs[i], root, realpath);
			}
			return;
		}

		// ConfigWeb
		Resource trg = root.getRealResource(realpath);
		if (trg.exists()) trg.remove(true);
	}

	protected static void _removeRHExtension(ConfigPro config, RHExtension rhext, RHExtension replacementRH, ResetFilter filter, boolean deleteExtension) throws PageException {
		try {
			ConfigAdmin admin = new ConfigAdmin(config, null, true);
			synchronized (SystemUtil.createToken("updateExtension", rhext.getId())) {
				admin.unSyncRemoveExtension(config, rhext, replacementRH, filter, deleteExtension);
			}
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	public static void removeRHExtensions(ConfigPro config, Log log, String[] extensionIDs, boolean removePhysical)
			throws IOException, PageException, BundleException, ConverterException {
		ConfigAdmin admin = new ConfigAdmin(config, null);
		Map<String, BundleDefinition> oldMap = new HashMap<>();
		BundleDefinition[] bds;
		for (String extensionID: extensionIDs) {
			try {
				synchronized (SystemUtil.createToken("updateExtension", extensionID)) {
					bds = admin.removeExtensionX(config, extensionID, removePhysical);
				}
				if (bds != null) {
					for (BundleDefinition bd: bds) {
						if (bd == null) continue;// TODO why are they Null?
						oldMap.put(bd.toString(), bd);
					}
				}
			}
			catch (Exception e) {
				log.log(Log.LEVEL_ERROR, ConfigAdmin.class.getName(), e);
			}
		}

		admin._storeAndReload();

		if (!oldMap.isEmpty() && config instanceof ConfigServer) {
			ConfigServer cs = (ConfigServer) config;
			ConfigWeb[] webs = cs.getConfigWebs();
			for (int i = 0; i < webs.length; i++) {
				try {
					admin._storeAndReload((ConfigPro) webs[i]);
				}
				catch (Exception e) {
					log.log(Log.LEVEL_ERROR, ConfigAdmin.class.getName(), e);
				}
			}
		}
		cleanBundles(null, config, oldMap.values().toArray(new BundleDefinition[oldMap.size()])); // clean after populating the new ones

	}

	private BundleDefinition[] removeExtensionX(ConfigPro config, String extensionID, boolean removePhysical)
			throws IOException, PageException, BundleException, ConverterException {
		if (!Decision.isUUId(extensionID)) throw new IOException("id [" + extensionID + "] is invalid, it has to be a UUID");

		Array children = ConfigUtil.getAsArray("extensions", root);
		int[] keys = children.intKeys();

		// Update
		Struct el;
		String id;
		String[] arr;
		boolean storeChildren = false;
		BundleDefinition[] bundles;
		Log log = ThreadLocalPageContext.getLog(config, "deploy");
		int key;
		for (int i = keys.length - 1; i >= 0; i--) {
			key = keys[i];
			el = Caster.toStruct(children.get(key, null), null);
			if (el == null) continue;

			id = Caster.toString(el.get(KeyConstants._id, null), null);
			if (extensionID.equalsIgnoreCase(id)) {
				bundles = RHExtension.toBundleDefinitions(ConfigUtil.getAsString("bundles", el, null)); // get existing bundles before populate new ones

				// bundles
				arr = _removeExtensionCheckOtherUsage(children, el, "bundles");
				// removeBundles(arr,removePhysical);
				// flds
				arr = _removeExtensionCheckOtherUsage(children, el, "flds");
				removeFLDs(log, arr);
				// tlds
				arr = _removeExtensionCheckOtherUsage(children, el, "tlds");
				removeTLDs(log, arr);
				// contexts
				arr = _removeExtensionCheckOtherUsage(children, el, "contexts");
				storeChildren = removeContext(config, false, log, arr);

				// webcontexts
				arr = _removeExtensionCheckOtherUsage(children, el, "webcontexts");
				storeChildren = removeWebContexts(config, false, log, arr);

				// applications
				arr = _removeExtensionCheckOtherUsage(children, el, "applications");
				removeApplications(config, log, arr);

				// components
				arr = _removeExtensionCheckOtherUsage(children, el, "components");
				removeComponents(config, false, arr);

				// configs
				arr = _removeExtensionCheckOtherUsage(children, el, "config");
				removeConfigs(config, false, arr);

				// plugins
				arr = _removeExtensionCheckOtherUsage(children, el, "plugins");
				removePlugins(config, log, arr);
				children.removeEL(key);

				// remove files
				String version = Caster.toString(el.get(KeyConstants._version, null), null);
				Resource file = RHExtension.getMetaDataFile(config, id, version);
				if (file.isFile()) file.delete();
				RHExtension.removeExtensionInstalledFile(config, id, version);

				return bundles;
			}
		}
		return null;
	}

	public static void cleanBundles(RHExtension rhe, ConfigPro config, BundleDefinition[] candiatesToRemove) {
		if (ArrayUtil.isEmpty(candiatesToRemove)) return;

		BundleCollection coreBundles = ConfigUtil.getEngine(config).getBundleCollection();

		// core master
		_cleanBundles(candiatesToRemove, coreBundles.core.getSymbolicName(), coreBundles.core.getVersion());

		// core slaves
		Iterator<Bundle> it = coreBundles.getSlaves();
		Bundle b;
		while (it.hasNext()) {
			b = it.next();
			_cleanBundles(candiatesToRemove, b.getSymbolicName(), b.getVersion());
		}

		// all extension
		Iterator<RHExtension> itt = config.getAllRHExtensions().iterator();
		RHExtension _rhe;
		while (itt.hasNext()) {
			_rhe = itt.next();
			if (rhe != null && rhe.equals(_rhe)) continue;
			BundleInfo[] bundles = _rhe.getMetadata().getBundles(null);
			if (bundles != null) {
				for (BundleInfo bi: bundles) {
					_cleanBundles(candiatesToRemove, bi.getSymbolicName(), bi.getVersion());
				}
			}
		}

		// now we only have BundlesDefs in the array no longer used
		for (BundleDefinition ctr: candiatesToRemove) {
			if (ctr != null) OSGiUtil.removeLocalBundleSilently(ctr.getName(), ctr.getVersion(), null, true);
		}
	}

	private static void _cleanBundles(BundleDefinition[] candiatesToRemove, String name, Version version) {
		BundleDefinition bd;
		for (int i = 0; i < candiatesToRemove.length; i++) {
			bd = candiatesToRemove[i];

			if (bd != null && name.equalsIgnoreCase(bd.getName())) {
				if (version == null) {
					if (bd.getVersion() == null) candiatesToRemove[i] = null; // remove that from array
				}
				else if (bd.getVersion() != null && version.equals(bd.getVersion())) {
					candiatesToRemove[i] = null; // remove that from array
				}
			}
		}
	}

	// virtual paths (see toMappingKey) of the mappings declared by all installed extensions except the given one
	private static Set<String> getMappingsUsedByOtherExtensions(ConfigPro config, RHExtension rhe) {
		Set<String> used = new HashSet<>();
		List<Map<String, String>> mappings;
		for (RHExtension other: config.getAllRHExtensions()) {
			if (other == null || rhe.getId().equalsIgnoreCase(other.getId())) continue;
			mappings = other.getMetadata().getMappings();
			if (ArrayUtil.isEmpty(mappings)) continue;
			for (Map<String, String> map: mappings) {
				used.add(toMappingKey(map.get("virtual")));
			}
		}
		return used;
	}

	private static String toMappingKey(String virtual) {
		if (virtual == null) return "";
		virtual = virtual.trim().toLowerCase();
		while (virtual.length() > 1 && virtual.endsWith("/")) virtual = virtual.substring(0, virtual.length() - 1);
		return virtual;
	}

	private String[] _removeExtensionCheckOtherUsage(Array children, Struct curr, String type) {
		String currVal = ConfigUtil.getAsString(type, curr, null);
		if (StringUtil.isEmpty(currVal)) return null;
		Key[] keys = children.keys();
		String otherVal;
		Struct other;
		Set<String> currSet = ListUtil.toSet(ListUtil.trimItems(ListUtil.listToStringArray(currVal, ',')));
		String[] otherArr;
		Key key;
		for (int i = keys.length - 1; i >= 0; i--) {
			key = keys[i];
			Struct tmp = Caster.toStruct(children.get(key, null), null);
			if (tmp == null) continue;

			other = tmp;
			if (other == curr) continue;
			otherVal = ConfigUtil.getAsString(type, other, null);
			if (StringUtil.isEmpty(otherVal)) continue;
			otherArr = ListUtil.trimItems(ListUtil.listToStringArray(otherVal, ','));
			for (int y = 0; y < otherArr.length; y++) {
				currSet.remove(otherArr[y]);
			}
		}
		return currSet.toArray(new String[currSet.size()]);
	}

	/**
	 * 
	 * @param config
	 * @param ext
	 * @return the bundles used before when this was a update, if it is a new extension then null is
	 *         returned
	 * @throws IOException
	 * @throws BundleException
	 * @throws PageException
	 */
	public BundleDefinition[] _updateExtension(ConfigPro config, RHExtension ext) throws IOException, BundleException, PageException {
		if (!Decision.isUUId(ext.getId())) throw new IOException("id [" + ext.getId() + "] is invalid, it has to be a UUID");
		Array children = ConfigUtil.getAsArray("extensions", root);
		int[] keys = children.intKeys();
		int key;
		// Update
		Struct el;
		String id;
		BundleDefinition[] old;
		boolean hasNoneId = false;

		// update check by id match
		for (int i = keys.length - 1; i >= 0; i--) {
			try {
				key = keys[i];
				el = Caster.toStruct(children.get(key, null), null);
				if (el == null) continue;
				id = Caster.toString(el.get(KeyConstants._id, null), null);
				if (StringUtil.isEmpty(id)) hasNoneId = true;
				if (ext.getId().equalsIgnoreCase(id)) {
					old = RHExtension.toBundleDefinitions(ConfigUtil.getAsString("bundles", el, null)); // get existing bundles before populate new ones
					ext.populate(el, false);
					old = minus(old, OSGiUtil.toBundleDefinitions(ext.getMetadata().getBundles()));
					return old;
				}
			}
			catch (Exception e) {
				throw Caster.toPageException(e);
			}
		}
		// update everything else than id TODO make more streamline
		if (hasNoneId) {
			for (int i = keys.length - 1; i >= 0; i--) {
				try {
					key = keys[i];
					el = Caster.toStruct(children.get(key, null), null);
					if (el == null || el.get(KeyConstants._id, null) != null) continue;

					String res = Caster.toString(el.get(KeyConstants._resource, null), null);
					if (StringUtil.isEmpty(res)) res = Caster.toString(el.get(KeyConstants._path, null), null);
					if (StringUtil.isEmpty(res)) res = Caster.toString(el.get(KeyConstants._url, null), null);

					Resource r;
					if (!StringUtil.isEmpty(res) && (r = ResourceUtil.toResourceExisting(config, res, null)) != null) {
						try {
							RHExtension _ext = RHExtension.getInstance(config, r);// TODO not load it again!
							if (_ext != null && _ext.getId().equalsIgnoreCase(ext.getId())) {
								old = RHExtension.toBundleDefinitions(ConfigUtil.getAsString("bundles", el, null)); // get existing bundles before populate new ones
								ext.populate(el, false);
								old = minus(old, OSGiUtil.toBundleDefinitions(ext.getMetadata().getBundles()));
								return old;
							}
						}
						catch (Exception ee) {}
					}
				}
				catch (Exception e) {
					throw Caster.toPageException(e);
				}
			}
		}

		// Insert
		el = new StructImpl(Struct.TYPE_LINKED);
		ext.populate(el, false);
		children.appendEL(el);

		return null;
	}

	private BundleDefinition[] minus(BundleDefinition[] oldBD, BundleDefinition[] newBD) {
		List<BundleDefinition> list = new ArrayList<>();
		boolean has;
		for (BundleDefinition o: oldBD) {
			has = false;
			for (BundleDefinition n: newBD) {
				if (o.equals(n)) {
					has = true;
					break;
				}
			}
			if (!has) list.add(o);
		}
		return list.toArray(new BundleDefinition[list.size()]);
	}

	private String getInstalledExtensionVersion(final ConfigPro config, final String id, final String defaultValue) {
		Array children = ConfigUtil.getAsArray("extensions", root);

		if (children != null) {
			int[] keys = children.intKeys();
			for (int i: keys) {

				Struct tmp = Caster.toStruct(children.get(i, null), null);
				if (tmp == null) continue;

				String _id = Caster.toString(tmp.get(KeyConstants._id, null), null);
				if (!id.equals(_id)) continue;

				String _version = Caster.toString(tmp.get(KeyConstants._version, null), null);
				if (_version == null) continue;

				Resource res = RHExtension.getExtensionInstalledFile(config, _id, _version, null);
				if (res != null) return _version;

			}
		}
		return defaultValue;
	}

	/**
	 * returns the version if the extension is available
	 * 
	 * @param config
	 * @param ed
	 * @return
	 * @throws PageException
	 * @throws IOException
	 */
	public static RHExtension hasRHExtensionInstalled(ConfigPro config, ExtensionDefintion ed) throws PageException, IOException {
		ConfigAdmin admin = new ConfigAdmin(config, null);
		return admin._hasRHExtensionInstalled(config, ed);
	}

	private RHExtension _hasRHExtensionInstalled(ConfigPro config, ExtensionDefintion ed) throws PageException {

		Array children = ConfigUtil.getAsArray("extensions", root);
		int[] keys = children.intKeys();
		RHExtension tmp;
		try {
			String id, v;
			for (int key: keys) {
				Struct sct = Caster.toStruct(children.get(key, null), null);
				if (sct == null) continue;
				id = Caster.toString(sct.get(KeyConstants._id, null), null);
				v = Caster.toString(sct.get(KeyConstants._version, null), null);
				if (!RHExtension.isInstalled(config, id, v)) continue;

				if (ed.equals(new ExtensionDefintion(id, v))) return RHExtension.getInstance(config, id, v);
			}
			return null;
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	public void updateAuthKey(String key) throws PageException {
		checkWriteAccess();
		key = key.trim();

		// merge new key and existing
		ConfigServerImpl cs = config;
		String[] keys = cs.getAuthenticationKeys();
		Set<String> set = new HashSet<String>();
		for (int i = 0; i < keys.length; i++) {
			set.add(keys[i]);
		}
		set.add(key);

		root.setEL("authKeys", authKeysAsList(set));

	}

	public void removeAuthKeys(String key) throws PageException {
		checkWriteAccess();
		key = key.trim();

		// remove key
		ConfigServerImpl cs = config;
		String[] keys = cs.getAuthenticationKeys();
		Set<String> set = new HashSet<String>();
		for (int i = 0; i < keys.length; i++) {
			if (!key.equals(keys[i])) set.add(keys[i]);
		}

		root.setEL("authKeys", authKeysAsList(set));
	}

	public void updateAPIKey(String key) throws SecurityException, ApplicationException {
		checkWriteAccess();
		key = key.trim();
		if (!Decision.isGUId(key)) throw new ApplicationException("Passed API Key [" + key + "] is not valid");
		root.setEL("apiKey", key);

	}

	public void removeAPIKey() throws PageException {
		checkWriteAccess();
		if (root.containsKey("apiKey")) rem(root, "apiKey");
	}

	private String authKeysAsList(Set<String> set) throws PageException {
		StringBuilder sb = new StringBuilder();
		Iterator<String> it = set.iterator();
		String key;
		while (it.hasNext()) {
			key = it.next().trim();
			if (sb.length() > 0) sb.append(',');
			try {
				sb.append(URLEncoder.encode(key, "UTF-8"));
			}
			catch (UnsupportedEncodingException e) {
				throw Caster.toPageException(e);
			}
		}
		return sb.toString();
	}

	Resource[] updatePlugin(InputStream is, String realpath, boolean closeStream) throws PageException, IOException {
		List<Resource> filesDeployed = new ArrayList<Resource>();
		// LDEV-5847 plugins are shared by all web contexts, so deploy them even before a web context exists (e.g. extensions installed via .CFConfig.json on startup)
		deployFileFromStream(config.getPluginDirectory(), is, realpath, closeStream, filesDeployed);
		return filesDeployed.toArray(new Resource[filesDeployed.size()]);
	}

	public void updatePlugin(PageContext pc, Resource src) throws PageException, IOException {
		// convert to a directory when it is a zip
		if (!src.isDirectory()) {
			if (!IsZipFile.invoke(src))
				throw new ApplicationException("Path [" + src.getAbsolutePath() + "] is invalid, it has to be a path to an existing zip file or a directory containing a plugin");
			src = ResourceUtil.toResourceExisting(pc, "zip://" + src.getAbsolutePath());
		}
		String name = ResourceUtil.getName(src.getName());
		if (!PluginFilter.doAccept(src)) throw new ApplicationException("Plugin [" + src.getAbsolutePath() + "] is invalid, missing one of the following files [Action."
				+ Constants.getCFMLComponentExtension() + ",language.xml] in root, existing files are [" + lucee.runtime.type.util.ListUtil.arrayToList(src.list(), ", ") + "]");

		Resource dir = config.getPluginDirectory();
		Resource trgDir = dir.getRealResource(name);
		if (trgDir.exists()) {
			trgDir.remove(true);
		}

		ResourceUtil.copyRecursive(src, trgDir);
	}

	private static void setClass(Struct el, Class instanceOfClass, String prefix, ClassDefinition cd) throws PageException {
		if (cd == null || StringUtil.isEmpty(cd.getClassName())) return;

		if (prefix.endsWith("-")) prefix = prefix.substring(0, prefix.length() - 1);
		boolean hp = !prefix.isEmpty();
		// validate class
		try {
			Class clazz = cd.getClazz();

			if (instanceOfClass != null && !Reflector.isInstaneOf(clazz, instanceOfClass, false))
				throw new ApplicationException("Class [" + clazz.getName() + "] is not of type [" + instanceOfClass.getName() + "]");
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}

		// first clean up
		if (el.containsKey(hp ? prefix + "BundleName" : "bundleName")) el.remove(hp ? prefix + "BundleName" : "bundleName");
		if (el.containsKey(hp ? prefix + "BundleVersion" : "bundleVersion")) el.remove(hp ? prefix + "BundleVersion" : "bundleVersion");
		if (el.containsKey(hp ? prefix + "Maven" : "maven")) el.remove(hp ? prefix + "Maven" : "maven");

		el.setEL(hp ? prefix + "Class" : "class", cd.getClassName().trim());

		// OSGi
		if (cd.isBundle()) {
			el.setEL(hp ? prefix + "BundleName" : "bundleName", cd.getName());
			if (cd.hasVersion()) el.setEL(hp ? prefix + "BundleVersion" : "bundleVersion", cd.getVersionAsString());
		}
		// Maven
		else if (((ClassDefinitionImpl) cd).isMaven()) {
			el.setEL(hp ? prefix + "Maven" : "maven", MavenUtil.toString(((ClassDefinitionImpl) cd).getMaven()));
		}
	}

	/**
	 * like setClass, but for appenders and layouts the log engine resolves by class name (the built-in
	 * ones, from the Lucee core or the bundled log4j), only the class name is stored. Otherwise the
	 * config pins the current core / log4j bundle version, which no longer exists after an update
	 * (LDEV-5682).
	 */
	private static void setLogClass(ConfigPro config, Struct el, String prefix, ClassDefinition cd) throws PageException {
		setClass(el, null, prefix, cd);
		if (cd == null || !cd.isBundle() || StringUtil.isEmpty(cd.getClassName())) return;

		LogEngine engine = config.getLogEngine();
		ClassDefinition builtIn = "appender".equals(prefix) ? engine.appenderClassDefintion(cd.getClassName()) : engine.layoutClassDefintion(cd.getClassName());
		if (builtIn != null && builtIn.isBundle() && builtIn.isClassNameEqualTo(cd.getClassName()) && StringUtil.emptyIfNull(builtIn.getName()).equals(cd.getName())) {
			el.removeEL(KeyImpl.init(prefix + "BundleName"));
			el.removeEL(KeyImpl.init(prefix + "BundleVersion"));
		}
	}

	private void removeClass(Struct el, String prefix) {
		if (prefix.endsWith("-")) prefix = prefix.substring(0, prefix.length() - 1);
		boolean hp = !prefix.isEmpty();
		el.removeEL(KeyImpl.init(hp ? prefix + "Class" : "class"));
		el.removeEL(KeyImpl.init(hp ? prefix + "BundleName" : "bundleName"));
		el.removeEL(KeyImpl.init(hp ? prefix + "BundleVersion" : "bundleVersion"));
		el.removeEL(KeyImpl.init(hp ? prefix + "Maven" : "maven"));
	}

	public final static class PluginFilter implements ResourceFilter {
		@Override
		public boolean accept(Resource res) {
			return doAccept(res);
		}

		public static boolean doAccept(Resource res) {
			return res.isDirectory() && (res.getRealResource("/Action." + Constants.getCFMLComponentExtension()).isFile()) && res.getRealResource("/language.xml").isFile();
		}

	}

	public void updateQueue(Integer max, Integer timeout, Boolean enable) throws PageException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("Accces Denied to update queue settings");
		if (max != null && max.intValue() < 1) throw new ApplicationException("Request queue max [" + max + "] is invalid, it must be a number greater than 0");

		// max
		if (max == null) rem(root, "requestQueueMax");
		else root.setEL("requestQueueMax", max);
		// total
		if (timeout == null) rem(root, "requestQueueTimeout");
		else root.setEL("requestQueueTimeout", timeout);
		// enable
		if (enable == null) rem(root, "requestQueueEnable");
		else root.setEL("requestQueueEnable", enable);
	}

	public void updateCGIReadonly(Boolean cgiReadonly) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("Accces Denied to update scope setting");

		root.setEL("cgiScopeReadOnly", Caster.toString(cgiReadonly, ""));
	}

	public void updateFormUrlAsStruct(Boolean formUrlAsStruct) throws SecurityException {
		checkWriteAccess();
		boolean hasAccess = ConfigUtil.hasAccess(config, SecurityManager.TYPE_SETTING);
		if (!hasAccess) throw new SecurityException("Accces Denied to update scope setting");

		root.setEL("formUrlAsStruct", Caster.toString(formUrlAsStruct, ""));
	}

	public void updateConfig(Struct data, boolean flushExistingData) throws SecurityException {
		checkWriteAccess();
		if (flushExistingData) root.clear();
		ConfigMerge.merge(root, data);
	}

	public static class AlreadyInstalledExtension extends ApplicationException {
		public AlreadyInstalledExtension(RHExtension ext) {
			super("the extension " + ext.getMetadata().getName() + " (id: " + ext.getId() + ") in version " + ext.getVersion() + " is already installed");
		}
	}
}
