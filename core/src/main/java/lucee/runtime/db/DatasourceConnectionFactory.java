package lucee.runtime.db;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.commons.pool2.BasePooledObjectFactory;
import org.apache.commons.pool2.PooledObject;
import org.apache.commons.pool2.impl.DefaultPooledObject;

import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.StringUtil;
import lucee.runtime.config.Config;
import lucee.runtime.config.DatasourceConnPool;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.exp.DatabaseException;
import lucee.runtime.exp.PageException;

public final class DatasourceConnectionFactory extends BasePooledObjectFactory<DatasourceConnection> {
	private static final ConcurrentHashMap<String, String> tokens = new ConcurrentHashMap<String, String>();

	private DatasourceConnPool pool;
	private final Config config;
	private final DataSource datasource;
	private final boolean useDatasourceCredentials;
	private final String username;
	private final String password;
	private final String logName;
	private final Log log;

	public DatasourceConnectionFactory(Config config, DataSource datasource, String username, String password, String logName) {
		this.config = config;
		this.datasource = datasource;

		// LDEV-7170 / LDEV-6296: explicit credentials that match the datasource's own share the default pool
		// (createId), so they must also follow the datasource's {secret:...} credentials, whichever call creates the pool
		if (isDatasourceCredentials(datasource, username, password)) {
			this.useDatasourceCredentials = true;
			this.username = datasource.getUsername();
			this.password = datasource.getPassword();
		}
		else {
			this.useDatasourceCredentials = false;
			this.username = username;
			this.password = (password == null) ? "" : password;
		}

		this.logName = StringUtil.isEmpty(logName) ? null : logName;
		this.log = ThreadLocalPageContext.getLog(config, this.logName != null ? this.logName : "application");
		// TODO use socketTimeout
	}

	public void setPool(DatasourceConnPool pool) {
		this.pool = pool;
	}

	@Override
	public DatasourceConnection create() throws IOException, PageException {
		if (LogUtil.doesDebug(log)) log.log(Log.LEVEL_DEBUG, "connection", "create datasource connection: " + datasource.getName());

		String u = useDatasourceCredentials ? null : username;
		String p = useDatasourceCredentials ? null : password;
		Connection conn = null;
		try {
			conn = (datasource).getConnection(config, u, p);
		}
		catch (SQLException e) {
			throw new IOException(e);
		}
		catch (Exception e) {
			throw ExceptionUtil.toIOException(e);
		}
		// LDEV-1422 per JDBC spec a driver returns null for a connection string it does not accept
		if (conn == null) throw invalidConnectionString();
		return new DatasourceConnectionImpl(pool, conn, (DataSourcePro) datasource, u, p);
	}

	private DatabaseException invalidConnectionString() {
		String driver = null;
		try {
			driver = datasource.getClassDefinition().getClassName();
		}
		catch (Exception e) {
		}
		return new DatabaseException(
				"Could not create connection to datasource [" + datasource.getName() + "] with connection string [" + datasource.getConnectionStringTranslated()
						+ "], verify your connection settings.",
				"The JDBC driver" + (StringUtil.isEmpty(driver) ? "" : " [" + driver + "]") + " returned no connection, the connection string is not supported by this driver.",
				null, null);
	}

	/**
	 * Use the default PooledObject implementation.
	 */
	@Override
	public PooledObject<DatasourceConnection> wrap(DatasourceConnection dc) {
		return new DefaultPooledObject<DatasourceConnection>(dc);
	}

	@Override
	public boolean validateObject(PooledObject<DatasourceConnection> p) {
		if (LogUtil.doesDebug(log)) log.log(Log.LEVEL_DEBUG, "connection", "validate datasource connection: " + datasource.getName());
		DatasourceConnection dc = p.getObject();

		if (dc.isTimeout()) {
			if (LogUtil.doesDebug(log)) log.log(Log.LEVEL_DEBUG, "connection", "reached idle timeout for datasource connection: " + datasource.getName());
			return false;
		}

		if (dc.isLifecycleTimeout()) {
			if (LogUtil.doesDebug(log)) log.log(Log.LEVEL_DEBUG, "connection", "reached life timeout for datasource connection: " + datasource.getName());
			return false;
		}

		try {
			if (dc.getConnection().isClosed()) {
				if (LogUtil.doesDebug(log)) log.log(Log.LEVEL_DEBUG, "connection", "datasource connection is closed: " + datasource.getName());
				return false;
			}
		}
		catch (Exception e) {
			LogUtil.log(config, "connection", e, Log.LEVEL_ERROR, logName);
			return false;
		}

		try {
			// LDEV-4213 a connection that threw a SQLException is validated once, even when validate is set to false
			DatasourceConnectionImpl suspect = dc instanceof DatasourceConnectionImpl && ((DatasourceConnectionImpl) dc).isSuspect() ? (DatasourceConnectionImpl) dc : null;
			if ((suspect != null || dc.getDatasource().validate()) && !DataSourceUtil.isValid(dc, 1)) {
				if (LogUtil.doesDebug(log)) log.log(Log.LEVEL_DEBUG, "connection", "datasource connection failed isValid check: " + datasource.getName());
				return false;
			}
			if (suspect != null) suspect.clearSuspect();
		}
		catch (Exception e) {
			LogUtil.log(config, "connection", e, Log.LEVEL_ERROR, logName);
			return false; // validation exception means connection is bad
		}

		if (dc instanceof DatasourceConnectionImpl) {
			((DatasourceConnectionImpl) dc).touch();
		}

		return true;
	}

	@Override
	public void activateObject(PooledObject<DatasourceConnection> p) throws PageException {
		if (LogUtil.doesDebug(log)) log.log(Log.LEVEL_DEBUG, "connection", "activate datasource connection: " + datasource.getName());
		((DatasourceConnectionImpl) p.getObject()).using();
	}

	@Override
	public void destroyObject(PooledObject<DatasourceConnection> p) throws PageException {
		if (LogUtil.doesDebug(log)) log.log(Log.LEVEL_DEBUG, "connection", "destroy datasource connection: " + datasource.getName());
		DatasourceConnection dc = null;
		try {
			dc = p.getObject();
			dc.getConnection().close();
		}
		catch (SQLException e) {
			throw new DatabaseException(e, dc);
		}
	}

	/**
	 * @return true if no explicit username is given, or the explicit credentials match the credentials of
	 *         the datasource itself
	 */
	public static boolean isDatasourceCredentials(DataSource datasource, String user, String pass) {
		if (StringUtil.isEmpty(user)) return true;
		return matchesDatasourceCredentials(datasource, user, pass);
	}

	/**
	 * @return true if explicit credentials are given and match the credentials of the datasource itself
	 */
	static boolean matchesDatasourceCredentials(DataSource datasource, String user, String pass) {
		return !StringUtil.isEmpty(user) && StringUtil.emptyIfNull(user).equals(StringUtil.emptyIfNull(datasource.getUsername()))
				&& StringUtil.emptyIfNull(pass).equals(StringUtil.emptyIfNull(datasource.getPassword()));
	}

	public static String createId(DataSource datasource, String user, String pass) {
		// Normalise credentials that match the datasource's own to (null, null) so the
		// pool key collapses onto the server-cred pool. Without this, a cfquery passing
		// matching credentials creates a duplicate (shadow) pool — see LDEV-6296.
		if (matchesDatasourceCredentials(datasource, user, pass)) {
			user = null;
			pass = null;
		}
		String str = new StringBuilder().append(datasource.id()).append("::").append(user).append(":").append(pass).toString();
		String lock = tokens.putIfAbsent(str, str);
		if (lock == null) {
			lock = str;
		}
		return lock;
	}

	public DataSource getDatasource() {
		return datasource;
	}

	public String getUsername() {
		return username;
	}

	public String getPassword() {
		return password;
	}
}
