component extends="org.lucee.cfml.test.LuceeTestCase" labels="datasource" {

	function run( testResults, testBox ) {
		describe( "LDEV-1422 datasource with an invalid connection string", function() {

			it( title="query fails with an error naming the datasource and the connection string", skip=notHasH2(), body=function() {
				var ds = getH2();
				ds.connectionString = "jdbc:wrong:test";
				var msg = "";
				var detail = "";
				try {
					queryExecute( "select 1 as one", {}, { datasource: ds } );
				}
				catch ( any e ) {
					msg = e.message;
					detail = e.detail;
				}
				expect( msg ).toInclude( "Could not create connection to datasource [" );
				expect( msg ).toInclude( "[jdbc:wrong:test]" );
				expect( msg ).notToInclude( "Unable to validate object" );
				expect( detail ).toInclude( "org.h2.Driver" );
			});

			it( title="query with a valid connection string still works", skip=notHasH2(), body=function() {
				var qry = queryExecute( "select 1 as one", {}, { datasource: getH2() } );
				expect( qry.one ).toBe( 1 );
			});

		});
	}

	private struct function getH2() {
		return server.getDatasource( "h2", server._getTempDir( "LDEV1422" ) );
	}

	private boolean function notHasH2() {
		return structIsEmpty( getH2() );
	}
}
