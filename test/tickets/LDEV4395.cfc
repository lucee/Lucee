component extends="org.lucee.cfml.test.LuceeTestCase" labels="transaction" {

	function beforeAll() {
		variables.ds = {
			  class            : "org.hsqldb.jdbcDriver"
			, bundleName       : "org.lucee.hsqldb"
			, connectionString : "jdbc:hsqldb:mem:LDEV4395_#createUniqueId()#"
			, username         : "sa"
			, password         : ""
		};
		variables.ds2 = duplicate( variables.ds );
		variables.ds2.connectionString = "jdbc:hsqldb:mem:LDEV4395b_#createUniqueId()#";
		queryExecute( "CREATE TABLE ldev4395 ( id INTEGER )", {}, { datasource: variables.ds } );
		queryExecute( "CREATE TABLE ldev4395 ( id INTEGER )", {}, { datasource: variables.ds2 } );
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-4395 transaction savepoint before the first query", body=function() {

			beforeEach( function() {
				queryExecute( "DELETE FROM ldev4395", {}, { datasource: variables.ds } );
				queryExecute( "DELETE FROM ldev4395", {}, { datasource: variables.ds2 } );
			});

			it( title="rollback to a savepoint set before any query in the transaction", body=function( currentSpec ) {
				transaction {
					transaction action="setSavepoint" savepoint="foo";
					insertRow( 1 );
					transaction action="rollback" savepoint="foo";
					insertRow( 2 );
				}
				expect( rowIds() ).toBe( "2" );
			});

			it( title="rollback to a savepoint set after a query (already worked)", body=function( currentSpec ) {
				transaction {
					insertRow( 1 );
					transaction action="setSavepoint" savepoint="foo";
					insertRow( 2 );
					transaction action="rollback" savepoint="foo";
				}
				expect( rowIds() ).toBe( "1" );
			});

			it( title="two savepoints set before the first query", body=function( currentSpec ) {
				transaction {
					transaction action="setSavepoint" savepoint="a";
					transaction action="setSavepoint" savepoint="b";
					insertRow( 1 );
					transaction action="rollback" savepoint="b";
					insertRow( 2 );
					transaction action="rollback" savepoint="a";
					insertRow( 3 );
				}
				expect( rowIds() ).toBe( "3" );
			});

			it( title="a datasource first used after the savepoint is rolled back too", body=function( currentSpec ) {
				transaction {
					insertRow( 1 );
					transaction action="setSavepoint" savepoint="foo";
					insertRow( 2, variables.ds2 );
					transaction action="rollback" savepoint="foo";
				}
				expect( rowIds() ).toBe( "1" );
				expect( rowIds( variables.ds2 ) ).toBe( "" );
			});

			it( title="rollback to an unknown savepoint still throws", body=function( currentSpec ) {
				expect( function() {
					transaction {
						insertRow( 1 );
						transaction action="rollback" savepoint="nope";
					}
				}).toThrow();
			});

			it( title="a savepoint from an earlier transaction does not leak into the next one", body=function( currentSpec ) {
				transaction {
					transaction action="setSavepoint" savepoint="old";
				}
				expect( function() {
					transaction {
						insertRow( 1 );
						transaction action="rollback" savepoint="old";
					}
				}).toThrow();
			});
		});
	}

	private function insertRow( required numeric id, struct datasource=variables.ds ) {
		queryExecute( "INSERT INTO ldev4395 ( id ) VALUES ( :id )", { id: { value: arguments.id, sqltype: "integer" } }, { datasource: arguments.datasource } );
	}

	private string function rowIds( struct datasource=variables.ds ) {
		var q = queryExecute( "SELECT id FROM ldev4395 ORDER BY id", {}, { datasource: arguments.datasource } );
		return valueList( q.id );
	}
}
