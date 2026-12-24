component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV4031" {
	function run( testResults, testBox ) {
		describe( "Testcase for LDEV-4031", function() {
			it( title="create mapping in the onRequest", body=function( currentSpec ) {
				expect( runScene( "" ) ).toBe( "LDEV4031" );
			});

			it( title="using expandpath('path') without slash(/) before creating a mapping in the onRequest", body=function( currentSpec ) {
				expect( runScene( 1 ) ).toBe( "LDEV4031" );
			});

			it( title="using expandpath('/path') with slash(/) before creating a mapping in the onRequest", body=function( currentSpec ) {
				expect( runScene( 2 ) ).toBe( "LDEV4031" );
			});

			it( title="using expandpath('/path') before creating a mapping in the onRequestStart", body=function( currentSpec ) {
				expect( runScene( 3 ) ).toBe( "LDEV4031" );
			});

			it( title="replacing this.mappings after expandpath('/path')", body=function( currentSpec ) {
				expect( runScene( 4 ) ).toBe( "LDEV4031" );
			});

			it( title="application action=update mappings after expandpath('/path')", body=function( currentSpec ) {
				expect( runScene( 5 ) ).toBe( "LDEV4031" );
			});

			it( title="mappings set with application action=update stay when this.mappings is removed", body=function( currentSpec ) {
				expect( runScene( 6 ) ).toBe( "Upd" );
			});

			it( title="mapping added to this.mappings after application action=update", body=function( currentSpec ) {
				expect( runScene( 7 ) ).toBe( "Upd,Later" );
			});

			it( title="this.mappings replaced twice after application action=update", body=function( currentSpec ) {
				expect( runScene( 8 ) ).toBe( "Upd,ERR,Second" );
			});

			it( title="this.mappings replaced twice", body=function( currentSpec ) {
				expect( runScene( 9 ) ).toBe( "ERR,Second" );
			});

			it( title="value of an existing this.mappings entry replaced after the mappings were read", body=function( currentSpec ) {
				expect( runScene( 10 ) ).toBe( "Later" );
			});

			it( title="mapping removed from this.mappings after the mappings were read", body=function( currentSpec ) {
				expect( runScene( 11 ) ).toBe( "ERR" );
			});
		});
	}

	private string function runScene( required string scene ) {
		try {
			local.result = _InternalRequest(
				template: "/test/tickets/LDEV4031/LDEV4031.cfm",
				forms: { scene: scene }
			).filecontent;
		}
		catch ( any e ) {
			local.result = e.message;
		}
		return trim( local.result );
	}
}
