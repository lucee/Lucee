package lucee.runtime.db;

import java.io.Serializable;
import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.StringUtil;
import lucee.commons.net.URLDecoder;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigPro;
import lucee.runtime.config.ConfigUtil;
import lucee.runtime.op.Caster;
import lucee.runtime.security.SecretProvider;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.util.KeyConstants;
import lucee.runtime.type.util.ListUtil;

/**
 * LDEV-7170: Holds unresolved (post-env) {secret:...} placeholder references for a datasource so
 * new physical connections can re-resolve credentials and refresh the provider once on auth
 * failure.
 */
public final class DataSourceSecretRefs implements Serializable {

	private static final long serialVersionUID = 1L;
	public static final long DEFAULT_REFRESH_THROTTLE_MS = 30_000L;

	private static final String[] CONN_STR_KEYS = new String[] { "connectionString", "dsn", "connStr", "url" };

	private final String username;
	private final String password;
	private final String host;
	private final String port;
	private final String database;
	private final String connStr;
	private final Map<Key, String> custom;

	private final Set<String> providerNames;
	private final boolean hasUnnamedProvider;

	private final AtomicLong lastRefresh = new AtomicLong(0L);
	private volatile long refreshThrottleMs = DEFAULT_REFRESH_THROTTLE_MS;
	// LDEV-7170 review: concurrent callers wait for a running refresh instead of being throttled while it is still in flight
	private final Object refreshLock = new Object();

	public DataSourceSecretRefs(String username, String password, String host, String port, String database, String connStr, Map<Key, String> custom) {
		this.username = username;
		this.password = password;
		this.host = host;
		this.port = port;
		this.database = database;
		this.connStr = connStr;
		this.custom = (custom == null || custom.isEmpty()) ? null : Collections.unmodifiableMap(new LinkedHashMap<>(custom));

		Set<String> names = new LinkedHashSet<>();
		boolean unnamed = false;
		unnamed |= collectProviders(username, names);
		unnamed |= collectProviders(password, names);
		unnamed |= collectProviders(host, names);
		unnamed |= collectProviders(port, names);
		unnamed |= collectProviders(database, names);
		unnamed |= collectProviders(connStr, names);
		if (this.custom != null) {
			for (String v: this.custom.values()) {
				unnamed |= collectProviders(v, names);
			}
		}
		this.providerNames = Collections.unmodifiableSet(names);
		this.hasUnnamedProvider = unnamed;
	}

	/**
	 * Inspects a raw datasource config struct (before {secret:...} resolution) and captures any
	 * fields containing {secret:...} placeholders after resolving non-secret env/system placeholders
	 * (LDEV-7172). Returns null when the datasource contains no {secret:...} references.
	 */
	public static DataSourceSecretRefs fromRawStruct(Config config, Struct rawDataSource) {
		if (rawDataSource == null) return null;

		String rawUser = extractSecretRef(config, rawDataSource.get(KeyConstants._username, null));
		String rawPass = extractSecretRef(config, rawDataSource.get(KeyConstants._password, null));
		String rawHost = extractSecretRef(config, rawDataSource.get(KeyConstants._host, null));
		String rawPort = extractSecretRef(config, rawDataSource.get(KeyConstants._port, null));
		String rawDb = extractSecretRef(config, rawDataSource.get(KeyConstants._database, null));

		String rawConnStr = null;
		for (String k: CONN_STR_KEYS) {
			Object v = rawDataSource.get(k, null);
			if (v != null && !StringUtil.isEmpty(Caster.toString(v, ""), true)) {
				rawConnStr = extractSecretRef(config, v);
				break;
			}
		}

		Map<Key, String> rawCustom = extractCustomSecretRefs(config, rawDataSource.get(KeyConstants._custom, null));

		if (rawUser == null && rawPass == null && rawHost == null && rawPort == null && rawDb == null && rawConnStr == null && rawCustom == null) {
			return null;
		}
		return new DataSourceSecretRefs(rawUser, rawPass, rawHost, rawPort, rawDb, rawConnStr, rawCustom);
	}

	private static String extractSecretRef(Config config, Object val) {
		if (!(val instanceof CharSequence)) return null;
		String s = val.toString();
		if (!ConfigUtil.hasSecretPlaceHolder(s)) return null;
		// LDEV-7172: resolve env/system placeholders once so secret keys like {secret:sm:${ENV}/key}
		// keep the concrete secret key without re-evaluating env vars later.
		String postEnv = ConfigUtil.replaceNonSecretPlaceHolders(config, s);
		return ConfigUtil.hasSecretPlaceHolder(postEnv) ? postEnv : null;
	}

	private static Map<Key, String> extractCustomSecretRefs(Config config, Object rawCustomObj) {
		if (rawCustomObj == null) return null;
		Map<Key, String> map = null;
		if (rawCustomObj instanceof Struct) {
			Iterator<Entry<Key, Object>> it = ((Struct) rawCustomObj).entryIterator();
			while (it.hasNext()) {
				Entry<Key, Object> e = it.next();
				String ref = extractSecretRef(config, e.getValue());
				if (ref != null) {
					if (map == null) map = new LinkedHashMap<>();
					map.put(e.getKey(), ref);
				}
			}
		}
		else if (rawCustomObj instanceof CharSequence) {
			String str = rawCustomObj.toString().trim();
			if (ConfigUtil.hasSecretPlaceHolder(str)) {
				try {
					String[] arr = ListUtil.toStringArray(ListUtil.listToArrayRemoveEmpty(str, '&'));
					for (String pair: arr) {
						String[] item = ListUtil.toStringArray(ListUtil.listToArrayRemoveEmpty(pair, '='));
						if (item.length == 2) {
							String k = URLDecoder.decode(item[0], true).trim();
							String v = URLDecoder.decode(item[1], true);
							String ref = extractSecretRef(config, v);
							if (ref != null) {
								if (map == null) map = new LinkedHashMap<>();
								map.put(KeyImpl.init(k), ref);
							}
						}
					}
				}
				catch (Exception e) {
					// ignore malformed custom query string; ConfigUtil.toStruct handles it the same way
				}
			}
		}
		return map;
	}

	private static boolean collectProviders(String ref, Set<String> names) {
		if (ref == null) return false;
		boolean unnamed = false;
		int idx = 0;
		while ((idx = ref.indexOf("{secret:", idx)) != -1) {
			int end = ref.indexOf('}', idx + 8);
			if (end == -1) break;
			String body = ref.substring(idx + 8, end);
			int colon = body.indexOf(':');
			if (colon == -1) {
				unnamed = true;
			}
			else {
				String prov = body.substring(0, colon).trim();
				if (prov.isEmpty()) unnamed = true;
				else names.add(prov);
			}
			idx = end + 1;
		}
		return unnamed;
	}

	public boolean hasConnectionStringSecrets(String connStrTemplate) {
		if (connStr != null || host != null || port != null || database != null || (custom != null && !custom.isEmpty())) {
			return true;
		}
		if (connStrTemplate != null) {
			if (username != null && StringUtil.indexOfIgnoreCase(connStrTemplate, "{username}") != -1) return true;
			if (password != null && StringUtil.indexOfIgnoreCase(connStrTemplate, "{password}") != -1) return true;
		}
		return false;
	}

	/**
	 * LDEV-7170 review: resolves username, password and connection string for one connection attempt. If
	 * the provider cannot deliver a secret, logs a WARN (without values) and uses the values of the last
	 * successful resolve (initially the values resolved when the config was loaded), so new connections
	 * keep working during a provider outage as long as those credentials are still valid.
	 */
	public Resolved resolve(Config config, String dsName, boolean useDsUser, String user, boolean useDsPass, String pass, ConnectionStringResolver connStrResolver) {
		String u = useDsUser ? user : null;
		String p = useDsPass ? pass : null;
		try {
			if (useDsUser) u = resolveUsername(config, user);
			if (useDsPass) p = resolvePassword(config, pass);
			String cs = connStrResolver.resolveConnectionString(config, u, p);
			Resolved r = new Resolved(u, p, cs);
			if (useDsUser && useDsPass) lastResolved = r;
			return r;
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			Resolved last = lastResolved;
			if (last == null) last = new Resolved(user, pass, connStrResolver.getConnectionStringTranslated());
			LogUtil.log(config, Log.LEVEL_WARN, "datasource", "secret-rotation",
					"failed to resolve secrets for datasource [" + dsName + "]: " + t.getClass().getSimpleName() + ", using the last successfully resolved values");
			return new Resolved(useDsUser ? last.username : u, useDsPass ? last.password : p,
					(useDsUser && useDsPass) ? last.connStr : connStrResolver.getConnectionStringTranslated());
		}
	}

	private volatile Resolved lastResolved;

	public Resolved getLastResolved() {
		return lastResolved;
	}

	/** Values resolved for one connection attempt. */
	public static final class Resolved implements Serializable {
		private static final long serialVersionUID = 1L;
		public final String username;
		public final String password;
		public final String connStr;

		Resolved(String username, String password, String connStr) {
			this.username = username;
			this.password = password;
			this.connStr = connStr;
		}
	}

	/** Resolves the translated connection string of a datasource with the given resolved credentials. */
	public interface ConnectionStringResolver {
		String resolveConnectionString(Config config, String resolvedUser, String resolvedPass);

		String getConnectionStringTranslated();
	}

	public String resolveUsername(Config config, String fallback) {
		return username != null ? ConfigUtil.replaceSecretPlaceHolders(config, username) : fallback;
	}

	public String resolvePassword(Config config, String fallback) {
		return password != null ? ConfigUtil.decrypt(ConfigUtil.replaceSecretPlaceHolders(config, password)) : fallback;
	}

	public String resolveHost(Config config, String fallback) {
		return host != null ? ConfigUtil.replaceSecretPlaceHolders(config, host) : fallback;
	}

	public int resolvePort(Config config, int fallback) {
		return port != null ? Caster.toIntValue(ConfigUtil.replaceSecretPlaceHolders(config, port), fallback) : fallback;
	}

	public String resolveDatabase(Config config, String fallback) {
		return database != null ? ConfigUtil.replaceSecretPlaceHolders(config, database) : fallback;
	}

	public String resolveConnStr(Config config, String fallback) {
		return connStr != null ? ConfigUtil.replaceSecretPlaceHolders(config, connStr) : fallback;
	}

	public Struct resolveCustom(Config config, Struct baseCustom) {
		if (custom == null || custom.isEmpty()) return baseCustom;
		Struct copy = baseCustom != null ? (Struct) baseCustom.clone() : new StructImpl(Struct.TYPE_LINKED);
		for (Entry<Key, String> e: custom.entrySet()) {
			copy.setEL(e.getKey(), ConfigUtil.replaceSecretPlaceHolders(config, e.getValue()));
		}
		return copy;
	}

	public Set<String> getProviderNames() {
		return providerNames;
	}

	public boolean hasUnnamedProvider() {
		return hasUnnamedProvider;
	}

	public long getRefreshThrottleMs() {
		return refreshThrottleMs;
	}

	public void setRefreshThrottleMs(long refreshThrottleMs) {
		this.refreshThrottleMs = Math.max(0L, refreshThrottleMs);
	}

	public void resetRefreshThrottle() {
		lastRefresh.set(0L);
	}

	/**
	 * Refreshes the secret provider(s) referenced by this datasource, throttled to at most once per
	 * {@code refreshThrottleMs} per datasource. Logs only datasource and provider names, never
	 * secret values.
	 *
	 * @return true if at least one provider was refreshed, false if throttled or no provider found
	 */
	public boolean refreshProviders(Config config, String dsName) {
		synchronized (refreshLock) {
			long prev = lastRefresh.get();
			if (prev > 0 && (System.currentTimeMillis() - prev) < refreshThrottleMs) {
				return false;
			}
			try {
				return doRefreshProviders(config, dsName);
			}
			finally {
				// measured from the end of the refresh, a failed refresh throttles as well so an outage does not hammer the provider
				lastRefresh.set(System.currentTimeMillis());
			}
		}
	}

	private boolean doRefreshProviders(Config config, String dsName) {
		if (!(config instanceof ConfigPro)) return false;
		Map<String, SecretProvider> allProviders = ((ConfigPro) config).getSecretProviders();
		if (allProviders == null || allProviders.isEmpty()) return false;

		boolean refreshedAny = false;
		if (hasUnnamedProvider) {
			for (Entry<String, SecretProvider> e: allProviders.entrySet()) {
				SecretProvider sp = e.getValue();
				if (sp == null) continue;
				refreshedAny |= refreshSingleProvider(config, dsName, e.getKey(), sp);
			}
		}
		else {
			for (String provName: providerNames) {
				SecretProvider sp = allProviders.get(provName.toLowerCase().trim());
				if (sp == null) {
					LogUtil.log(config, Log.LEVEL_WARN, "datasource", "secret-rotation",
							"secret provider [" + provName + "] not found for datasource [" + dsName + "]");
					continue;
				}
				refreshedAny |= refreshSingleProvider(config, dsName, provName, sp);
			}
		}
		return refreshedAny;
	}

	private static boolean refreshSingleProvider(Config config, String dsName, String provName, SecretProvider sp) {
		LogUtil.log(config, Log.LEVEL_INFO, "datasource", "secret-rotation",
				"refreshing secret provider [" + provName + "] for datasource [" + dsName + "] after authentication failure");
		try {
			sp.refresh();
			return true;
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
			LogUtil.log(config, Log.LEVEL_WARN, "datasource", "secret-rotation",
					"failed to refresh secret provider [" + provName + "] for datasource [" + dsName + "]: " + t.getClass().getSimpleName());
			return false;
		}
	}

	/**
	 * Detects JDBC authentication errors via SQLState class "28" (invalid authorization, including
	 * PostgreSQL 28P01 and standard 28000) plus vendor error codes where drivers may omit SQLState
	 * class 28 (MySQL/MariaDB 1045, MSSQL 18456, Oracle 1017).
	 */
	public static boolean isAuthenticationError(SQLException sqle) {
		if (sqle == null) return false;
		IdentityHashMap<Throwable, Boolean> visited = new IdentityHashMap<>();
		return checkAuthThrowable(sqle, visited, 0);
	}

	private static boolean checkAuthThrowable(Throwable t, IdentityHashMap<Throwable, Boolean> visited, int depth) {
		while (t != null && depth < 16 && visited.put(t, Boolean.TRUE) == null) {
			if (t instanceof SQLException) {
				SQLException se = (SQLException) t;
				String state = se.getSQLState();
				if (state != null && state.startsWith("28")) return true;
				int code = se.getErrorCode();
				if (code == 1045 || code == 18456 || code == 1017) return true;

				SQLException next = se.getNextException();
				if (next != null && checkAuthThrowable(next, visited, depth + 1)) return true;
			}
			t = t.getCause();
			depth++;
		}
		return false;
	}
}
