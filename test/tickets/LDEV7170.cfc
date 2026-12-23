component extends="org.lucee.cfml.test.LuceeTestCase" labels="config,datasource,secret" {

	import java.lang.System;
	import lucee.commons.io.log.Log;
	import lucee.runtime.config.ConfigFactoryImpl;
	import lucee.runtime.config.ConfigUtil;
	import lucee.runtime.db.DataSourceSecretRefs;

	function beforeAll() {
		variables.providerName = "ldev7170p";
		variables.dir = getTempDirectory() & "LDEV7170-" & createUUID() & "/";
		directoryCreate( variables.dir, true );
		variables.propsFile = variables.dir & "secrets.properties";
		variables.initialPass = "Ldev7170InitSecret_9a1b";
		variables.rotatedPass = "Ldev7170RotSecret_7c3d";
		variables.wrongPass   = "Ldev7170BadSecret_5e8f";

		fileWrite( variables.propsFile, "dbpass=" & variables.initialPass & chr( 10 ) & "prod.dbpass=" & variables.initialPass & chr( 10 ) );

		variables.config = ConfigUtil::getConfigServerImpl( getPageContext().getConfig() );
		variables.providers = variables.config.getSecretProviders();

		variables.dsLog = variables.config.getLog( "datasource" );
		variables.prevLogLevel = variables.dsLog.getLogLevel();
		variables.dsLog.setLogLevel( Log::LEVEL_INFO );

		variables.provider = new java:lucee.runtime.security.FileSecretProvider();
		variables.provider.init( variables.config, { file: variables.propsFile, type: "env" }, variables.providerName );
		variables.providers.put( variables.providerName, variables.provider );
	}

	function afterAll() {
		if ( structKeyExists( variables, "dsLog" ) && !isNull( variables.dsLog ) && structKeyExists( variables, "prevLogLevel" ) ) {
			variables.dsLog.setLogLevel( variables.prevLogLevel );
		}
		if ( structKeyExists( variables, "providers" ) && !isNull( variables.providers ) ) {
			variables.providers.remove( variables.providerName );
		}
		if ( structKeyExists( variables, "dir" ) && directoryExists( variables.dir ) ) {
			try {
				directoryDelete( variables.dir, true );
			}
			catch ( any e ) {}
		}
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7170 datasource {secret:} rotation", function() {

			it( "detects JDBC authentication errors by SQLState class 28 and vendor codes", function() {
				expect( DataSourceSecretRefs::isAuthenticationError( new java:java.sql.SQLException( "bad auth", "28000", 0 ) ) ).toBeTrue();
				expect( DataSourceSecretRefs::isAuthenticationError( new java:java.sql.SQLException( "pg auth", "28P01", 0 ) ) ).toBeTrue();
				expect( DataSourceSecretRefs::isAuthenticationError( new java:java.sql.SQLException( "mysql denied", "HY000", 1045 ) ) ).toBeTrue();
				expect( DataSourceSecretRefs::isAuthenticationError( new java:java.sql.SQLException( "mssql denied", nullValue(), 18456 ) ) ).toBeTrue();
				expect( DataSourceSecretRefs::isAuthenticationError( new java:java.sql.SQLException( "ora denied", nullValue(), 1017 ) ) ).toBeTrue();

				// Chained SQLException
				var outer = new java:java.sql.SQLException( "wrapper", "08000", 0 );
				outer.setNextException( new java:java.sql.SQLException( "inner auth", "28000", 0 ) );
				expect( DataSourceSecretRefs::isAuthenticationError( outer ) ).toBeTrue();

				// Non-auth errors must NOT trigger refresh
				expect( DataSourceSecretRefs::isAuthenticationError( new java:java.sql.SQLException( "conn refused", "08001", 0 ) ) ).toBeFalse();
				expect( DataSourceSecretRefs::isAuthenticationError( new java:java.sql.SQLException( "syntax error", "42000", 1064 ) ) ).toBeFalse();
				expect( DataSourceSecretRefs::isAuthenticationError( new java:java.sql.SQLException( "generic", nullValue(), 0 ) ) ).toBeFalse();
				expect( DataSourceSecretRefs::isAuthenticationError( nullValue() ) ).toBeFalse();
			});

			it( "keeps datasources without {secret:} on the unchanged fast path", function() {
				var def = makeH2Def( "ldev7170plain", "sa", "plainpass123" );
				var loaded = ConfigFactoryImpl::loadDataSources( variables.config, { dataSources: { ldev7170plain: def } } );
				var ds = loaded.get( "ldev7170plain" );

				expect( isNull( ds.getSecretRefs() ) ).toBeTrue();
				var conn = ds.getConnection( variables.config, nullValue(), nullValue() );
				try {
					expect( queryOne( conn ) ).toBe( 1 );
				}
				finally {
					conn.close();
				}
			});

			it( "re-resolves, refreshes provider, and retries once when the DB password rotates", function() {
				fileWrite( variables.propsFile, "dbpass=" & variables.initialPass & chr( 10 ) & "prod.dbpass=" & variables.initialPass & chr( 10 ) );
				variables.provider.refresh();

				var def = makeH2Def( "ldev7170rot", "sa", "{secret:#variables.providerName#:dbpass}" );
				var loaded = ConfigFactoryImpl::loadDataSources( variables.config, { dataSources: { ldev7170rot: def } } );
				var ds = loaded.get( "ldev7170rot" );
				expect( isNull( ds.getSecretRefs() ) ).toBeFalse();

				// Verify DatasourceConnectionFactory uses re-resolved credentials across rotation
				var factory = new java:lucee.runtime.db.DatasourceConnectionFactory( variables.config, ds, nullValue(), nullValue(), "datasource" );

				// 1. Connect with initial secret password
				var dc1 = factory.create();
				try {
					expect( queryOne( dc1.getConnection() ) ).toBe( 1 );
					// 2. Rotate password in H2
					var st = dc1.getConnection().createStatement();
					st.execute( "ALTER USER SA SET PASSWORD '" & variables.rotatedPass & "'" );
					st.close();
				}
				finally {
					dc1.getConnection().close();
				}

				// 3. Update secret file on disk WITHOUT calling provider.refresh() (provider still caches initialPass)
				fileWrite( variables.propsFile, "dbpass=" & variables.rotatedPass & chr( 10 ) & "prod.dbpass=" & variables.rotatedPass & chr( 10 ) );

				// 4. New physical connection via existing factory fails with H2 auth error -> refreshes provider -> retries once -> succeeds
				var dc2 = factory.create();
				try {
					expect( queryOne( dc2.getConnection() ) ).toBe( 1 );
				}
				finally {
					dc2.getConnection().close();
				}

				// 5. Wrong password: fails once, no retry loop, and refresh is throttled within 30s
				ds.getSecretRefs().resetRefreshThrottle();
				fileWrite( variables.propsFile, "dbpass=" & variables.wrongPass & chr( 10 ) & "prod.dbpass=" & variables.wrongPass & chr( 10 ) );
				variables.provider.refresh();

				var failedAsExpected = false;
				try {
					var badConn = ds.getConnection( variables.config, nullValue(), nullValue() );
					badConn.close();
				}
				catch ( any e ) {
					failedAsExpected = true;
				}
				expect( failedAsExpected ).toBeTrue();

				// Update file back to valid rotatedPass WITHOUT resetting throttle:
				// because refresh is throttled, provider still returns cached wrongPass and connect fails
				fileWrite( variables.propsFile, "dbpass=" & variables.rotatedPass & chr( 10 ) & "prod.dbpass=" & variables.rotatedPass & chr( 10 ) );
				var throttledFailure = false;
				try {
					var throttledConn = ds.getConnection( variables.config, nullValue(), nullValue() );
					throttledConn.close();
				}
				catch ( any e ) {
					throttledFailure = true;
				}
				expect( throttledFailure ).toBeTrue();

				// Once throttle window passes (simulated via resetRefreshThrottle), refresh runs and connect succeeds
				ds.getSecretRefs().resetRefreshThrottle();
				var conn3 = ds.getConnection( variables.config, nullValue(), nullValue() );
				try {
					expect( queryOne( conn3 ) ).toBe( 1 );
				}
				finally {
					conn3.close();
				}
			});

			it( "supports LDEV-7172 two-pass ${ENV} inside {secret:} during rotation", function() {
				fileWrite( variables.propsFile, "dbpass=" & variables.initialPass & chr( 10 ) & "prod.dbpass=" & variables.initialPass & chr( 10 ) );
				variables.provider.refresh();

				var propKey = "ldev7170.env";
				System::setProperty( propKey, "prod" );
				try {
					var def = makeH2Def( "ldev7170env", "sa", "{secret:#variables.providerName#:${#propKey#}.dbpass}" );
					var loaded = ConfigFactoryImpl::loadDataSources( variables.config, { dataSources: { ldev7170env: def } } );
					var ds = loaded.get( "ldev7170env" );
				}
				finally {
					System::clearProperty( propKey );
				}

				// Connect with initial password, rotate in DB + file, reconnect with system property already cleared
				var c1 = ds.getConnection( variables.config, nullValue(), nullValue() );
				try {
					expect( queryOne( c1 ) ).toBe( 1 );
					var st = c1.createStatement();
					st.execute( "ALTER USER SA SET PASSWORD '" & variables.rotatedPass & "'" );
					st.close();
				}
				finally {
					c1.close();
				}

				fileWrite( variables.propsFile, "dbpass=" & variables.rotatedPass & chr( 10 ) & "prod.dbpass=" & variables.rotatedPass & chr( 10 ) );

				var c2 = ds.getConnection( variables.config, nullValue(), nullValue() );
				try {
					expect( queryOne( c2 ) ).toBe( 1 );
				}
				finally {
					c2.close();
				}
			});

			it( "logs refresh and retry in the datasource log without leaking secret values", function() {
				var logFile = variables.config.getConfigDir().getRealResource( "logs/datasource.log" );
				expect( logFile.exists() ).toBeTrue();
				var content = fileRead( logFile.getAbsolutePath() );
				expect( content ).toInclude( "refreshing secret provider [#variables.providerName#]" );
				expect( content ).toInclude( "retrying connection for datasource" );
				expect( content ).notToInclude( variables.initialPass );
				expect( content ).notToInclude( variables.rotatedPass );
				expect( content ).notToInclude( variables.wrongPass );
			});

		});
	}

	private function makeH2Def( required string dbName, required string username, required string password ) {
		var dbDir = variables.dir & arguments.dbName & "/";
		directoryCreate( dbDir, true );
		var data = server.getDatasource( "h2", dbDir );
		data.database = arguments.dbName;
		data.username = arguments.username;
		data.password = arguments.password;
		return data;
	}

	private numeric function queryOne( required any conn ) {
		var st = arguments.conn.createStatement();
		try {
			var rs = st.executeQuery( "SELECT 1" );
			try {
				rs.next();
				return rs.getInt( 1 );
			}
			finally {
				rs.close();
			}
		}
		finally {
			st.close();
		}
	}

}
