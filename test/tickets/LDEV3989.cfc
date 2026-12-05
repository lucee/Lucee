component extends="org.lucee.cfml.test.LuceeTestCase" labels="query" {

	function beforeAll() {
		variables.ds = {
			  class            : "org.hsqldb.jdbcDriver"
			, bundleName       : "org.lucee.hsqldb"
			, connectionString : "jdbc:hsqldb:mem:LDEV3989_#createUniqueId()#"
			, username         : "sa"
			, password         : ""
		};
		queryExecute( "CREATE TABLE ldev3989 ( id INTEGER, foo VARCHAR(20) )", {}, { datasource: variables.ds } );
		queryExecute( "INSERT INTO ldev3989 ( id, foo ) VALUES ( 1, 'bar' )", {}, { datasource: variables.ds } );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-3989 cached query results must not share the caller's object", function() {

			it( "a refreshed cache entry (returntype struct) is not changed by the caller", function() {
				var sql = "SELECT id, foo FROM ldev3989 WHERE id = 1 /* struct #createUUID()# */";
				queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 10, 0 ), returntype: "struct" } );
				sleep( 1100 );
				// older than 1 second: the existing entry is refreshed (the cache key exists already)
				var r = queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 0, 1 ), returntype: "struct" } );
				r.addedByCaller = true;
				var cached = queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 10, 0 ), returntype: "struct" } );
				expect( structKeyExists( cached, "addedByCaller" ) ).toBeFalse();
			});

			it( "a refreshed cache entry (returntype array) is not changed by the caller", function() {
				var sql = "SELECT id, foo FROM ldev3989 WHERE id = 1 /* array #createUUID()# */";
				queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 10, 0 ), returntype: "array" } );
				sleep( 1100 );
				var r = queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 0, 1 ), returntype: "array" } );
				arrayAppend( r, { id: 2, foo: "added" } );
				var cached = queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 10, 0 ), returntype: "array" } );
				expect( arrayLen( cached ) ).toBe( 1 );
			});

			it( "a refreshed cache entry (query) is not changed by the caller", function() {
				var sql = "SELECT id, foo FROM ldev3989 WHERE id = 1 /* query #createUUID()# */";
				queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 10, 0 ) } );
				sleep( 1100 );
				var r = queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 0, 1 ) } );
				querySetCell( r, "foo", "changed", 1 );
				var cached = queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 10, 0 ) } );
				expect( cached.foo ).toBe( "bar" );
			});

			it( "the first cached result is not changed by the caller", function() {
				var sql = "SELECT id, foo FROM ldev3989 WHERE id = 1 /* first #createUUID()# */";
				var r = queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 10, 0 ), returntype: "struct" } );
				r.addedByCaller = true;
				var cached = queryExecute( sql, {}, { datasource: ds, cachedWithin: createTimeSpan( 0, 0, 10, 0 ), returntype: "struct" } );
				expect( structKeyExists( cached, "addedByCaller" ) ).toBeFalse();
			});
		});
	}
}
