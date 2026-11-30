component extends="org.lucee.cfml.test.LuceeTestCase" labels="query" {

	function beforeAll() {
		variables.ds = {
			  class            : "org.hsqldb.jdbcDriver"
			, bundleName       : "org.lucee.hsqldb"
			, connectionString : "jdbc:hsqldb:mem:LDEV4337_#createUniqueId()#"
			, username         : "sa"
			, password         : ""
		};
		queryExecute( "CREATE TABLE LDEV4337 ( id INTEGER, amount DECIMAL(18,4) )", {}, { datasource: variables.ds } );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-4337 cfqueryparam scale for decimal / numeric", function() {

			it( title="cfqueryparam cf_sql_decimal with scale=2 rounds 27.178 to 27.18", body=function( currentSpec ) {
				query datasource=variables.ds {
					echo( "INSERT INTO LDEV4337 ( id, amount ) VALUES ( 1, " );
					queryparam cfsqltype="cf_sql_decimal" value="27.178" scale="2";
					echo( ")" );
				}
				expect( amount( 1 ) ).toBe( "27.1800" );
			});

			it( title="queryExecute sqltype numeric with scale=1 rounds half up", body=function( currentSpec ) {
				queryExecute( "INSERT INTO LDEV4337 ( id, amount ) VALUES ( 2, :amount )",
					{ amount: { value: "2.25", sqltype: "numeric", scale: 1 } }, { datasource: variables.ds } );
				expect( amount( 2 ) ).toBe( "2.3000" );
			});

			it( title="scale=2 with a numeric value", body=function( currentSpec ) {
				queryExecute( "INSERT INTO LDEV4337 ( id, amount ) VALUES ( 3, :amount )",
					{ amount: { value: 1.005, sqltype: "decimal", scale: 2 } }, { datasource: variables.ds } );
				expect( amount( 3 ) ).toBe( "1.0100" );
			});

			it( title="without scale the value is passed unchanged", body=function( currentSpec ) {
				queryExecute( "INSERT INTO LDEV4337 ( id, amount ) VALUES ( 4, :amount )",
					{ amount: { value: "27.178", sqltype: "decimal" } }, { datasource: variables.ds } );
				expect( amount( 4 ) ).toBe( "27.1780" );
			});
		});
	}

	// read the stored value as string from the database, independent of how Lucee formats numbers
	private string function amount( required numeric id ) {
		var q = queryExecute( "SELECT CAST( amount AS VARCHAR(30) ) AS amount FROM LDEV4337 WHERE id = :id",
			{ id: { value: arguments.id, sqltype: "integer" } }, { datasource: variables.ds } );
		return q.amount;
	}
}
