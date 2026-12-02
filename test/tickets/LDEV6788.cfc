component extends="org.lucee.cfml.test.LuceeTestCase" labels="session,h2" {

	function beforeAll() {
		variables.ds = server.getDatasource( "h2", server._getTempDir( "LDEV6788" ) );
	}

	function afterAll() {
		if ( !isEmpty( variables.ds ) ) dropTable();
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-6788 datasource session storage with duplicate (cfid, name) rows", skip=noH2(), body=function() {

			// every test starts with a table created by Lucee
			beforeEach( function() {
				dropTable();
			});

			it( "a new storage table does not accept a second row for the same session", function() {
				var cookies = startSession( "marker-new-end" );

				expect( hit( cookies, "duplicate" ).inserted ).toBeFalse();
				expect( hit( cookies, "info" ).rows ).toBe( 1 );
			});

			it( "a session with duplicate rows in a table with the old index is stored again", function() {
				var cookies = startSession( "marker-first-end" );
				hit( cookies, "legacyIndex" );

				expect( hit( cookies, "duplicate" ).inserted ).toBeTrue();
				expect( hit( cookies, "info" ).rows ).toBe( 2 );

				hit( cookies, "set", "marker-second-end" );

				var info = hit( cookies, "info" );
				expect( info.rows ).toBe( 1 );
				expect( info.stored ).toBe( [ "marker-second-end" ] );

				// and the following updates work as usual
				hit( cookies, "set", "marker-third-end" );
				info = hit( cookies, "info" );
				expect( info.rows ).toBe( 1 );
				expect( info.stored ).toBe( [ "marker-third-end" ] );
			});

			it( "a repaired session does not touch the rows of other sessions", function() {
				var other = startSession( "marker-other-end" );
				var cookies = startSession( "marker-mine-end" );
				hit( cookies, "legacyIndex" );
				hit( cookies, "duplicate" );

				hit( cookies, "set", "marker-changed-end" );

				var info = hit( other, "info" );
				expect( info.rows ).toBe( 1 );
				expect( info.stored ).toBe( [ "marker-other-end" ] );
			});

		});
	}

	private void function dropTable() {
		queryExecute( "DROP TABLE IF EXISTS cf_session_data", {}, { datasource: variables.ds } );
	}

	private struct function startSession( required string marker ) {
		var result = _internalRequest( template: createURI( "LDEV6788/index.cfm" ), urls: { action: "set", marker: arguments.marker } );
		return { cfid: result.session.cfid, cftoken: result.session.cftoken };
	}

	private struct function hit( required struct cookies, required string action, string marker="" ) {
		var result = _internalRequest(
			template: createURI( "LDEV6788/index.cfm" ),
			urls: { action: arguments.action, marker: arguments.marker },
			cookies: arguments.cookies
		);
		return deserializeJSON( result.fileContent );
	}

	private boolean function noH2() {
		return isEmpty( server.getDatasource( "h2", server._getTempDir( "LDEV6788" ) ) );
	}

	private string function createURI( required string calledName ) {
		return "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/" & arguments.calledName;
	}
}
