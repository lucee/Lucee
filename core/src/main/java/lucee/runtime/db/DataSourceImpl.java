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
package lucee.runtime.db;

import java.sql.SQLException;
import java.util.Iterator;
import java.util.Map.Entry;
import java.util.TimeZone;
import java.util.regex.Pattern;

import org.osgi.framework.BundleException;

import lucee.commons.io.log.Log;
import lucee.commons.io.res.Resource;
import lucee.commons.lang.ClassException;
import lucee.commons.lang.StringUtil;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigUtil;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.op.Caster;
import lucee.runtime.tag.listener.TagListener;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.util.CollectionUtil;

public final class DataSourceImpl extends DataSourceSupport {

	private String connStr;
	private String host;
	private String database;
	private int port;
	private String connStrTranslated;
	private Struct custom;
	private String dbdriver;
	private final ParamSyntax paramSyntax;
	private final boolean alwaysSetTimeout;
	private String bundleName;
	private String bundleVersion;

	/**
	 * 
	 * @param config
	 * @param name
	 * @param cd
	 * @param host
	 * @param connStr
	 * @param bundleName
	 * @param bundleVersion
	 * @param database
	 * @param port
	 * @param username
	 * @param password
	 * @param listener
	 * @param connectionLimit
	 * @param idleTimeout
	 * @param liveTimeout
	 * @param metaCacheTimeout
	 * @param blob
	 * @param clob
	 * @param allow
	 * @param custom
	 * @param readOnly
	 * @param validate
	 * @param storage
	 * @param timezone
	 * @param dbdriver
	 * @param paramSyntax
	 * @param literalTimestampWithTSOffset
	 * @param alwaysSetTimeout
	 * @param requestExclusive
	 * @param alwaysResetConnections
	 * @param log
	 * @throws BundleException
	 * @throws ClassException
	 * @throws SQLException
	 */
	public DataSourceImpl(Config config, String name, ClassDefinition cd, String host, String connStr, String bundleName, String bundleVersion, String database, int port,
			String username, String password, TagListener listener, int connectionLimit, int idleTimeout, int liveTimeout, int minIdle, int maxIdle, int maxTotal,
			long metaCacheTimeout, boolean blob, boolean clob, int allow, Struct custom, boolean readOnly, boolean validate, boolean storage, TimeZone timezone, String dbdriver,
			ParamSyntax paramSyntax, boolean literalTimestampWithTSOffset, boolean alwaysSetTimeout, boolean requestExclusive, boolean alwaysResetConnections, Log log)
			throws BundleException, ClassException, SQLException {

		super(config, name, cd, username, ConfigUtil.decrypt(password), listener, blob, clob, connectionLimit, idleTimeout, liveTimeout, minIdle, maxIdle, maxTotal,
				metaCacheTimeout, timezone, allow < 0 ? ALLOW_ALL : allow, storage, readOnly, validate, requestExclusive, alwaysResetConnections, literalTimestampWithTSOffset,
				log);

		this.bundleName = bundleName;
		this.bundleVersion = bundleVersion;
		this.host = host;
		this.database = database;
		this.connStr = connStr;
		this.port = port;

		this.custom = custom;

		this.connStrTranslated = connStr;
		this.paramSyntax = (paramSyntax == null) ? ParamSyntaxImpl.DEFAULT : paramSyntax;
		this.alwaysSetTimeout = alwaysSetTimeout;
		translateConnStr();
		// LDEV-6910
		connStrTranslated = fillFileDatabaseDefaults(ThreadLocalPageContext.getConfig(config), connStrTranslated);

		this.dbdriver = dbdriver;
	}

	private void translateConnStr() {
		connStrTranslated = translateConnStr(connStrTranslated, host, database, port, getUsername(), getPassword(), custom);
	}

	private String translateConnStr(String src, String h, String db, int p, String user, String pass, Struct cust) {
		src = replace(src, "host", h, false, false);
		src = replace(src, "database", db, false, false);
		src = replace(src, "port", Caster.toString(p), false, false);
		src = replace(src, "username", user, false, false);
		src = replace(src, "password", pass, false, false);

		if (cust != null) {
			Iterator<Entry<Key, Object>> it = cust.entryIterator();
			Entry<Key, Object> e;
			boolean leading = true;
			while (it.hasNext()) {
				e = it.next();
				src = replace(src, e.getKey().getString(), Caster.toString(e.getValue(), ""), true, leading);
				leading = false;
			}
		}
		return src;
	}

	@Override
	protected String resolveConnectionString(Config config, String resolvedUser, String resolvedPass) {
		DataSourceSecretRefs refs = getSecretRefs();
		if (refs == null || !refs.hasConnectionStringSecrets(connStr)) return connStrTranslated;

		String baseConnStr = refs.resolveConnStr(config, connStr);
		String rHost = refs.resolveHost(config, host);
		String rDatabase = refs.resolveDatabase(config, database);
		int rPort = refs.resolvePort(config, port);
		Struct rCustom = refs.resolveCustom(config, custom);

		String translated = translateConnStr(baseConnStr, rHost, rDatabase, rPort, resolvedUser, resolvedPass, rCustom);
		return fillFileDatabaseDefaults(config, translated);
	}

	private static final Pattern EMPTY_MODE_PARAM = Pattern.compile(";MODE=(?=;|$)", Pattern.CASE_INSENSITIVE);
	private static final String PATH = "{path}";
	private static final String MODE = "{mode}";

	/**
	 * LDEV-6910: the connection string templates of the file based databases (H2, HSQLDB, DuckDB,
	 * Derby) contain {path} and (H2, Derby) {mode}. Only the admin driver forms fill them (through the
	 * custom settings), so a datasource defined with [type] or with class + host/port/database kept them
	 * as literal text in the connection URL. What is still not filled after the regular replacements
	 * gets a default: {path} the directory "db" in the Lucee config directory, {mode} nothing (a
	 * dangling ";MODE=" is removed).
	 *
	 * @param config config used to resolve the default path
	 * @param connStr connection string after the regular replacements
	 * @return connection string without {path} and {mode}
	 */
	public static String fillFileDatabaseDefaults(Config config, String connStr) {
		if (connStr == null) return connStr;
		boolean hasPath = StringUtil.indexOfIgnoreCase(connStr, PATH) != -1;
		boolean hasMode = StringUtil.indexOfIgnoreCase(connStr, MODE) != -1;
		if (!hasPath && !hasMode) return connStr;

		if (hasPath) {
			String path = getDefaultFileDatabasePath(config);
			if (path != null) connStr = StringUtil.replace(connStr, PATH, path, false, true);
		}
		if (hasMode) {
			connStr = StringUtil.replace(connStr, MODE + ":", "", false, true); // Derby: jdbc:derby:{mode}:{path}{database}
			connStr = StringUtil.replace(connStr, MODE, "", false, true);
			connStr = EMPTY_MODE_PARAM.matcher(connStr).replaceAll("");
		}
		return connStr;
	}

	private static String getDefaultFileDatabasePath(Config config) {
		if (config == null) return null;
		try {
			Resource dir = config.getConfigDir().getRealResource("db");
			if (!dir.isDirectory()) dir.mkdirs();
			String path = dir.getAbsolutePath().replace('\\', '/');
			return path.endsWith("/") ? path : path + "/";
		}
		catch (Exception e) {
			return null;
		}
	}

	private String replace(String src, String name, String value, boolean doQueryString, boolean leading) {
		if (value == null) value = "";
		if (StringUtil.indexOfIgnoreCase(src, "{" + name + "}") != -1) {
			return StringUtil.replace(src, "{" + name + "}", value, false);
		}
		if (!doQueryString) return src;

		// FUTURE remove; this is for backward compatibility to old MSSQL driver
		if (ParamSyntaxImpl.DEFAULT.equals(paramSyntax) && getClassDefinition().getClassName().indexOf("microsoft") != -1
				|| getClassDefinition().getClassName().indexOf("jtds") != -1)
			return src += ';' + name + '=' + value;
		return src += (leading ? paramSyntax.getLeadingDelimiter() : paramSyntax.getDelimiter()) + name + paramSyntax.getSeparator() + value;
		// return src+=((src.indexOf('?')!=-1)?'&':'?')+name+'='+value;
	}

	@Override
	public String getDsnOriginal() {
		return getConnectionString();
	}

	@Override
	public String getConnectionString() {
		return connStr;
	}

	@Override
	public String getDsnTranslated() {
		return getConnectionStringTranslated();
	}

	@Override
	public String getConnectionStringTranslated() {
		return connStrTranslated;
	}

	@Override
	public String getDatabase() {
		return database;
	}

	@Override
	public int getPort() {
		return port;
	}

	@Override
	public String getHost() {
		return host;
	}

	@Override
	public ParamSyntax getParamSyntax() {
		return paramSyntax;
	}

	@Override
	public boolean getAlwaysSetTimeout() {
		return alwaysSetTimeout;
	}

	@Override
	public Object clone() {
		return _clone(isReadOnly());
	}

	@Override
	public DataSource cloneReadOnly() {
		return _clone(true);
	}

	public DataSource _clone(boolean readOnly) {
		try {
			DataSourceImpl ds = new DataSourceImpl(ThreadLocalPageContext.getConfig(), getName(), getClassDefinition(), host, connStr, bundleName, bundleVersion, database, port, getUsername(),
					getPassword(), getListener(), getConnectionLimit(), getIdleTimeout(), getLiveTimeout(), getMinIdle(), getMaxIdle(), getMaxTotal(), getMetaCacheTimeout(),
					isBlob(), isClob(), allow, custom, readOnly, validate(), isStorage(), getTimeZone(), dbdriver, getParamSyntax(), getLiteralTimestampWithTSOffset(),
					alwaysSetTimeout, isRequestExclusive(), isAlwaysResetConnections(), getLog());
			ds.setSecretRefs(getSecretRefs());
			return ds;
		}
		catch (RuntimeException re) {
			throw re; // this should never happens, because the class was already loaded in this object
		}
		catch (Exception e) {
			throw new RuntimeException(e); // this should never happens, because the class was already loaded in this object
		}
	}

	@Override
	public String getCustomValue(String key) {
		return Caster.toString(custom.get(KeyImpl.init(key), null), "");
	}

	@Override
	public String[] getCustomNames() {
		return CollectionUtil.keysAsString(custom);
	}

	@Override
	public Struct getCustoms() {
		return (Struct) custom.clone();
	}

	public String getDbDriver() {
		return dbdriver;
	}
}