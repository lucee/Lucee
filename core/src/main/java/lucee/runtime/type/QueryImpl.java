/**
 *
 * Copyright (c) 2014, the Railo Company Ltd. All rights reserved.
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
 **/
package lucee.runtime.type;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInput;
import java.io.ObjectInputStream;
import java.io.ObjectOutput;
import java.io.Reader;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.net.URL;
import java.nio.charset.Charset;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.NClob;
import java.sql.PreparedStatement;
import java.sql.Ref;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.RowId;
import java.sql.SQLException;
import java.sql.SQLWarning;
import java.sql.SQLXML;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import lucee.commons.date.JREDateTimeUtil;
import lucee.commons.db.DBUtil;
import lucee.commons.io.IOUtil;
import lucee.commons.io.SystemUtil;
import lucee.commons.io.SystemUtil.TemplateLine;
import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.StringUtil;
import lucee.loader.engine.CFMLEngineFactory;
import lucee.runtime.PageContext;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigWebPro;
import lucee.runtime.config.NullSupportHelper;
import lucee.runtime.converter.ScriptConverter;
import lucee.runtime.db.DataSourceUtil;
import lucee.runtime.db.DatasourceConnection;
import lucee.runtime.db.DatasourceConnectionImpl;
import lucee.runtime.db.SQL;
import lucee.runtime.db.SQLCaster;
import lucee.runtime.db.SQLItem;
import lucee.runtime.dump.DumpData;
import lucee.runtime.dump.DumpProperties;
import lucee.runtime.engine.ThreadLocalPageContext;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.DatabaseException;
import lucee.runtime.exp.ExpressionException;
import lucee.runtime.exp.PageException;
import lucee.runtime.exp.PageRuntimeException;
import lucee.runtime.interpreter.CFMLExpressionInterpreter;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;
import lucee.runtime.op.Duplicator;
import lucee.runtime.op.ThreadLocalDuplication;
import lucee.runtime.op.date.DateCaster;
import lucee.runtime.query.caster.Cast;
import lucee.runtime.type.comparator.NumberSortRegisterComparator;
import lucee.runtime.type.comparator.SortRegister;
import lucee.runtime.type.comparator.SortRegisterComparator;
import lucee.runtime.type.dt.DateTime;
import lucee.runtime.type.dt.DateTimeImpl;
import lucee.runtime.type.dt.TimeSpan;
import lucee.runtime.type.it.CollectionIterator;
import lucee.runtime.type.it.EntryIterator;
import lucee.runtime.type.it.ForEachQueryIterator;
import lucee.runtime.type.it.KeyIterator;
import lucee.runtime.type.it.StringIterator;
import lucee.runtime.type.query.QueryArray;
import lucee.runtime.type.query.QueryResult;
import lucee.runtime.type.query.QueryStruct;
import lucee.runtime.type.sql.BlobImpl;
import lucee.runtime.type.sql.ClobImpl;
import lucee.runtime.type.util.ArrayUtil;
import lucee.runtime.type.util.CollectionUtil;
import lucee.runtime.type.util.KeyConstants;
import lucee.runtime.type.util.ListUtil;
import lucee.runtime.type.util.MemberUtil;
import lucee.runtime.type.util.QueryUtil;
import lucee.runtime.type.util.StructSupport;

/**
 * implementation of the query interface
 */
public final class QueryImpl implements Query, Objects, QueryResult {

	private static final long serialVersionUID = 1035795427320192551L; // do not chnage

	public static final Collection.Key GENERATED_KEYS = KeyConstants._GENERATED_KEYS;
	public static final Collection.Key GENERATEDKEYS = KeyConstants._GENERATEDKEYS;

	private static final int luceeQueryResultThreshold;

	private static boolean useMSSQLModern;

	private boolean populating;

	private QueryColumnImpl[] columns;
	private Collection.Key[] columnNames;
	private transient ResultSetMetaData metadata;
	private SQL sql;
	// single-threaded fast path: creator always uses currentRow field directly
	// non-creator threads use currRow map, allocated on first non-creator write
	private volatile int creatorPid; // set on first write via DCL, effectively final after that
	private int currentRow; // creator's row — 0 means "no position" (before first row)
	private volatile ConcurrentHashMap<Integer, Integer> currRow; // null until non-creator access
	private AtomicInteger recordcount = new AtomicInteger(0);
	private int columncount;
	private long exeTime = 0;
	private String cacheType = null;
	private String cacheId = null;
	private String name;
	private int updateCount;
	private QueryImpl generatedKeys;
	private TemplateLine templateLine;
	private String datasourceName;

	private Collection.Key indexName;
	private Map<Collection.Key, Integer> indexes;// = new

	// open-addressed h64 → column index map for O(1) column lookup
	// colMapHashes and colMapIndices are always the same length (power of 2)
	// mask is derived from hashes.length - 1, no separate field needed
	private long[] colMapHashes;
	private int[] colMapIndices;

	static {
		useMSSQLModern = Caster.toBooleanValue(SystemUtil.getSystemPropOrEnvVar("lucee.datasource.mssql.modern", null), false);
		luceeQueryResultThreshold = Caster.toIntValue(SystemUtil.getSystemPropOrEnvVar("lucee.query.result.threshold", null), 0);
	}

	@Override
	public String getTemplate() {
		return templateLine == null ? null : templateLine.template;
	}

	@Override
	public TemplateLine getTemplateLine() {
		return templateLine;
	}

	public String getDatasourceName() {
		return datasourceName;
	}

	public void setTemplateLine(TemplateLine templateLine) {
		this.templateLine = templateLine;
	}

	@Override
	public int executionTime() {
		return (int) exeTime;
	}

	/**
	 * create a QueryImpl from a SQL Resultset
	 *
	 * @param result SQL Resultset
	 * @param maxrow
	 * @param name
	 * @throws PageException
	 */
	public QueryImpl(ResultSet result, int maxrow, String name, TimeZone tz) throws PageException {
		this.name = name;
		// Stopwatch stopwatch=new Stopwatch();
		// stopwatch.start();
		long start = System.nanoTime();
		try {
			fillResult(null, this, null, null, null, result, maxrow, true, false, tz);
		}
		catch (SQLException e) {
			throw new DatabaseException(e, null);
		}
		catch (IOException e) {
			throw Caster.toPageException(e);
		}
		exeTime = System.nanoTime() - start;
	}

	/**
	 * Constructor of the class only for internal usage (cloning/deserialize)
	 */
	public QueryImpl() {}

	public QueryImpl(ResultSet result, String name, TimeZone tz) throws PageException {
		this.name = name;

		try {
			fillResult(null, this, null, null, null, result, -1, true, false, tz);
		}
		catch (SQLException e) {
			throw new DatabaseException(e, null);
		}
		catch (Exception e) {
			throw Caster.toPageException(e);
		}
	}

	/**
	 * constructor of the class, to generate a resultset from a sql query
	 *
	 * @param dc Connection to a database
	 * @param name
	 * @param sql sql to execute
	 * @param maxrow maxrow for the resultset
	 * @throws PageException
	 */
	public QueryImpl(PageContext pc, DatasourceConnection dc, SQL sql, int maxrow, int fetchsize, TimeSpan timeout, String name) throws PageException {
		this(pc, dc, sql, maxrow, fetchsize, timeout, name, null, false, true, null);
	}

	public QueryImpl(PageContext pc, DatasourceConnection dc, SQL sql, int maxrow, int fetchsize, TimeSpan timeout, String name, TemplateLine templateLine,
			boolean createUpdateData, boolean allowToCachePreperadeStatement, Collection.Key indexName) throws PageException {
		this.name = name;
		this.templateLine = templateLine;
		this.datasourceName = dc.getDatasource().getName();
		this.indexName = indexName;
		this.sql = sql;
		execute(pc, dc, sql, maxrow, fetchsize, timeout, createUpdateData, allowToCachePreperadeStatement, this, null, null);
	}

	public static QueryStruct toStruct(PageContext pc, DatasourceConnection dc, SQL sql, Collection.Key keyName, int maxrow, int fetchsize, TimeSpan timeout, String name,
			TemplateLine templateLine, boolean createUpdateData, boolean allowToCachePreperadeStatement) throws PageException {
		QueryStruct sct = new QueryStruct(name, sql, templateLine);
		sct.setDatasourceName(dc.getDatasource().getName());
		execute(pc, dc, sql, maxrow, fetchsize, timeout, createUpdateData, allowToCachePreperadeStatement, null, sct, keyName);
		return sct;
	}

	public static QueryArray toArray(PageContext pc, DatasourceConnection dc, SQL sql, int maxrow, int fetchsize, TimeSpan timeout, String name, TemplateLine templateLine,
			boolean createUpdateData, boolean allowToCachePreperadeStatement) throws PageException {
		QueryArray arr = new QueryArray(name, sql, templateLine);
		arr.setDatasourceName(dc.getDatasource().getName());
		execute(pc, dc, sql, maxrow, fetchsize, timeout, createUpdateData, allowToCachePreperadeStatement, null, arr, null);
		return arr;
	}

	private static void execute(PageContext pc, DatasourceConnection dc, SQL sql, int maxrow, int fetchsize, TimeSpan timeout, boolean createUpdateData,
			boolean allowToCachePreperadeStatement, QueryImpl qry, QueryResult qr, Collection.Key keyName) throws PageException {

		// MSSQL is handled separatly
		if (useMSSQLModern && DataSourceUtil.isMSSQLDriver(dc)) {
			executeMSSQL(pc, dc, sql, maxrow, fetchsize, timeout, createUpdateData, allowToCachePreperadeStatement, qry, qr, keyName);
			return;
		}

		TimeZone tz = ThreadLocalPageContext.getTimeZone(pc);

		// check if datasource support Generated Keys
		boolean createGeneratedKeys = createUpdateData;
		if (createUpdateData) {
			if (!dc.supportsGetGeneratedKeys()) createGeneratedKeys = false;
		}

		// check SQL Restrictions
		if (dc.getDatasource().hasSQLRestriction()) {
			QueryUtil.checkSQLRestriction(pc, dc, sql);
		}

		Statement stat = null;
		// Stopwatch stopwatch=new Stopwatch();
		long start = System.nanoTime();
		// stopwatch.start();
		boolean hasResult = false;
		// boolean closeStatement=true;
		try {
			SQLItem[] items = sql.getItems();
			if (items.length == 0) {
				stat = dc.getConnection().createStatement();
				setAttributes(stat, maxrow, fetchsize, timeout);
				// some driver do not support second argument
				// hasResult=createGeneratedKeys?stat.execute(sql.getSQLString(),Statement.RETURN_GENERATED_KEYS):stat.execute(sql.getSQLString());
				hasResult = QueryUtil.execute(pc, stat, createGeneratedKeys, sql);
			}
			else {
				// some driver do not support second argument
				PreparedStatement preStat = dc.getPreparedStatement(sql, createGeneratedKeys, allowToCachePreperadeStatement);
				// closeStatement=false;
				stat = preStat;
				setAttributes(preStat, maxrow, fetchsize, timeout);
				setItems(pc, ThreadLocalPageContext.getTimeZone(pc), preStat, items);
				hasResult = QueryUtil.execute(pc, preStat);
			}
			int uc;
			// ResultSet res;
			do {
				if (hasResult) {
					// res=stat.getResultSet();
					// if(fillResult(dc,res, maxrow, true,createGeneratedKeys,tz))break;
					if (fillResult(pc, qry, qr, keyName, dc, stat.getResultSet(), maxrow, true, createGeneratedKeys, tz)) break;
				}
				else if ((uc = setUpdateCount(qry != null ? qry : qr, stat)) != -1) {
					if (uc > 0 && createGeneratedKeys) setGeneratedKeys(qry, qr, dc, stat, tz);
				}
				else break;

				try {
					// hasResult=stat.getMoreResults(Statement.CLOSE_CURRENT_RESULT);
					hasResult = stat.getMoreResults();
				}
				catch (Throwable t) {
					ExceptionUtil.rethrowIfNecessary(t);
					break;
				}
			}
			while (true);
		}
		catch (SQLException e) {
			// LDEV-4213
			DatasourceConnectionImpl.markSuspect(dc, e);
			throw new DatabaseException(e, sql, dc);
		}
		catch (Throwable e) {
			ExceptionUtil.rethrowIfNecessary(e);
			throw Caster.toPageException(e);
		}
		finally {
			// if(closeStatement)
			DBUtil.closeEL(stat);
		}
		if (qry != null) {
			qry.exeTime = System.nanoTime() - start;

			if (qry.columncount == 0) {
				if (qry.columnNames == null) qry.columnNames = new Collection.Key[0];
				if (qry.columns == null) qry.columns = new QueryColumnImpl[0];
			}
			if (luceeQueryResultThreshold > 0 && qry.getRecordcount() > luceeQueryResultThreshold) {
				Log log = ThreadLocalPageContext.getLog(pc, "datasource");
				if (LogUtil.doesWarn(log)) {
					logThresholdReached(log, qry.exeTime, qry.getRecordcount(), qry.getColumncount(), qry.sql);
				}
			}
		}
		else {
			qr.setExecutionTime(System.nanoTime() - start);
			if (luceeQueryResultThreshold > 0 && qr.getRecordcount() > luceeQueryResultThreshold) {
				Log log = ThreadLocalPageContext.getLog(pc, "datasource");
				if (LogUtil.doesWarn(log)) {
					logThresholdReached(log, qr.getExecutionTime(), qr.getRecordcount(), qr.getColumncount(), qr.getSql());
				}
			}
		}

	}

	private static void logThresholdReached(Log log, long exeTime, int recordcount, int columncount, SQL sql) {
		log.log(Log.LEVEL_WARN, "query", "Large query result detected: execution-time:" + Caster.toString(exeTime / 1000000d) + "ms, rows=" + recordcount + ", columns="
				+ columncount + ", threshold=" + luceeQueryResultThreshold + ", query=" + sql + ", tagcontext=" + ExceptionUtil.getTagContextLine(new Throwable()));
	}

	private static void executeMSSQL(PageContext pc, DatasourceConnection dc, SQL sql, int maxrow, int fetchsize, TimeSpan timeout, boolean createUpdateData,
			boolean allowToCachePreperadeStatement, QueryImpl qry, QueryResult qr, Collection.Key keyName) throws PageException {

		TimeZone tz = ThreadLocalPageContext.getTimeZone(pc);

		// check if datasource support Generated Keys
		boolean createGeneratedKeys = createUpdateData;
		if (createUpdateData) {
			if (!dc.supportsGetGeneratedKeys()) createGeneratedKeys = false;
		}

		// check SQL Restrictions
		if (dc.getDatasource().hasSQLRestriction()) {
			QueryUtil.checkSQLRestriction(pc, dc, sql);
		}

		Statement stat = null;
		// Stopwatch stopwatch=new Stopwatch();
		long start = System.nanoTime();
		// stopwatch.start();
		boolean hasResult = false;
		boolean hasPossibleGeneratedKeys = false;
		// boolean closeStatement=true;
		try {
			SQLItem[] items = sql.getItems();
			if (items.length == 0) {
				stat = dc.getConnection().createStatement();
				setAttributes(stat, maxrow, fetchsize, timeout);
				// some driver do not support second argument
				// hasResult=createGeneratedKeys?stat.execute(sql.getSQLString(),Statement.RETURN_GENERATED_KEYS):stat.execute(sql.getSQLString());
				hasResult = QueryUtil.execute(pc, stat, createGeneratedKeys, sql);
			}
			else {
				// some driver do not support second argument
				PreparedStatement preStat = dc.getPreparedStatement(sql, createGeneratedKeys, allowToCachePreperadeStatement);
				// closeStatement=false;
				stat = preStat;
				setAttributes(preStat, maxrow, fetchsize, timeout);
				setItems(pc, ThreadLocalPageContext.getTimeZone(pc), preStat, items);
				hasResult = QueryUtil.execute(pc, preStat);
			}
			int uc;
			do {

				if (hasResult) {

					if (fillResult(pc, qry, qr, keyName, dc, stat.getResultSet(), maxrow, true, createGeneratedKeys, tz)) {
						/*
						 * When using the MSSQL driver, we need to iterate through ALL results because: 1. Deferred
						 * exceptions (like RAISERROR) only surface when calling getMoreResults() 2. There may be additional
						 * result sets that need processing
						 *
						 * We only capture the first result set but must consume all results to detect errors.
						 */
						while (stat.getMoreResults() || stat.getUpdateCount() != -1) {
							// continue until no more results (getMoreResults=false AND getUpdateCount=-1)
						}
						break;
					}
				}
				else if ((uc = setUpdateCount(qry != null ? qry : qr, stat)) != -1) {
					if (uc > 0) {
						// since we had some updates, we need to flag that the generated keys need to be checked
						hasPossibleGeneratedKeys = true;
					}
				}
				else break;

				// try {
				// hasResult=stat.getMoreResults(Statement.CLOSE_CURRENT_RESULT);
				hasResult = stat.getMoreResults();
				// }
				// catch (SQLException e) {
				/*
				 * The JTDS driver (and possibly other drivers) throw exceptions as soon as the query is executed,
				 * however the MSSQL driver will delay throwing the execution until you try to request the
				 * recordset.
				 *
				 * So we need to check if a SQLException is being thrown and if so, we need to rethrow it.
				 *
				 */
				// if (DataSourceUtil.isMSSQLDriver(dc)) {
				// throw e;
				// }
				// break;
				// }
			}
			while (true);
		}
		catch (SQLException e) {
			// LDEV-4213
			DatasourceConnectionImpl.markSuspect(dc, e);
			throw new DatabaseException(e, sql, dc);
		}
		catch (Throwable e) {
			ExceptionUtil.rethrowIfNecessary(e);
			throw Caster.toPageException(e);
		}
		finally {
			// we need to look for any possible generated keys from the query
			if (createGeneratedKeys && hasPossibleGeneratedKeys) {
				/*
				 * The MSSQL driver recommends always checking for generated keys after all recordsets have been
				 * parsed. This will prevent the Statement.getGeneratedKeys() from advancing the recordset.
				 *
				 * See the following link for more information:
				 * https://social.technet.microsoft.com/Forums/ie/en-US/a91f8aa2-6ec0-447d-8b95-9e99e1da56fb/the-
				 * statement-must-be-executed-before-any-results-can-be-obtained-error-with-jdbc-20?forum=
				 * sqldataaccess
				 */
				setGeneratedKeys(qry, qr, dc, stat, tz);
			}
			// if(closeStatement)
			DBUtil.closeEL(stat);
		}
		if (qry != null) {
			qry.exeTime = System.nanoTime() - start;

			if (qry.columncount == 0) {
				if (qry.columnNames == null) qry.columnNames = new Collection.Key[0];
				if (qry.columns == null) qry.columns = new QueryColumnImpl[0];
			}
		}
		else {
			qr.setExecutionTime(System.nanoTime() - start);
		}

	}

	private static int setUpdateCount(QueryResult qr, Statement stat) {
		try {
			int uc = stat.getUpdateCount();
			if (uc > -1) {
				qr.setUpdateCount(qr.getUpdateCount() + uc);
				return uc;
			}
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
		}
		return -1;
	}

	private static void setGeneratedKeys(QueryImpl qry, QueryResult qr, DatasourceConnection dc, Statement stat, TimeZone tz) {
		try {
			setGeneratedKeys(qry, qr, dc, stat.getGeneratedKeys(), tz);
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
		}
	}

	private static void setGeneratedKeys(QueryImpl qry, QueryResult qr, DatasourceConnection dc, ResultSet rs, TimeZone tz) throws PageException {
		QueryImpl keys = toGeneratedKeys(dc, rs, tz);
		if (keys == null) return;
		if (qry != null) qry.generatedKeys = keys;
		// LDEV-4425 returntype array / struct
		else if (qr instanceof QueryArray) ((QueryArray) qr).setGeneratedKeys(keys);
		else if (qr instanceof QueryStruct) ((QueryStruct) qr).setGeneratedKeys(keys);
	}

	private static QueryImpl toGeneratedKeys(DatasourceConnection dc, ResultSet rs, TimeZone tz) throws PageException {
		if (DataSourceUtil.isMSSQL(dc)) {
			QueryImpl results = new QueryImpl(rs, "", tz);
			int columnCount = results.getColumnCount();
			// ACF compatibility action
			if (columnCount == 1) {
				results.renameEL(GENERATED_KEYS, KeyConstants._IDENTITYCOL);
				results.renameEL(GENERATEDKEYS, KeyConstants._IDENTITYCOL);
				results.renameEL(KeyConstants._ID, KeyConstants._IDENTITYCOL);
			}
			/*
			 * The SQL Server driver can end up advancing to a new recordset that is not part of the resultset
			 * for a INSERT/UPDATE operation. So if we do not find the identity column or we have more than once
			 * column, we should just ignore the results.
			 */
			if (DataSourceUtil.isMSSQLDriver(dc) && ((columnCount > 1) || results.getIndexFromKey(KeyConstants._IDENTITYCOL) == -1)) {
				return null;
			}
			return results;
		}
		return new QueryImpl(rs, "", tz);
	}

	private static void setItems(PageContext pc, TimeZone tz, PreparedStatement preStat, SQLItem[] items) throws DatabaseException, PageException, SQLException {
		for (int i = 0; i < items.length; i++) {
			SQLCaster.setValue(pc, tz, preStat, i + 1, items[i]);
		}
	}

	@Override
	public int getUpdateCount() {
		return updateCount;
	}

	@Override
	public void setUpdateCount(int updateCount) {
		this.updateCount = updateCount;
	}

	@Override
	public Query getGeneratedKeys() {
		return generatedKeys;
	}

	private static void setAttributes(Statement stat, int maxrow, int fetchsize, TimeSpan timeout) throws SQLException {
		if (maxrow > -1) stat.setMaxRows(maxrow);
		if (fetchsize > 0) stat.setFetchSize(fetchsize);
		int to = getSeconds(timeout);
		if (to > 0) DataSourceUtil.setQueryTimeoutSilent(stat, to);
	}

	public static int getSeconds(TimeSpan timeout) {
		if (timeout == null) return 0;
		if (timeout.getSeconds() > 0) return Caster.toIntValue(timeout.getSeconds());
		if (timeout.getMillis() > 0) return 1;
		return 0;
	}

	private static boolean fillResult(PageContext pcMayNull, QueryImpl qry, QueryResult qr, Collection.Key keyName, DatasourceConnection dc, ResultSet result, int maxrow,
			boolean closeResult, boolean createGeneratedKeys, TimeZone tz) throws SQLException, IOException, PageException {
		if (result == null) return false;

		int recordcount = 0, columncount = 0;
		Collection.Key[] columnNames = null;
		QueryColumnImpl[] columns = null;
		ResultSetMetaData meta = null;

		try {
			meta = result.getMetaData();
			columncount = meta.getColumnCount();

			// set header arrays
			Collection.Key[] tmpColumnNames = new Collection.Key[columncount];
			int count = 0;
			Collection.Key key;
			String columnName;
			for (int i = 0; i < columncount; i++) {
				columnName = QueryUtil.getColumnName(meta, i + 1);
				if (StringUtil.isEmpty(columnName)) columnName = "column_" + i;
				key = KeyImpl.init(columnName);
				int index = getIndexFrom(tmpColumnNames, key, 0, i);
				if (index == -1) {
					tmpColumnNames[i] = key;
					count++;
				}
			}

			columncount = count;
			columnNames = new Collection.Key[columncount];
			if (qry != null) columns = new QueryColumnImpl[columncount];
			Cast[] casts = new Cast[columncount];

			// get all used ints
			int[] usedColumns = new int[columncount];
			count = 0;
			for (int i = 0; i < tmpColumnNames.length; i++) {
				if (tmpColumnNames[i] != null) {
					usedColumns[count++] = i;
				}
			}

			// set used column names
			int type;
			for (int i = 0; i < usedColumns.length; i++) {
				columnNames[i] = tmpColumnNames[usedColumns[i]];
				type = meta.getColumnType(usedColumns[i] + 1);
				if (qry != null) columns[i] = new QueryColumnImpl(qry, columnNames[i], type);
				casts[i] = QueryUtil.toCast(result, type);
			}

			if (createGeneratedKeys && columncount == 1 && columnNames[0].equals(GENERATED_KEYS) && dc != null && DataSourceUtil.isMSSQLDriver(dc)) {
				columncount = 0;
				columnNames = null;
				if (qry != null) columns = null;
				setGeneratedKeys(qry, qr, dc, result, tz);
				return false;
			}

			// fill QUERY
			if (qry != null) {
				qry.populating = true;
				int index = -1;
				if (qry.indexName != null) {
					qry.indexes = new ConcurrentHashMap<Collection.Key, Integer>();
					for (int i = 0; i < columnNames.length; i++) {
						if (columnNames[i].equalsIgnoreCase(qry.indexName)) {
							index = i;
							break;
						}
					}
				}
				// Get Calendar once for reuse across all rows - avoids repeated ThreadLocal lookups
				if (tz == null) tz = ThreadLocalPageContext.getTimeZone(pcMayNull);
				Calendar cal = JREDateTimeUtil.getThreadCalendar(tz);
				if (index != -1) {
					Object o;
					while (result.next()) {
						if (maxrow > -1 && recordcount >= maxrow) {
							break;
						}
						for (int i = 0; i < usedColumns.length; i++) {
							o = casts[i].toCFType(tz, result, usedColumns[i] + 1, cal);
							if (index == i) {
								qry.indexes.put(Caster.toKey(o), recordcount + 1);
							}
							columns[i].add(o);
						}
						++recordcount;
					}
				}
				else {
					while (result.next()) {
						if (maxrow > -1 && recordcount >= maxrow) {
							break;
						}
						for (int i = 0; i < usedColumns.length; i++) {
							columns[i].add(casts[i].toCFType(tz, result, usedColumns[i] + 1, cal));
						}
						++recordcount;
					}
				}
			}
			// fill QueryResult
			else {
				Struct sct;
				QueryArray qa = qr instanceof QueryArray ? (QueryArray) qr : null;
				QueryStruct qs = qa == null ? (QueryStruct) qr : null;
				Object k;
				boolean full = NullSupportHelper.full();
				// Get Calendar once for reuse across all rows - avoids repeated ThreadLocal lookups
				if (tz == null) tz = ThreadLocalPageContext.getTimeZone(pcMayNull);
				Calendar cal = JREDateTimeUtil.getThreadCalendar(tz);
				while (result.next()) {
					if (maxrow > -1 && recordcount >= maxrow) {
						break;
					}
					sct = new StructImpl(Struct.TYPE_LINKED, StructImpl.optimalCapacity(usedColumns.length, 2));
					Object val;

					for (int i = 0; i < usedColumns.length; i++) {
						val = casts[i].toCFType(tz, result, usedColumns[i] + 1, cal);
						if (val == null && !full) val = "";
						sct.set(columnNames[i], val);
					}
					if (qa != null) qa.appendEL(sct);
					else {
						// QueryStruct
						if (keyName == null) {
							// single record struct
							if (recordcount > 0) {
								throw new ApplicationException("Attribute [keyColumn] is required when return type is set to Struct and more than one record is returned");
							}

							qs.setSingleRecord(true);
							for (Collection.Key tmp: columnNames) {
								qs.set(tmp, sct.get(tmp));
							}
						}
						else {
							// struct of structs with keyName column as key
							k = sct.get(keyName, CollectionUtil.NULL);
							if (k == CollectionUtil.NULL) {
								Struct keys = new StructImpl();
								for (Collection.Key tmp: columnNames) {
									keys.set(tmp, "");
								}
								throw StructSupport.invalidKey(null, keys, keyName, "resultset");
							}
							if (k == null) k = "";
							qs.set(KeyImpl.toKey(k), sct);
						}
					}

					++recordcount;
				}
			}
		}
		finally {

			if (qry != null) {
				qry.populating = false;
				qry.columncount = columncount;
				qry.recordcount.set(recordcount);
				qry.columnNames = columnNames;
				qry.columns = columns;
				qry.metadata = meta;
			}
			else {
				qr.setColumnNames(columnNames);
			}
			if (closeResult) IOUtil.close(result);
		}
		return true;
	}

	private Object toBytes(Blob blob) throws IOException, SQLException {
		return IOUtil.toBytes((blob).getBinaryStream());
	}

	private static Object toString(Clob clob) throws IOException, SQLException {
		return IOUtil.toString(clob.getCharacterStream());
	}

	private static int getIndexFrom(Collection.Key[] tmpColumnNames, Collection.Key key, int from, int to) {
		for (int i = from; i < to; i++) {
			if (tmpColumnNames[i] != null && tmpColumnNames[i].equalsIgnoreCase(key)) return i;
		}
		return -1;
	}

	/**
	 * constructor of the class, to generate an empty resultset (no database execution)
	 *
	 * @param strColumns columns for the resultset
	 * @param rowNumber count of rows to generate (empty fields)
	 * @param name
	 * @deprecated use instead
	 *             <code>QueryImpl(Collection.Key[] columnKeys, int rowNumber,String name)</code>
	 */
	@Deprecated
	public QueryImpl(String[] strColumns, int rowNumber, String name) {
		this.name = name;
		columncount = strColumns.length;
		recordcount.set(rowNumber);
		columnNames = new Collection.Key[columncount];
		columns = new QueryColumnImpl[columncount];
		for (int i = 0; i < strColumns.length; i++) {
			columnNames[i] = KeyImpl.init(strColumns[i].trim());
			columns[i] = new QueryColumnImpl(this, columnNames[i], Types.OTHER, getRecordcount());
		}
	}

	/**
	 * constructor of the class, to generate an empty resultset (no database execution)
	 *
	 * @param columnKeys
	 * @param rowNumber count of rows to generate (empty fields)
	 * @param name
	 * @throws DatabaseException
	 */
	public QueryImpl(Collection.Key[] columnKeys, int rowNumber, String name) throws DatabaseException {
		this(columnKeys, rowNumber, name, null);
	}

	public QueryImpl(Collection.Key[] columnKeys, int rowNumber, String name, SQL sql) throws DatabaseException {
		this.name = name;
		columncount = columnKeys.length;
		recordcount.set(rowNumber);
		columnNames = new Collection.Key[columncount];
		columns = new QueryColumnImpl[columncount];
		for (int i = 0; i < columnKeys.length; i++) {
			columnNames[i] = columnKeys[i];
			columns[i] = new QueryColumnImpl(this, columnNames[i], Types.OTHER, getRecordcount());
		}
		validateColumnNames(columnNames);
		this.sql = sql;
	}

	/**
	 * creates a new query with the same columns (name and type) as the given query and the given number
	 * of empty rows. Functions that build a new query out of an existing one (queryFilter, queryMap,
	 * querySlice, queryReverse) use it, so the copied values keep the type of their column and are not
	 * interpreted again (a varchar "0003" stays "0003" and does not become the number 3).
	 *
	 * @param template query to take the columns from
	 * @param rowNumber count of rows to generate (empty fields)
	 * @param name
	 * @throws DatabaseException
	 */
	public static QueryImpl newInstanceWithSameColumns(Query template, int rowNumber, String name) throws DatabaseException {
		Collection.Key[] names = template.getColumnNames();
		QueryImpl qry = new QueryImpl(names, rowNumber, name);
		QueryColumn col;
		for (int i = 0; i < names.length; i++) {
			col = template.getColumn(names[i], null);
			if (col instanceof QueryColumnImpl) {
				// take the type as it is, an untyped column stays untyped (no type detection is triggered)
				qry.columns[i].type = ((QueryColumnImpl) col).type;
				qry.columns[i].typeChecked = ((QueryColumnImpl) col).typeChecked;
			}
			else if (col != null) {
				qry.columns[i].type = col.getType();
				qry.columns[i].typeChecked = (qry.columns[i].type != Types.OTHER);
			}
		}
		return qry;
	}

	/**
	 * constructor of the class, to generate an empty resultset (no database execution)
	 *
	 * @param strColumns columns for the resultset
	 * @param strTypes array of the types
	 * @param rowNumber count of rows to generate (empty fields)
	 * @param name
	 * @throws DatabaseException
	 */
	public QueryImpl(String[] strColumns, String[] strTypes, int rowNumber, String name) throws DatabaseException {
		this.name = name;
		columncount = strColumns.length;
		if (strTypes.length != columncount) throw new DatabaseException("columns and types has not the same count", null, null, null);
		recordcount.set(rowNumber);
		columnNames = new Collection.Key[columncount];
		columns = new QueryColumnImpl[columncount];
		for (int i = 0; i < strColumns.length; i++) {
			columnNames[i] = KeyImpl.init(strColumns[i].trim());
			columns[i] = new QueryColumnImpl(this, columnNames[i], SQLCaster.toSQLType(strTypes[i]), getRecordcount());
		}
	}

	/**
	 * constructor of the class, to generate an empty resultset (no database execution)
	 *
	 * @param columnNames columns for the resultset
	 * @param strTypes array of the types
	 * @param rowNumber count of rows to generate (empty fields)
	 * @param name
	 * @throws DatabaseException
	 */
	public QueryImpl(Collection.Key[] columnNames, String[] strTypes, int rowNumber, String name) throws DatabaseException {
		this.name = name;
		this.columnNames = columnNames;
		columncount = columnNames.length;
		if (strTypes.length != columncount) throw new DatabaseException("columns and types has not the same count", null, null, null);
		recordcount.set(rowNumber);
		columns = new QueryColumnImpl[columncount];
		for (int i = 0; i < columnNames.length; i++) {
			columns[i] = new QueryColumnImpl(this, columnNames[i], SQLCaster.toSQLType(strTypes[i]), getRecordcount());
		}
		validateColumnNames(columnNames);
	}

	/**
	 * constructor of the class, to generate an empty resultset (no database execution)
	 *
	 * @param arrColumns columns for the resultset
	 * @param rowNumber count of rows to generate (empty fields)
	 * @param name
	 * @throws PageException
	 */
	public QueryImpl(Array arrColumns, int rowNumber, String name) throws PageException {
		this.name = name;
		columncount = arrColumns.size();
		recordcount.set(rowNumber);
		columnNames = new Collection.Key[columncount];
		columns = new QueryColumnImpl[columncount];
		for (int i = 0; i < columncount; i++) {
			columnNames[i] = KeyImpl.init(Caster.toString(arrColumns.get(i + 1, "")).trim());
			columns[i] = new QueryColumnImpl(this, columnNames[i], Types.OTHER, getRecordcount());
		}
		validateColumnNames(columnNames);
	}

	/**
	 * constructor of the class, to generate an empty resultset (no database execution)
	 *
	 * @param arrColumns columns for the resultset
	 * @param arrTypes type of the columns
	 * @param rowNumber count of rows to generate (empty fields)
	 * @param name
	 * @throws PageException
	 */
	public QueryImpl(Array arrColumns, Array arrTypes, int rowNumber, String name) throws PageException {
		this.name = name;
		columncount = arrColumns.size();
		if (arrTypes.size() != columncount) throw new DatabaseException("columns and types has not the same count", null, null, null);
		recordcount.set(rowNumber);
		columnNames = new Collection.Key[columncount];
		columns = new QueryColumnImpl[columncount];
		for (int i = 0; i < columncount; i++) {
			columnNames[i] = KeyImpl.init(arrColumns.get(i + 1, "").toString().trim());
			columns[i] = new QueryColumnImpl(this, columnNames[i], SQLCaster.toSQLType(Caster.toString(arrTypes.get(i + 1, ""))), getRecordcount());
		}
		validateColumnNames(columnNames);
	}

	private static void validateColumnNames(Key[] columnNames) throws DatabaseException {
		Set<String> testMap = new HashSet<String>();
		for (int i = 0; i < columnNames.length; i++) {

			// Only allow column names that are valid variable name
			// if(!Decision.isSimpleVariableName(columnNames[i]))
			// throw new DatabaseException("invalid column name ["+columnNames[i]+"] for query",
			// "column names
			// must start with a letter and can be followed by
			// letters numbers and underscores [_]. RegExp:[a-zA-Z][a-zA-Z0-9_]*",null,null,null);

			if (testMap.contains(columnNames[i].getUpperString()))
				throw new DatabaseException("invalid parameter for query, ambiguous/duplicate column name [" + columnNames[i] + "]",
						"columnNames: [" + ListUtil.arrayToListTrim(_toStringKeys(columnNames), ",") + "]", null, null);
			testMap.add(columnNames[i].getUpperString());
		}
	}

	private static String[] _toStringKeys(Collection.Key[] columnNames) {
		String[] strColumnNames = new String[columnNames.length];
		for (int i = 0; i < strColumnNames.length; i++) {
			strColumnNames[i] = columnNames[i].getString();
		}
		return strColumnNames;
	}

	/*
	 * public QueryImpl(Collection.Key[] columnNames, QueryColumn[] columns, String name,long exeTime,
	 * boolean isCached,SQL sql) throws DatabaseException { this.columnNames=columnNames;
	 * this.columns=columns; this.exeTime=exeTime; this.isCached=isCached; this.name=name;
	 * this.columncount=columnNames.length; this.recordcount=columns.length==0?0:columns[0].size();
	 * this.sql=sql;
	 *
	 * }
	 */

	public QueryImpl(Collection.Key[] columnNames, Array[] arrColumns, String name) throws DatabaseException {
		this.name = name;

		if (columnNames.length != arrColumns.length) throw new DatabaseException("invalid parameter for query, not the same count from names and columns",
				"names:" + columnNames.length + ";columns:" + arrColumns.length, null, null);
		int len = 0;
		columns = new QueryColumnImpl[arrColumns.length];
		if (arrColumns.length > 0) {
			// test columns
			len = arrColumns[0].size();
			for (int i = 0; i < arrColumns.length; i++) {
				if (arrColumns[i].size() != len) throw new DatabaseException("invalid parameter for query, all columns must have the same size",
						"column[1]:" + len + "<>column[" + (i + 1) + "]:" + arrColumns[i].size(), null, null);
				// columns[i]=new QueryColumnTypeFlex(arrColumns[i]);
				columns[i] = new QueryColumnImpl(this, columnNames[i], arrColumns[i], Types.OTHER);
			}
			// test keys
			validateColumnNames(columnNames);
		}

		columncount = columns.length;
		recordcount.set(len);
		this.columnNames = columnNames;
	}

	/**
	 * constructor of the class
	 *
	 * @param strColumnList
	 * @param data
	 * @param name
	 * @throws DatabaseException
	 */
	public QueryImpl(String[] strColumnList, Object[][] data, String name) throws DatabaseException {

		this(toCollKeyArr(strColumnList), data.length, name);

		for (int iRow = 0; iRow < data.length; iRow++) {
			Object[] row = data[iRow];
			for (int iCol = 0; iCol < row.length; iCol++) {
				// print.ln(columnList[iCol]+":"+iRow+"="+row[iCol]);
				setAtEL(columnNames[iCol], iRow + 1, row[iCol]);
			}
		}
	}

	private static Collection.Key[] toCollKeyArr(String[] strColumnList) {
		Collection.Key[] columnList = new Collection.Key[strColumnList.length];
		for (int i = 0; i < columnList.length; i++) {
			columnList[i] = KeyImpl.init(strColumnList[i].trim());
		}
		return columnList;
	}

	@Override
	public int size() {
		return columncount;
	}

	@Override
	public Collection.Key[] keys() {
		return columnNames;
	}

	@Override
	public Object removeEL(Collection.Key key) {
		return setEL(key, null);
	}

	@Override
	public Object remove(Collection.Key key) throws PageException {
		return set(key, null);
	}

	@Override
	public Object remove(Collection.Key key, Object defaultValue) {
		try {
			return set(key, null);
		}
		catch (PageException e) {
			return defaultValue;
		}
	}

	@Override
	public void clear() {
		for (int i = 0; i < columns.length; i++) {
			columns[i].clear();
		}
		recordcount.set(0);
	}

	@Override
	public Object get(String key, Object defaultValue) {
		return getAt(key, getDefaultRow(ThreadLocalPageContext.getId()), defaultValue);
	}

	// private static int pidc=0;
	private PageContext getPCX() {
		PageContext pc = ThreadLocalPageContext.get();
		if (pc == null) {
			pc = CFMLEngineFactory.getInstance().getThreadPageContext();
			if (pc == null) throw new RuntimeException("cannot get pid for current thread");
		}
		return pc;
	}

	private int getCurrentRow(int pid) {
		if (currRow == null) return currentRow;
		if (pid == creatorPid) return currentRow;
		return currRow.getOrDefault(pid, 0);
	}

	private int getDefaultRow(int pid) {
		int row = getCurrentRow(pid);
		return row == 0 ? 1 : row;
	}

	private void setCurrentRow(PageContext pc, int row) {
		setCurrentRow(pc.getId(), row);
	}

	private void setCurrentRow(int pid, int row) {
		if (creatorPid == 0) {
			synchronized (this) {
				if (creatorPid == 0) creatorPid = pid;
			}
		}
		if (pid == creatorPid) {
			currentRow = row;
			return;
		}
		// non-creator — use map (DCL ensures exactly one map, local var keeps put() on it)
		ConcurrentHashMap<Integer, Integer> map = currRow;
		if (map == null) {
			synchronized (this) {
				map = currRow;
				if (map == null) {
					map = new ConcurrentHashMap<>();
					currRow = map;
				}
			}
		}
		map.put(pid, row);
	}

	@Override
	public Object get(Collection.Key key, Object defaultValue) {
		return getAt(key, getDefaultRow(ThreadLocalPageContext.getId()), defaultValue);
	}

	@Override
	public Object get(String key) throws PageException {
		return getAt(key, getDefaultRow(ThreadLocalPageContext.getId()));
	}

	@Override
	public Object get(Collection.Key key) throws PageException {
		return getAt(key, getDefaultRow(ThreadLocalPageContext.getId()));
	}

	private boolean getKeyCase(PageContext pc) {
		pc = ThreadLocalPageContext.get(pc);
		return pc != null && !((ConfigWebPro) pc.getConfig()).preserveCase();
	}

	@Override
	public Object getAt(String key, int row, Object defaultValue) {
		return getAt(KeyImpl.init(key), row, defaultValue);
	}

	@Override
	public final Object getAt(Collection.Key key, int row, Object defaultValue) {
		return getAt(null, key, row, defaultValue);
	}

	public final Object getAt(PageContext pc, Collection.Key key, int row, Object defaultValue) {
		int index = getIndexFromKey(key);
		if (index != -1) {
			// we only return default value if row exists
			// LDEV-1201
			if (row > 0 && row <= getRecordcount()) {
				Object val = columns[index].get(row, CollectionUtil.NULL);
				if (val != CollectionUtil.NULL) return val;
				return NullSupportHelper.full(pc) ? null : "";
			}
			else return defaultValue;
			// */
			// return columns[index].get(row,defaultValue);
		}
		if (key.length() >= 10) {
			if (key.equals(KeyConstants._RECORDCOUNT)) return Double.valueOf(getRecordcount());
			if (key.equals(KeyConstants._CURRENTROW)) return Double.valueOf(row);
			if (key.equals(KeyConstants._COLUMNLIST)) return getColumnlist(getKeyCase(ThreadLocalPageContext.get(pc)));
		}
		return defaultValue;
	}

	@Override
	public Object getAt(String key, int row) throws PageException {
		return getAt(KeyImpl.init(key), row);
	}

	@Override
	public Object getAt(Collection.Key key, int row) throws PageException {
		return getAt(null, key, row);
	}

	public Object getAt(PageContext pc, Collection.Key key, int row) throws PageException {
		int index = getIndexFromKey(key);
		if (index != -1) {
			Object val = columns[index].get(row, CollectionUtil.NULL);
			if (val != CollectionUtil.NULL) return val;
			return NullSupportHelper.full(pc) ? null : "";
		}
		if (key.length() >= 10) {
			if (key.equals(KeyConstants._RECORDCOUNT)) return Double.valueOf(getRecordcount());
			if (key.equals(KeyConstants._CURRENTROW)) return Double.valueOf(row);
			if (key.equals(KeyConstants._COLUMNLIST)) return getColumnlist(getKeyCase(ThreadLocalPageContext.get(pc)));
		}
		throw new DatabaseException("Column [" + key + "] not found in query", "available columns are [" + getColumnlist(getKeyCase(ThreadLocalPageContext.get(pc)), ", ") + "]",
				sql, null);
	}

	@Override
	public int removeRow(int row) throws PageException {
		// disconnectCache();
		synchronized (this) {
			for (int i = 0; i < columns.length; i++) {
				columns[i].removeRow(row);
			}
			return recordcount.decrementAndGet();
		}
	}

	@Override
	public int removeRowEL(int row) {
		// disconnectCache();

		try {
			return removeRow(row);
		}
		catch (PageException e) {
			return getRecordcount();
		}
	}

	@Override
	public QueryColumn removeColumn(String key) throws DatabaseException {
		return removeColumn(KeyImpl.init(key));
	}

	@Override
	public QueryColumn removeColumn(Collection.Key key) throws DatabaseException {
		// disconnectCache();

		QueryColumn removed = removeColumnEL(key);
		if (removed == null) {
			if (key.equals(KeyConstants._RECORDCOUNT) || key.equals(KeyConstants._CURRENTROW) || key.equals(KeyConstants._COLUMNLIST))
				throw new DatabaseException("Cannot remove [" + key + "], it is not a column",
						"available columns are [" + getColumnlist(getKeyCase(ThreadLocalPageContext.get()), ", ") + "]", null, null);
			throw new DatabaseException("Cannot remove column [" + key + "], it doesn't exist",
					"available columns are [" + getColumnlist(getKeyCase(ThreadLocalPageContext.get()), ", ") + "]", null, null);
		}
		return removed;
	}

	@Override
	public QueryColumn removeColumnEL(String key) {
		return removeColumnEL(KeyImpl.init(key));
	}

	@Override
	public QueryColumn removeColumnEL(Collection.Key key) {
		// TODO should in that case not all method accessing columnNames,columns been locked down?
		synchronized (this) {
			int index = getIndexFromKey(key);
			if (index != -1) {
				int current = 0;
				QueryColumn removed = null;
				Collection.Key[] newColumnNames = new Collection.Key[columnNames.length - 1];
				QueryColumnImpl[] newColumns = new QueryColumnImpl[columns.length - 1];
				for (int i = 0; i < columns.length; i++) {
					if (i == index) {
						removed = columns[i];
					}
					else {
						newColumnNames[current] = columnNames[i];
						newColumns[current++] = columns[i];
					}
				}
				columnNames = newColumnNames;
				columns = newColumns;
				columncount--;
				invalidateColumnMap();
				return removed;
			}
			return null;
		}
	}

	@Override
	public Object setEL(String key, Object value) {
		return setEL(KeyImpl.init(key), value);
	}

	@Override
	public Object setEL(Collection.Key key, Object value) {
		return setAtEL(key, getDefaultRow(ThreadLocalPageContext.getId()), value);
	}

	@Override
	public Object set(String key, Object value) throws PageException {
		return set(KeyImpl.init(key), value);
	}

	@Override
	public Object set(Collection.Key key, Object value) throws PageException {
		return setAt(key, getDefaultRow(ThreadLocalPageContext.getId()), value);
	}

	@Override
	public Object setAt(String key, int row, Object value) throws PageException {
		return setAt(KeyImpl.init(key), row, value);
	}

	@Override
	public Object setAt(Collection.Key key, int row, Object value) throws PageException {
		return setAt(key, row, value, false);
	}

	// Pass trustType=true to optimize operations such as QoQ where lots of values are being moved
	// around between query objects but we know the types are already fine and don't need to
	// redefine them every time
	public Object setAt(Collection.Key key, int row, Object value, boolean trustType) throws PageException {
		int index = getIndexFromKey(key);
		if (index != -1) {
			return columns[index].set(row, value, trustType);
		}
		throw new DatabaseException("Column [" + key + "] does not exist", "columns are [" + getColumnlist(getKeyCase(ThreadLocalPageContext.get()), ", ") + "]", sql, null);
	}

	@Override
	public Object setAtEL(String key, int row, Object value) {
		return setAtEL(KeyImpl.init(key), row, value);
	}

	@Override
	public Object setAtEL(Collection.Key key, int row, Object value) {
		int index = getIndexFromKey(key);
		if (index != -1) {
			return columns[index].setEL(row, value);
		}
		return null;
	}

	@Override
	public boolean next() {
		return next(ThreadLocalPageContext.getId());
	}

	@Override
	public boolean next(int pid) {
		if (pid == 0) {
			pid = ThreadLocalPageContext.getId();
		}

		int next = getCurrentRow(pid) + 1;
		if (getRecordcount() >= next) {
			setCurrentRow(pid, next);
			return true;
		}
		setCurrentRow(pid, 0);
		return false;

	}

	@Override
	public void reset() {
		reset(ThreadLocalPageContext.getId());
	}

	@Override
	public void reset(int pid) {
		if (pid == 0) {
			pid = ThreadLocalPageContext.getId();
		}
		if (pid == creatorPid) {
			currentRow = 0;
			return;
		}
		if (currRow != null) currRow.remove(pid);
	}

	@Override
	public int getRecordcount() {
		return recordcount.get();
	}

	protected AtomicInteger getRecordcountObj() {
		return recordcount;
	}

	@Override
	public int getColumncount() {
		return columncount;
	}

	@Override
	public int getCurrentrow(int pid) {
		// The pid parameter is no longer used. Previously, currentRow was tracked in a
		// ConcurrentHashMap<Integer, Integer> keyed by pid. Now the creator thread's row is stored
		// in a plain int field (currentRow), and non-creator threads get a lazily-allocated
		// ConcurrentHashMap. The current thread is identified via ThreadLocalPageContext, not the
		// pid argument. This is safe because every caller in the codebase (compiled bytecode,
		// ForEachQueryIterator, closure functions, Table tag) always passes their own thread's
		// pc.getId() — no caller ever passes a different thread's pid.
		return getDefaultRow(pid);
	}

	/**
	 * return a string list of all columns
	 *
	 * @return string list
	 */

	public String getColumnlist(boolean upperCase) {
		return getColumnlist(upperCase, ",");
	}

	public String getColumnlist(boolean upperCase, String delim) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < columnNames.length; i++) {
			if (i > 0) sb.append(delim);
			sb.append(columnNames[i].getString());
		}
		return (upperCase ? sb.toString().toUpperCase() : sb.toString());
	}
	/**
	 * return the column names as an array, like query.getColumnList() in ACF (getColumnlist(boolean)
	 * and query.columnList return a string list)
	 *
	 * @return array of column names
	 */
	public Array getColumnlist() {
		Array arr = new ArrayImpl(columnNames.length);
		for (int i = 0; i < columnNames.length; i++) {
			arr.appendEL(columnNames[i].getString());
		}
		return arr;
	}

	public boolean go(int index) {
		return go(index, ThreadLocalPageContext.getId());
	}

	@Override
	public boolean go(int index, int pid) {
		if (pid == 0) {
			pid = ThreadLocalPageContext.getId();
		}

		if (index > 0 && index <= getRecordcount()) {
			setCurrentRow(pid, index);
			return true;
		}
		setCurrentRow(pid, 0);
		return false;

	}

	@Override
	public boolean isEmpty() {
		return getRecordcount() + columncount == 0;
	}

	@Override
	public DumpData toDumpData(PageContext pageContext, int maxlevel, DumpProperties dp) {
		return QueryUtil.toDumpData(this, pageContext, maxlevel, dp);
	}

	/**
	 * sorts a query by a column
	 *
	 * @param column colun to sort
	 * @throws PageException
	 */
	@Override
	public void sort(String column) throws PageException {
		sort(column, Query.ORDER_ASC);
	}

	@Override
	public void sort(Collection.Key column) throws PageException {
		sort(column, Query.ORDER_ASC);
	}

	/**
	 * sorts a query by a column
	 *
	 * @param strColumn column to sort
	 * @param order sort type (Query.ORDER_ASC or Query.ORDER_DESC)
	 * @throws PageException
	 */
	@Override
	public void sort(String strColumn, int order) throws PageException {
		// disconnectCache();
		synchronized (this) {
			sort(getColumn(strColumn), order);
		}
	}

	@Override
	public void sort(Collection.Key keyColumn, int order) throws PageException {
		// disconnectCache();
		synchronized (this) {
			sort(getColumn(keyColumn), order);
		}
	}

	public void sort(int[] rows) throws PageException {
		if (rows.length != getRecordcount()) throw new ApplicationException("Query Sort row count is invalid, [" + rows.length + "] is not [" + getRecordcount() + "]");
		for (int i = 0; i < columns.length; i++) {
			columns[i].sort(rows);
		}
	}

	private void sort(QueryColumn column, int order) throws PageException {
		int type = column.getType();

		SortRegister[] arr = ArrayUtil.toSortRegisterArray(column);

		Arrays.sort(arr, (type == Types.BIGINT || type == Types.BIT || type == Types.INTEGER || type == Types.SMALLINT || type == Types.TINYINT || type == Types.DECIMAL
				|| type == Types.DOUBLE || type == Types.NUMERIC || type == Types.REAL) ?

						(Comparator) new NumberSortRegisterComparator(order == ORDER_ASC) : (Comparator) new SortRegisterComparator(null, order == ORDER_ASC, false, false));

		for (int i = 0; i < columns.length; i++) {
			column = columns[i];
			int len = column.size();
			QueryColumnImpl newCol = new QueryColumnImpl(this, columnNames[i], columns[i].getType(), len);
			for (int y = 1; y <= len; y++) {
				newCol.set(y, column.get(arr[y - 1].getOldPosition() + 1, null));
			}
			columns[i] = newCol;
		}
	}

	@Override
	public boolean addRow(int count) {
		addRowAndGet(count);
		return true;
	}

	@Override
	public int addRow() {
		return addRowAndGet(1);
	}

	public int addRowAndGet(int count) {
		for (int i = 0; i < columns.length; i++) {
			QueryColumnPro column = columns[i];
			column.addRow(count);
		}
		return recordcount.addAndGet(count);
	}

	// For build paths that populate columns via column.add(...) and publish the final count once.
	public void setRecordcount(int rc) {
		recordcount.set(rc);
	}

	@Override
	public boolean addColumn(String columnName, Array content) throws DatabaseException {
		return addColumn(columnName, content, Types.OTHER);
	}

	@Override
	public boolean addColumn(Collection.Key columnName, Array content) throws PageException {
		return addColumn(columnName, content, Types.OTHER);
	}

	@Override
	public boolean addColumn(String columnName, Array content, int type) throws DatabaseException {
		synchronized (this) {
			return addColumn(KeyImpl.init(columnName.trim()), content, type);
		}
	}

	@Override
	public boolean addColumn(Collection.Key columnName, Array content, int type) throws DatabaseException {
		// disconnectCache();
		// TODO Meta type
		if (content == null) content = new ArrayImpl();
		else content = (Array) Duplicator.duplicate(content, false);

		if (getIndexFromKey(columnName) != -1) throw new DatabaseException("Column name [" + columnName.getString() + "] already exists", null, sql, null);
		if (content.size() != getRecordcount()) {
			// throw new DatabaseException("array for the new column has not the same size like the
			// query
			// (arrayLen!=query.recordcount)");
			if (content.size() > getRecordcount()) addRow(content.size() - getRecordcount());
			else content.setEL(getRecordcount(), "");
		}
		QueryColumnImpl[] newColumns = new QueryColumnImpl[columns.length + 1];
		Collection.Key[] newColumnNames = new Collection.Key[columns.length + 1];
		boolean logUsage = false;
		for (int i = 0; i < columns.length; i++) {
			newColumns[i] = columns[i];
			newColumnNames[i] = columnNames[i];
			if (!logUsage && columns[i] instanceof DebugQueryColumn) logUsage = true;
		}
		newColumns[columns.length] = new QueryColumnImpl(this, columnName, content, type);
		newColumnNames[columns.length] = columnName;
		columns = newColumns;
		columnNames = newColumnNames;

		columncount++;
		invalidateColumnMap();

		if (logUsage) enableShowQueryUsage();

		return true;
	}

	/*
	 * * if this query is still connected with cache (same query also in cache) it will disconnetd from
	 * cache (clone object and add clone to cache)
	 */
	// protected void disconnectCache() {}

	@Override
	public Object clone() {
		return cloneQuery(this, true);
	}

	@Override
	public Collection duplicate(boolean deepCopy) {
		return cloneQuery(this, deepCopy);
	}

	@Override
	public int[] getTypes() {
		synchronized (this) {
			int[] types = new int[columns.length];
			for (int i = 0; i < columns.length; i++) {
				types[i] = columns[i].getType();
			}
			return types;
		}
	}

	@Override
	public Map<Collection.Key, String> getTypesAsMap() {
		synchronized (this) {
			Map<Collection.Key, String> map = new HashMap<Collection.Key, String>();
			for (int i = 0; i < columns.length; i++) {
				map.put(columnNames[i], columns[i].getTypeAsString());
			}
			return map;
		}
	}

	@Override
	public QueryColumn getColumn(String key) throws DatabaseException {
		return getColumn(KeyImpl.init(key.trim()));
	}

	@Override
	public QueryColumn getColumn(Collection.Key key) throws DatabaseException {
		int index = getIndexFromKey(key);
		if (index != -1) return columns[index];
		if (key.length() >= 10) {
			if (key.equals(KeyConstants._RECORDCOUNT)) return new QueryColumnRef(this, key, Types.INTEGER);
			if (key.equals(KeyConstants._CURRENTROW)) return new QueryColumnRef(this, key, Types.INTEGER);
			if (key.equals(KeyConstants._COLUMNLIST)) return new QueryColumnRef(this, key, Types.INTEGER);
		}
		throw new DatabaseException("Column [" + key.getString() + "] not found in query, Columns are [" + getColumnlist(getKeyCase(ThreadLocalPageContext.get()), ", ") + "]",
				null, sql, null);
	}

	private void renameEL(Collection.Key src, Collection.Key trg) {
		int index = getIndexFromKey(src);
		if (index != -1) {
			columnNames[index] = trg;
			columns[index].setKey(trg);
			invalidateColumnMap();
		}
	}

	@Override
	public void rename(Collection.Key columnName, Collection.Key newColumnName) throws ExpressionException {
		synchronized (this) {
			int index = getIndexFromKey(columnName);
			if (index == -1) {
				throw new ExpressionException("Cannot rename Column [" + columnName.getString() + "] to [" + newColumnName.getString() + "], original column doesn't exist");
			}
			columnNames[index] = newColumnName;
			columns[index].setKey(newColumnName);
			invalidateColumnMap();
		}
	}

	@Override
	public QueryColumn getColumn(String key, QueryColumn defaultValue) {
		return getColumn(KeyImpl.init(key.trim()), defaultValue);
	}

	@Override
	public QueryColumn getColumn(Collection.Key key, QueryColumn defaultValue) {
		int index = getIndexFromKey(key);
		if (index != -1) return columns[index];
		if (key.length() >= 10) {
			if (key.equals(KeyConstants._RECORDCOUNT)) return new QueryColumnRef(this, key, Types.INTEGER);
			if (key.equals(KeyConstants._CURRENTROW)) return new QueryColumnRef(this, key, Types.INTEGER);
			if (key.equals(KeyConstants._COLUMNLIST)) return new QueryColumnRef(this, key, Types.INTEGER);
		}
		return defaultValue;
	}

	@Override
	public String toString() {
		Collection.Key[] keys = keys();

		StringBuilder sb = new StringBuilder();

		sb.append("| Query: ").append(this.name).append("\tRecordCount: ").append(getRecordcount()).append('\n');

		if (sql != null) {
			sb.append(sql + "\n");
			sb.append("---------------------------------------------------\n");
		}

		if (exeTime > 0) {
			sb.append("Execution Time (ns): " + exeTime + "\n");
			sb.append("---------------------------------------------------\n");
		}

		String trenner = "";
		for (int i = 0; i < keys.length; i++) {
			trenner += "+---------------------";
		}
		trenner += "+\n";
		sb.append(trenner);

		// Header
		for (int i = 0; i < keys.length; i++) {
			sb.append(getToStringField(keys[i].getString()));
		}
		sb.append("|\n");
		sb.append(trenner.replace('-', '='));

		// body
		for (int i = 0; i < getRecordcount(); i++) {
			for (int y = 0; y < keys.length; y++) {
				try {
					Object o = getAt(keys[y], i + 1);
					if (o instanceof String) sb.append(getToStringField(o.toString()));
					else if (o instanceof Number) sb.append(getToStringField(Caster.toString(((Number) o))));
					else if (o instanceof Clob) sb.append(getToStringField(Caster.toString(o)));
					else sb.append(getToStringField(o == null ? "[null]" : o.toString()));
				}
				catch (PageException e) {
					sb.append(getToStringField("[empty]"));
				}
			}
			sb.append("|\n");
			sb.append(trenner);
		}
		return sb.toString();
	}

	private String getToStringField(String str) {
		if (str == null) return "|                    ";
		else if (str.length() < 21) {
			String s = "|" + str;
			for (int i = str.length(); i < 21; i++)
				s += " ";
			return s;
		}
		else if (str.length() == 21) return "|" + str;
		else return "|" + str.substring(0, 18) + "...";
	}

	/**
	 *
	 * @param type
	 * @return return String represetation of a Type from int type
	 */
	public static String getColumTypeName(int type) {
		switch (type) {
		case Types.ARRAY:
			return "OBJECT";
		case Types.BIGINT:
			return "BIGINT";
		case Types.BINARY:
			return "BINARY";
		case Types.BIT:
			return "BIT";
		case Types.BLOB:
			return "OBJECT";
		case Types.BOOLEAN:
			return "BOOLEAN";
		case Types.CHAR:
			return "CHAR";
		case Types.NCHAR:
			return "NCHAR";
		case Types.CLOB:
			return "OBJECT";
		case Types.NCLOB:
			return "OBJECT";
		case Types.DATALINK:
			return "OBJECT";
		case Types.DATE:
			return "DATE";
		case Types.DECIMAL:
			return "DECIMAL";
		case Types.DISTINCT:
			return "OBJECT";
		case Types.DOUBLE:
			return "DOUBLE";
		case Types.FLOAT:
			return "DOUBLE";
		case Types.INTEGER:
			return "INTEGER";
		case Types.JAVA_OBJECT:
			return "OBJECT";
		case Types.LONGVARBINARY:
			return "LONGVARBINARY";
		case Types.LONGVARCHAR:
			return "LONGVARCHAR";
		case Types.NULL:
			return "OBJECT";
		case Types.NUMERIC:
			return "NUMERIC";
		case Types.OTHER:
			return "OBJECT";
		case Types.REAL:
			return "REAL";
		case Types.REF:
			return "OBJECT";
		case Types.SMALLINT:
			return "SMALLINT";
		case Types.STRUCT:
			return "OBJECT";
		case Types.TIME:
			return "TIME";
		case Types.TIMESTAMP:
			return "TIMESTAMP";
		case Types.TINYINT:
			return "TINYINT";
		case Types.VARBINARY:
			return "VARBINARY";
		case Types.NVARCHAR:
			return "NVARCHAR";
		case Types.SQLXML:
			return "SQLXML";
		case Types.VARCHAR:
			return "VARCHAR";
		default:
			return "VARCHAR";
		}
	}

	private void buildColumnMap() {
		int capacity = Integer.highestOneBit(Math.max(columnNames.length * 2, 4)) << 1;
		int mask = capacity - 1;
		long[] hashes = new long[capacity];
		int[] indices = new int[capacity];
		for (int i = 0; i < columnNames.length; i++) {
			long h = columnNames[i].hash();
			if (h == 0) h = 1;
			int slot = (int) (h >>> 1) & mask;
			while (hashes[slot] != 0) {
				slot = (slot + 1) & mask;
			}
			hashes[slot] = h;
			indices[slot] = i;
		}
		// assign indices first — a reader that sees the new hashes must also see valid indices
		colMapIndices = indices;
		colMapHashes = hashes;
	}

	private void invalidateColumnMap() {
		colMapHashes = null;
	}

	private int getIndexFromKey(Collection.Key key) {
		long[] hashes = colMapHashes;
		if (hashes == null) {
			buildColumnMap();
			hashes = colMapHashes;
		}
		int[] indices = colMapIndices;
		int mask = hashes.length - 1;
		long h = key.hash();
		if (h == 0) h = 1;
		int slot = (int) (h >>> 1) & mask;
		while (hashes[slot] != 0) {
			if (hashes[slot] == h) return indices[slot];
			slot = (slot + 1) & mask;
		}
		return -1;
	}

	@Override
	public void setExecutionTime(long exeTime) {
		this.exeTime = exeTime;
	}

	/**
	 * @param maxrows
	 * @return has cutted or not
	 */
	public boolean cutRowsTo(int maxrows) {
		// disconnectCache();
		synchronized (this) {
			if (maxrows > -1 && maxrows < getRecordcount()) {
				for (int i = 0; i < columns.length; i++) {
					QueryColumn column = columns[i];
					column.cutRowsTo(maxrows);
				}
				recordcount.set(maxrows);
				return true;
			}
			return false;
		}
	}

	@Override
	public void setCacheType(String cacheType) {
		this.cacheType = cacheType;
	}

	@Override
	public String getCacheType() {
		return cacheType;
	}

	@Override
	public void setCacheId(String cacheId) {
		this.cacheId = cacheId;
	}

	@Override
	public String getCacheId(Collection arguments, String defaultValue) {
		// for query we need no arguments for the cache
		return cacheId;
	}

	@Override
	public void setCached(boolean isCached) {
		throw new RuntimeException("method no longer supported");
	}

	@Override
	public boolean isCached() {
		return cacheType != null;
	}

	public Key getColumnName(int columnIndex) {
		Key[] keys = keys();
		if (columnIndex < 1 || columnIndex > keys.length) return null;
		return keys[columnIndex - 1];
	}

	@Override
	public int getColumnIndex(String coulmnName) {
		Collection.Key[] keys = keys();
		for (int i = 0; i < keys.length; i++) {
			if (keys[i].getString().equalsIgnoreCase(coulmnName)) return i + 1;
		}
		return -1;
	}

	@Override
	public String[] getColumns() {
		return getColumnNamesAsString();
	}

	@Override
	public Collection.Key[] getColumnNames() {
		Collection.Key[] keys = keys();
		Collection.Key[] rtn = new Collection.Key[keys.length];
		System.arraycopy(keys, 0, rtn, 0, keys.length);
		return rtn;
	}

	@Override
	public void setColumnNames(Collection.Key[] trg) throws PageException {
		columncount = trg.length;
		Collection.Key[] src = keys();

		// target < source
		if (trg.length < src.length) {
			this.columnNames = new Collection.Key[trg.length];
			QueryColumnImpl[] tmp = new QueryColumnImpl[trg.length];
			for (int i = 0; i < trg.length; i++) {
				this.columnNames[i] = trg[i];
				tmp[i] = this.columns[i];
				tmp[i].setKey(trg[i]);
			}
			this.columns = tmp;
			invalidateColumnMap();
			return;
		}

		if (trg.length > src.length) {
			int recordcount = getRecordcount();
			for (int i = src.length; i < trg.length; i++) {

				Array arr = new ArrayImpl();
				for (int r = 1; r <= recordcount; r++) {
					arr.setE(i, "");
				}
				addColumn(trg[i], arr);
			}
			src = keys();
		}

		for (int i = 0; i < trg.length; i++) {
			this.columnNames[i] = trg[i];
			this.columns[i].setKey(trg[i]);
		}
		invalidateColumnMap();
	}

	@Override
	public String[] getColumnNamesAsString() {
		return CollectionUtil.keysAsString(this);
	}

	@Override
	public int getColumnCount() {
		return columncount;
	}

	public Map<Key, Integer> getIndexes() {
		return indexes;
	}

	/**
	 * indexes the rows of an already populated query by the values of the given column, like
	 * fillResult does it for a query read from a ResultSet (LDEV-5360)
	 * 
	 * @param indexName column to index
	 */
	public void index(Collection.Key indexName) {
		this.indexName = indexName;
		Map<Collection.Key, Integer> map = new ConcurrentHashMap<Collection.Key, Integer>();
		QueryColumn column = getColumn(indexName, null);
		if (column != null) {
			int rc = getRecordcount();
			Collection.Key k;
			for (int row = 1; row <= rc; row++) {
				k = Caster.toKey(column.get(row, null), null);
				if (k != null) map.put(k, row);
			}
		}
		this.indexes = map;
	}

	@Override
	public String getData(int row, int col) throws IndexOutOfBoundsException {
		Collection.Key[] keys = keys();
		if (col < 1 || col > keys.length) {
			new IndexOutOfBoundsException("invalid column index to retrieve Data from query, valid index goes from 1 to " + keys.length);
		}
		boolean fns = NullSupportHelper.full();
		Object _null = NullSupportHelper.NULL(fns);

		Object o = getAt(keys[col - 1], row, _null);
		if (o == _null) throw new IndexOutOfBoundsException("invalid row index to retrieve Data from query, valid index goes from 1 to " + getRecordcount());
		return Caster.toString(o, fns ? null : "");
	}

	@Override
	public String getName() {
		return this.name;
	}

	@Override
	public int getRowCount() {
		return getRecordcount();
	}

	@Override
	public void setData(int row, int col, String value) throws IndexOutOfBoundsException {
		Collection.Key[] keys = keys();
		if (col < 1 || col > keys.length) {
			new IndexOutOfBoundsException("invalid column index to retrieve Data from query, valid index goes from 1 to " + keys.length);
		}
		try {
			setAt(keys[col - 1], row, value);
		}
		catch (PageException e) {
			throw new IndexOutOfBoundsException("invalid row index to retrieve Data from query, valid index goes from 1 to " + getRecordcount());
		}
	}

	@Override
	public boolean containsKey(String key) {
		return getColumn(key, null) != null;
	}

	@Override
	public boolean containsKey(Collection.Key key) {
		return getColumn(key, null) != null;
	}

	@Override
	public boolean containsKey(PageContext pc, Collection.Key key) {
		return getColumn(key, null) != null;
	}

	@Override
	public String castToString() throws ExpressionException {
		throw new ExpressionException("Can't cast Complex Object Type [Query] to String", "Use Built-In-Function \"serialize(Query):String\" to create a String from Query");
	}

	@Override
	public String castToString(String defaultValue) {
		return defaultValue;
	}

	@Override
	public boolean castToBooleanValue() throws ExpressionException {
		throw new ExpressionException("Can't cast Complex Object Type [Query] to a boolean value");
	}

	@Override
	public Boolean castToBoolean(Boolean defaultValue) {
		return defaultValue;
	}

	@Override
	public double castToDoubleValue() throws ExpressionException {
		throw new ExpressionException("Can't cast Complex Object Type [Query] to a number value");
	}

	@Override
	public double castToDoubleValue(double defaultValue) {
		return defaultValue;
	}

	@Override
	public DateTime castToDateTime() throws ExpressionException {
		throw new ExpressionException("Can't cast Complex Object Type [Query] to a Date");
	}

	@Override
	public DateTime castToDateTime(DateTime defaultValue) {
		return defaultValue;
	}

	@Override
	public int compareTo(boolean b) throws ExpressionException {
		throw new ExpressionException("can't compare Complex Object Type Query with a boolean value");
	}

	@Override
	public int compareTo(DateTime dt) throws PageException {
		throw new ExpressionException("can't compare Complex Object Type Query with a DateTime Object");
	}

	@Override
	public int compareTo(double d) throws PageException {
		throw new ExpressionException("can't compare Complex Object Type Query with a numeric value");
	}

	@Override
	public int compareTo(String str) throws PageException {
		throw new ExpressionException("can't compare Complex Object Type Query with a String");
	}

	@Override
	public Array getMetaDataSimple() {
		synchronized (this) {
			Array cols = new ArrayImpl();
			Struct column;
			for (int i = 0; i < columns.length; i++) {
				column = new StructImpl();
				column.setEL(KeyConstants._name, columnNames[i].getString());
				column.setEL("isCaseSensitive", Boolean.FALSE);
				column.setEL("typeName", columns[i].getTypeAsString());
				cols.appendEL(column);
			}
			return cols;
		}
	}

	/**
	 * @return the sql
	 */
	@Override
	public SQL getSql() {
		return sql;
	}

	@Override
	public Object getObject(String columnName) throws SQLException {
		int currentrow = getCurrentRow(ThreadLocalPageContext.getId());
		if (currentrow == 0) return null;
		return getAt(columnName, currentrow, null);
	}

	@Override
	public Object getObject(int columnIndex) throws SQLException {
		if (columnIndex > 0 && columnIndex <= columncount) {
			int currentrow = getCurrentRow(ThreadLocalPageContext.getId());
			if (currentrow == 0) return null;
			return columns[columnIndex - 1].get(currentrow, null);
		}
		return null;
	}

	@Override
	public String getString(int columnIndex) throws SQLException {
		Object rtn = getObject(columnIndex);
		if (rtn == null) return null;
		if (Decision.isCastableToString(rtn)) return Caster.toString(rtn, null);
		throw new SQLException("can't cast value to string");
	}

	@Override
	public String getString(String columnName) throws SQLException {
		Object rtn = getObject(columnName);
		if (rtn == null) return null;
		if (Decision.isCastableToString(rtn)) return Caster.toString(rtn, null);
		throw new SQLException("can't cast value to string");
	}

	@Override
	public boolean getBoolean(int columnIndex) throws SQLException {
		Object rtn = getObject(columnIndex);
		if (rtn == null) return false;
		if (Decision.isCastableToBoolean(rtn)) return Caster.toBooleanValue(rtn, false);
		throw new SQLException("can't cast value to boolean");
	}

	@Override
	public boolean getBoolean(String columnName) throws SQLException {
		Object rtn = getObject(columnName);
		if (rtn == null) return false;
		if (Decision.isCastableToBoolean(rtn)) return Caster.toBooleanValue(rtn, false);
		throw new SQLException("can't cast value to boolean");
	}

	// ---------------------------------------

	@Override
	public Object call(PageContext pc, Key methodName, Object[] arguments) throws PageException {
		return MemberUtil.call(pc, this, methodName, arguments, new short[] { lucee.commons.lang.CFTypes.TYPE_QUERY }, new String[] { "query" });
		// return Reflector.callMethod(this,methodName,arguments);
	}

	@Override
	public Object callWithNamedValues(PageContext pc, Key methodName, Struct args) throws PageException {
		return MemberUtil.callWithNamedValues(pc, this, methodName, args, lucee.commons.lang.CFTypes.TYPE_QUERY, "query");
	}

	@Override
	public Object get(PageContext pc, Key key, Object defaultValue) {
		return getAt(pc, key, getDefaultRow(pc.getId()), defaultValue);
	}

	@Override
	public Object get(PageContext pc, Key key) throws PageException {
		return getAt(pc, key, getDefaultRow(pc.getId()));
	}

	public boolean isInitalized() {
		return true;
	}

	@Override
	public Object set(PageContext pc, Key propertyName, Object value) throws PageException {
		return setAt(propertyName, getDefaultRow(pc.getId()), value);
	}

	@Override
	public Object setEL(PageContext pc, Key propertyName, Object value) {
		return setAtEL(propertyName, getDefaultRow(pc.getId()), value);
	}

	@Override
	public boolean wasNull() {
		throw new PageRuntimeException(new ApplicationException("method [wasNull] is not supported"));
	}

	@Override
	public boolean absolute(int row) throws SQLException {
		if (getRecordcount() == 0) {
			if (row != 0) throw new SQLException("invalid row [" + row + "], query is Empty");
			return false;
		}
		// row=row%recordcount;
		int pid = ThreadLocalPageContext.getId();
		if (row > 0) setCurrentRow(pid, row);
		else setCurrentRow(pid, (getRecordcount() + 1) + row);
		return true;
	}

	@Override
	public void afterLast() throws SQLException {
		setCurrentRow(ThreadLocalPageContext.getId(), getRecordcount() + 1);
	}

	@Override
	public void beforeFirst() throws SQLException {
		setCurrentRow(ThreadLocalPageContext.getId(), 0);
	}

	@Override
	public void cancelRowUpdates() throws SQLException {
		// ignored
	}

	@Override
	public void clearWarnings() throws SQLException {
		// ignored
	}

	@Override
	public void close() throws SQLException {
		// ignored
	}

	@Override
	public void deleteRow() throws SQLException {
		try {
			removeRow(getCurrentRow(ThreadLocalPageContext.getId()));
		}
		catch (Exception e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public int findColumn(String columnName) throws SQLException {
		int index = getColumnIndex(columnName);
		if (index == -1) throw new SQLException("invald column definitions [" + columnName + "]");
		return index;
	}

	@Override
	public boolean first() throws SQLException {
		return absolute(1);
	}

	@Override
	public java.sql.Array getArray(int i) throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public java.sql.Array getArray(String colName) throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public InputStream getAsciiStream(int columnIndex) throws SQLException {
		String res = getString(columnIndex);
		if (res == null) return null;
		return new ByteArrayInputStream(res.getBytes());
	}

	@Override
	public InputStream getAsciiStream(String columnName) throws SQLException {
		String res = getString(columnName);
		if (res == null) return null;
		return new ByteArrayInputStream(res.getBytes());
	}

	@Override
	public BigDecimal getBigDecimal(int columnIndex) throws SQLException {
		return Caster.toBigDecimal(getDouble(columnIndex));
	}

	@Override
	public BigDecimal getBigDecimal(String columnName) throws SQLException {
		return Caster.toBigDecimal(getDouble(columnName));
	}

	@Override
	public BigDecimal getBigDecimal(int columnIndex, int scale) throws SQLException {
		return Caster.toBigDecimal(getDouble(columnIndex));
	}

	@Override
	public BigDecimal getBigDecimal(String columnName, int scale) throws SQLException {
		return Caster.toBigDecimal(getDouble(columnName));
	}

	@Override
	public InputStream getBinaryStream(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return null;
		try {
			return Caster.toInputStream(obj, (Charset) null);
		}
		catch (Exception e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public InputStream getBinaryStream(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return null;
		try {
			return Caster.toInputStream(obj, (Charset) null);
		}
		catch (Exception e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public Blob getBlob(int i) throws SQLException {
		byte[] bytes = getBytes(i);
		if (bytes == null) return null;
		try {
			return BlobImpl.toBlob(bytes);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public Blob getBlob(String colName) throws SQLException {
		byte[] bytes = getBytes(colName);
		if (bytes == null) return null;
		try {
			return BlobImpl.toBlob(bytes);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public byte getByte(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return (byte) 0;
		try {
			return Caster.toByteValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public byte getByte(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return (byte) 0;
		try {
			return Caster.toByteValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public byte[] getBytes(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return null;
		try {
			return Caster.toBytes(obj, (Charset) null);
		}
		catch (Exception e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public byte[] getBytes(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return null;
		try {
			return Caster.toBytes(obj, (Charset) null);
		}
		catch (Exception e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public Reader getCharacterStream(int columnIndex) throws SQLException {
		String str = getString(columnIndex);
		if (str == null) return null;
		return new StringReader(str);
	}

	@Override
	public Reader getCharacterStream(String columnName) throws SQLException {
		String str = getString(columnName);
		if (str == null) return null;
		return new StringReader(str);
	}

	@Override
	public Clob getClob(int i) throws SQLException {
		String str = getString(i);
		if (str == null) return null;
		return ClobImpl.toClob(str);
	}

	@Override
	public Clob getClob(String colName) throws SQLException {
		String str = getString(colName);
		if (str == null) return null;
		return ClobImpl.toClob(str);
	}

	@Override
	public int getConcurrency() throws SQLException {
		return 0;
	}

	@Override
	public String getCursorName() throws SQLException {
		return null;
	}

	@Override
	public java.sql.Date getDate(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return null;
		try {
			return new java.sql.Date(Caster.toDate(obj, false, null).getTime());
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public java.sql.Date getDate(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return null;
		try {
			return new java.sql.Date(Caster.toDate(obj, false, null).getTime());
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public java.sql.Date getDate(int columnIndex, Calendar cal) throws SQLException {
		return getDate(columnIndex); // TODO impl
	}

	@Override
	public java.sql.Date getDate(String columnName, Calendar cal) throws SQLException {
		return getDate(columnName);// TODO impl
	}

	@Override
	public double getDouble(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return 0;
		try {
			return Caster.toDoubleValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public double getDouble(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return 0;
		try {
			return Caster.toDoubleValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public int getFetchDirection() throws SQLException {
		return 1000;
	}

	@Override
	public int getFetchSize() throws SQLException {
		return 0;
	}

	@Override
	public float getFloat(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return 0;
		try {
			return Caster.toFloatValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public float getFloat(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return 0;
		try {
			return Caster.toFloatValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public int getInt(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return 0;
		try {
			return Caster.toIntValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public int getInt(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return 0;
		try {
			return Caster.toIntValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public long getLong(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return 0;
		try {
			return Caster.toLongValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public long getLong(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return 0;
		try {
			return Caster.toLongValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public Object getObject(int i, Map map) throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public Object getObject(String colName, Map map) throws SQLException {
		throw new SQLException("method is not implemented");
	}

	// used only with java 7, do not set @Override
	@Override
	public <T> T getObject(int columnIndex, Class<T> type) throws SQLException {
		return (T) QueryUtil.getObject(this, columnIndex, type);
	}

	// used only with java 7, do not set @Override
	@Override
	public <T> T getObject(String columnLabel, Class<T> type) throws SQLException {
		return (T) QueryUtil.getObject(this, columnLabel, type);
	}

	@Override
	public Ref getRef(int i) throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public Ref getRef(String colName) throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public int getRow() throws SQLException {
		return getCurrentRow(ThreadLocalPageContext.getId());
	}

	@Override
	public short getShort(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return 0;
		try {
			return Caster.toShortValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public short getShort(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return 0;
		try {
			return Caster.toShortValue(obj);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public Statement getStatement() throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public Time getTime(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return null;
		try {
			return new Time(DateCaster.toTime(null, obj).getTime());
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public Time getTime(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return null;
		try {
			return new Time(DateCaster.toTime(null, obj).getTime());
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public Time getTime(int columnIndex, Calendar cal) throws SQLException {
		return getTime(columnIndex);// TODO impl
	}

	@Override
	public Time getTime(String columnName, Calendar cal) throws SQLException {
		return getTime(columnName);// TODO impl
	}

	@Override
	public Timestamp getTimestamp(int columnIndex) throws SQLException {
		Object obj = getObject(columnIndex);
		if (obj == null) return null;
		try {
			return new Timestamp(DateCaster.toTime(null, obj).getTime());
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public Timestamp getTimestamp(String columnName) throws SQLException {
		Object obj = getObject(columnName);
		if (obj == null) return null;
		try {
			return new Timestamp(DateCaster.toTime(null, obj).getTime());
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public Timestamp getTimestamp(int columnIndex, Calendar cal) throws SQLException {
		return getTimestamp(columnIndex);// TODO impl
	}

	@Override
	public Timestamp getTimestamp(String columnName, Calendar cal) throws SQLException {
		return getTimestamp(columnName);// TODO impl
	}

	@Override
	public int getType() throws SQLException {
		return 0;
	}

	@Override
	public URL getURL(int columnIndex) throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public URL getURL(String columnName) throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public InputStream getUnicodeStream(int columnIndex) throws SQLException {
		String str = getString(columnIndex);
		if (str == null) return null;
		try {
			return new ByteArrayInputStream(str.getBytes("UTF-8"));
		}
		catch (UnsupportedEncodingException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public InputStream getUnicodeStream(String columnName) throws SQLException {
		String str = getString(columnName);
		if (str == null) return null;
		try {
			return new ByteArrayInputStream(str.getBytes("UTF-8"));
		}
		catch (UnsupportedEncodingException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public SQLWarning getWarnings() throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public void insertRow() throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public boolean isAfterLast() throws SQLException {
		return getCurrentrow(ThreadLocalPageContext.getId()) > getRecordcount();
	}

	@Override
	public boolean isBeforeFirst() throws SQLException {
		return getCurrentRow(ThreadLocalPageContext.getId()) == 0;
	}

	@Override
	public boolean isFirst() throws SQLException {
		return getCurrentRow(ThreadLocalPageContext.getId()) == 1;
	}

	@Override
	public boolean isLast() throws SQLException {
		return getCurrentRow(ThreadLocalPageContext.getId()) == getRecordcount();
	}

	@Override
	public boolean last() throws SQLException {
		return absolute(getRecordcount());
	}

	@Override
	public void moveToCurrentRow() throws SQLException {
		// ignore
	}

	@Override
	public void moveToInsertRow() throws SQLException {
		// ignore
	}

	@Override
	public boolean previous() {
		return previous(ThreadLocalPageContext.getId());
	}

	@Override
	public boolean previous(int pid) {
		if (pid == 0) {
			pid = ThreadLocalPageContext.getId();
		}

		int prev = getCurrentRow(pid) - 1;
		if (prev > 0) {
			setCurrentRow(pid, prev);
			return true;
		}
		setCurrentRow(pid, 0);
		return false;
	}

	@Override
	public void refreshRow() throws SQLException {
		// ignore

	}

	@Override
	public boolean relative(int rows) throws SQLException {
		return absolute(getRow() + rows);
	}

	@Override
	public boolean rowDeleted() throws SQLException {
		return false;
	}

	@Override
	public boolean rowInserted() throws SQLException {
		return false;
	}

	@Override
	public boolean rowUpdated() throws SQLException {
		return false;
	}

	@Override
	public void setFetchDirection(int direction) throws SQLException {
		// ignore
	}

	@Override
	public void setFetchSize(int rows) throws SQLException {
		// ignore
	}

	@Override
	public void updateArray(int columnIndex, java.sql.Array x) throws SQLException {
		updateObject(columnIndex, x.getArray());
	}

	@Override
	public void updateArray(String columnName, java.sql.Array x) throws SQLException {
		updateObject(columnName, x.getArray());
	}

	@Override
	public void updateAsciiStream(int columnIndex, InputStream x, int length) throws SQLException {
		updateBinaryStream(columnIndex, x, length);
	}

	@Override
	public void updateAsciiStream(String columnName, InputStream x, int length) throws SQLException {
		updateBinaryStream(columnName, x, length);
	}

	@Override
	public void updateBigDecimal(int columnIndex, BigDecimal x) throws SQLException {
		updateObject(columnIndex, x.toString());
	}

	@Override
	public void updateBigDecimal(String columnName, BigDecimal x) throws SQLException {
		updateObject(columnName, x.toString());
	}

	@Override
	public void updateBinaryStream(int columnIndex, InputStream x, int length) throws SQLException {
		try {
			updateObject(columnIndex, IOUtil.toBytesMax(x, length));
		}
		catch (IOException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public void updateBinaryStream(String columnName, InputStream x, int length) throws SQLException {
		try {
			updateObject(columnName, IOUtil.toBytesMax(x, length));
		}
		catch (IOException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public void updateBlob(int columnIndex, Blob x) throws SQLException {
		try {
			updateObject(columnIndex, toBytes(x));
		}
		catch (IOException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public void updateBlob(String columnName, Blob x) throws SQLException {
		try {
			updateObject(columnName, toBytes(x));
		}
		catch (IOException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public void updateBoolean(int columnIndex, boolean x) throws SQLException {
		updateObject(columnIndex, Caster.toBoolean(x));
	}

	@Override
	public void updateBoolean(String columnName, boolean x) throws SQLException {
		updateObject(columnName, Caster.toBoolean(x));
	}

	@Override
	public void updateByte(int columnIndex, byte x) throws SQLException {
		updateObject(columnIndex, Byte.valueOf(x));
	}

	@Override
	public void updateByte(String columnName, byte x) throws SQLException {
		updateObject(columnName, Byte.valueOf(x));
	}

	@Override
	public void updateBytes(int columnIndex, byte[] x) throws SQLException {
		updateObject(columnIndex, x);
	}

	@Override
	public void updateBytes(String columnName, byte[] x) throws SQLException {
		updateObject(columnName, x);
	}

	@Override
	public void updateCharacterStream(int columnIndex, Reader reader, int length) throws SQLException {
		try {
			updateObject(columnIndex, IOUtil.toString(reader));
		}
		catch (Exception e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public void updateCharacterStream(String columnName, Reader reader, int length) throws SQLException {
		try {
			updateObject(columnName, IOUtil.toString(reader));
		}
		catch (Exception e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public void updateClob(int columnIndex, Clob x) throws SQLException {
		try {
			updateObject(columnIndex, toString(x));
		}
		catch (IOException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public void updateClob(String columnName, Clob x) throws SQLException {
		try {
			updateObject(columnName, toString(x));
		}
		catch (IOException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public void updateDate(int columnIndex, java.sql.Date x) throws SQLException {
		updateObject(columnIndex, Caster.toDate(x, false, null, null));
	}

	@Override
	public void updateDate(String columnName, java.sql.Date x) throws SQLException {
		updateObject(columnName, Caster.toDate(x, false, null, null));
	}

	@Override
	public void updateDouble(int columnIndex, double x) throws SQLException {
		updateObject(columnIndex, Caster.toDouble(x));
	}

	@Override
	public void updateDouble(String columnName, double x) throws SQLException {
		updateObject(columnName, Caster.toDouble(x));
	}

	@Override
	public void updateFloat(int columnIndex, float x) throws SQLException {
		updateObject(columnIndex, Caster.toDouble(x));
	}

	@Override
	public void updateFloat(String columnName, float x) throws SQLException {
		updateObject(columnName, Caster.toDouble(x));
	}

	@Override
	public void updateInt(int columnIndex, int x) throws SQLException {
		updateObject(columnIndex, Caster.toDouble(x));
	}

	@Override
	public void updateInt(String columnName, int x) throws SQLException {
		updateObject(columnName, Caster.toDouble(x));
	}

	@Override
	public void updateLong(int columnIndex, long x) throws SQLException {
		updateObject(columnIndex, Caster.toDouble(x));
	}

	@Override
	public void updateLong(String columnName, long x) throws SQLException {
		updateObject(columnName, Caster.toDouble(x));
	}

	@Override
	public void updateNull(int columnIndex) throws SQLException {
		updateObject(columnIndex, null);
	}

	@Override
	public void updateNull(String columnName) throws SQLException {
		updateObject(columnName, null);
	}

	@Override
	public void updateObject(int columnIndex, Object x) throws SQLException {
		try {
			set(getColumnName(columnIndex), x);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public void updateObject(String columnName, Object x) throws SQLException {
		try {
			set(KeyImpl.init(columnName), x);
		}
		catch (PageException e) {
			throw new SQLException(e.getMessage());
		}
	}

	@Override
	public void updateObject(int columnIndex, Object x, int scale) throws SQLException {
		updateObject(columnIndex, x);
	}

	@Override
	public void updateObject(String columnName, Object x, int scale) throws SQLException {
		updateObject(columnName, x);
	}

	@Override
	public void updateRef(int columnIndex, Ref x) throws SQLException {
		updateObject(columnIndex, x.getObject());
	}

	@Override
	public void updateRef(String columnName, Ref x) throws SQLException {
		updateObject(columnName, x.getObject());
	}

	@Override
	public void updateRow() throws SQLException {
		throw new SQLException("method is not implemented");
	}

	@Override
	public void updateShort(int columnIndex, short x) throws SQLException {
		updateObject(columnIndex, Caster.toDouble(x));
	}

	@Override
	public void updateShort(String columnName, short x) throws SQLException {
		updateObject(columnName, Caster.toDouble(x));
	}

	@Override
	public void updateString(int columnIndex, String x) throws SQLException {
		updateObject(columnIndex, x);
	}

	@Override
	public void updateString(String columnName, String x) throws SQLException {
		updateObject(columnName, x);
	}

	@Override
	public void updateTime(int columnIndex, Time x) throws SQLException {
		updateObject(columnIndex, new DateTimeImpl(x.getTime()));
	}

	@Override
	public void updateTime(String columnName, Time x) throws SQLException {
		updateObject(columnName, new DateTimeImpl(x.getTime()));
	}

	@Override
	public void updateTimestamp(int columnIndex, Timestamp x) throws SQLException {
		updateObject(columnIndex, new DateTimeImpl(x.getTime()));
	}

	@Override
	public void updateTimestamp(String columnName, Timestamp x) throws SQLException {
		updateObject(columnName, new DateTimeImpl(x.getTime()));
	}

	@Override
	public ResultSetMetaData getMetaData() {
		return this.metadata;
	}

	@Override
	public Iterator<Collection.Key> keyIterator() {
		return new KeyIterator(keys());
	}

	@Override
	public Iterator<String> keysAsStringIterator() {
		return new StringIterator(keys());
	}

	@Override
	public Iterator<Entry<Key, Object>> entryIterator() {
		return new EntryIterator(this, keys());
	}

	@Override
	public Iterator<Object> valueIterator() {
		return new CollectionIterator(keys(), this);
	}
	
	// a stale creatorPid could match a new request and return a stale row, so start without a position (row 1)
	private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
		in.defaultReadObject();
		creatorPid = 0;
		currentRow = 0;
		currRow = null;
	}

	public void readExternal(ObjectInput in) throws IOException {
		try {
			QueryImpl other = (QueryImpl) new CFMLExpressionInterpreter(false).interpret(ThreadLocalPageContext.get(), in.readUTF());
			// row state is keyed by JVM-local pids, so it is not taken over (LDEV-6233)
			this.columncount = other.columncount;
			this.columnNames = other.columnNames;
			this.columns = other.columns;
			this.exeTime = other.exeTime;
			this.generatedKeys = other.generatedKeys;
			this.cacheType = other.cacheType;
			this.cacheId = other.cacheId;
			this.name = other.name;
			this.recordcount = other.recordcount;
			this.sql = other.sql;
			this.metadata = other.metadata;
			this.updateCount = other.updateCount;

		}
		catch (PageException e) {
			throw new IOException(e.getMessage());
		}
	}

	public void writeExternal(ObjectOutput out) {
		try {
			out.writeUTF(new ScriptConverter().serialize(this));
		}
		catch (Throwable t) {
			ExceptionUtil.rethrowIfNecessary(t);
		}
	}

	@Override
	public int getHoldability() throws SQLException {
		throw notSupported();
	}

	@Override
	public boolean isClosed() throws SQLException {
		return false;
	}

	@Override
	public void updateNString(int columnIndex, String nString) throws SQLException {
		updateString(columnIndex, nString);
	}

	@Override
	public void updateNString(String columnLabel, String nString) throws SQLException {
		updateString(columnLabel, nString);
	}

	@Override
	public String getNString(int columnIndex) throws SQLException {
		return getString(columnIndex);
	}

	@Override
	public String getNString(String columnLabel) throws SQLException {
		return getString(columnLabel);
	}

	@Override
	public Reader getNCharacterStream(int columnIndex) throws SQLException {
		return getCharacterStream(columnIndex);
	}

	@Override
	public Reader getNCharacterStream(String columnLabel) throws SQLException {
		return getCharacterStream(columnLabel);
	}

	@Override
	public void updateNCharacterStream(int columnIndex, Reader x, long length) throws SQLException {
		updateCharacterStream(columnIndex, x, length);
	}

	@Override
	public void updateNCharacterStream(String columnLabel, Reader reader, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateAsciiStream(int columnIndex, InputStream x, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateBinaryStream(int columnIndex, InputStream x, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateCharacterStream(int columnIndex, Reader x, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateAsciiStream(String columnLabel, InputStream x, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateBinaryStream(String columnLabel, InputStream x, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateCharacterStream(String columnLabel, Reader reader, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateBlob(int columnIndex, InputStream inputStream, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateBlob(String columnLabel, InputStream inputStream, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateClob(int columnIndex, Reader reader, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateClob(String columnLabel, Reader reader, long length) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateNClob(int columnIndex, Reader reader, long length) throws SQLException {
		updateClob(columnIndex, reader, length);
	}

	@Override
	public void updateNClob(String columnLabel, Reader reader, long length) throws SQLException {
		updateClob(columnLabel, reader, length);
	}

	@Override
	public void updateNCharacterStream(int columnIndex, Reader x) throws SQLException {
		updateCharacterStream(columnIndex, x);
	}

	@Override
	public void updateNCharacterStream(String columnLabel, Reader reader) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateAsciiStream(int columnIndex, InputStream x) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateBinaryStream(int columnIndex, InputStream x) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateCharacterStream(int columnIndex, Reader x) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateAsciiStream(String columnLabel, InputStream x) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateBinaryStream(String columnLabel, InputStream x) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateCharacterStream(String columnLabel, Reader reader) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateBlob(int columnIndex, InputStream inputStream) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateBlob(String columnLabel, InputStream inputStream) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateClob(int columnIndex, Reader reader) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateClob(String columnLabel, Reader reader) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateNClob(int columnIndex, Reader reader) throws SQLException {
		updateClob(columnIndex, reader);
	}

	@Override
	public void updateNClob(String columnLabel, Reader reader) throws SQLException {
		updateClob(columnLabel, reader);
	}

	@Override
	public <T> T unwrap(Class<T> iface) throws SQLException {
		throw notSupported();
	}

	@Override
	public boolean isWrapperFor(Class<?> iface) throws SQLException {
		throw notSupported();
	}

	// JDK6: uncomment this for compiling with JDK6

	@Override
	public void updateNClob(int columnIndex, NClob nClob) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateNClob(String columnLabel, NClob nClob) throws SQLException {
		throw notSupported();
	}

	@Override
	public NClob getNClob(int columnIndex) throws SQLException {
		throw notSupported();
	}

	@Override
	public NClob getNClob(String columnLabel) throws SQLException {
		throw notSupported();
	}

	@Override
	public SQLXML getSQLXML(int columnIndex) throws SQLException {
		throw notSupported();
	}

	@Override
	public SQLXML getSQLXML(String columnLabel) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateSQLXML(int columnIndex, SQLXML xmlObject) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateSQLXML(String columnLabel, SQLXML xmlObject) throws SQLException {
		throw notSupported();
	}

	@Override
	public RowId getRowId(int columnIndex) throws SQLException {
		throw notSupported();
	}

	@Override
	public RowId getRowId(String columnLabel) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateRowId(int columnIndex, RowId x) throws SQLException {
		throw notSupported();
	}

	@Override
	public void updateRowId(String columnLabel, RowId x) throws SQLException {
		throw notSupported();
	}

	public void removeRows(int index, int count) throws PageException {
		QueryUtil.removeRows(this, index, count);
	}

	private SQLException notSupported() {
		return new SQLException("this feature is not supported");
	}

	@Override
	public void enableShowQueryUsage() {
		synchronized (this) {
			if (columns != null) for (int i = 0; i < columns.length; i++) {
				columns[i] = columns[i]._toDebugColumn();
			}
		}
	}

	@Override
	public long getExecutionTime() {
		return exeTime;
	}

	public static QueryImpl cloneQuery(Query qry, boolean deepCopy) {
		return cloneQuery(qry, deepCopy, false);
	}

	/**
	 * Same as a deep copy, but the copy shares the column data with this query and copies a column only
	 * when the copy or this query writes to that column the first time (copy on write, LDEV-1406). From
	 * the outside the result behaves exactly like a deep copy. Columns that hold values that need to be
	 * duplicated (dates, binary, structs, ...) are copied right away like with duplicate().
	 */
	public QueryImpl duplicateCopyOnWrite() {
		return cloneQuery(this, true, true);
	}

	private static QueryImpl cloneQuery(Query qry, boolean deepCopy, boolean copyOnWrite) {
		QueryImpl newResult = new QueryImpl();
		boolean inside = ThreadLocalDuplication.set(qry, newResult);
		try {

			Key[] tmp = qry.getColumnNames();
			if (tmp != null) {
				newResult.columnNames = new Collection.Key[tmp.length];
				newResult.columns = new QueryColumnImpl[tmp.length];
				for (int i = 0; i < tmp.length; i++) {
					newResult.columnNames[i] = tmp[i];
					QueryColumn srcCol = (qry instanceof QueryImpl) ? ((QueryImpl) qry).columns[i] : qry.getColumn(tmp[i], null);
					if (copyOnWrite && srcCol instanceof QueryColumnImpl) newResult.columns[i] = ((QueryColumnImpl) srcCol).cloneColumnCopyOnWrite(newResult);
					else newResult.columns[i] = QueryUtil.duplicate2QueryColumnImpl(newResult, srcCol, deepCopy);
				}
			}
			// creatorPid/currentRow/currRow default to 0/0/null — fresh query, no row state (0 maps to row 1
			// for CFML access)
			newResult.sql = qry.getSql();
			try {
				newResult.metadata = qry.getMetaData();
			}
			catch (SQLException e) {
				// Do nothing on exception, falls back to null
			}
			if (qry instanceof QueryImpl) newResult.templateLine = ((QueryImpl) qry).getTemplateLine();
			else newResult.templateLine = new TemplateLine(qry.getTemplate(), 0);
			newResult.recordcount = new AtomicInteger(((QueryImpl) qry).recordcount.intValue());
			newResult.columncount = newResult.columnNames.length;
			newResult.cacheType = qry.getCacheType();
			if (qry instanceof QueryResult) newResult.cacheId = ((QueryResult) qry).getCacheId(null, null);
			newResult.name = qry.getName();
			newResult.exeTime = qry.getExecutionTime();
			newResult.updateCount = qry.getUpdateCount();
			if (qry instanceof QueryImpl) newResult.datasourceName = ((QueryImpl) qry).getDatasourceName();
			if (qry.getGeneratedKeys() != null) cloneQuery(newResult.generatedKeys = ((QueryImpl) qry.getGeneratedKeys()), false);
			return newResult;
		}
		finally {
			if (!inside) ThreadLocalDuplication.reset();
		}
	}

	@Override
	public java.util.Iterator getIterator() {
		return new ForEachQueryIterator(null, this, ThreadLocalPageContext.getId());
	}

	@Override
	public boolean equals(Object obj) {
		if (!(obj instanceof Collection)) return false;
		return CollectionUtil.equals(this, (Collection) obj);
	}

	public void disableIndex() {
		if (!populating) {
			this.indexes = null;
			this.indexName = null;
		}
	}

	@Override
	public int getCachetype() {
		return Config.CACHE_TYPE_QUERY;
	}
}