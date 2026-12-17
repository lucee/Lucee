component extends="org.lucee.cfml.test.LuceeTestCase" labels="session" {
	function run( testResults, testBox ) {
		describe( "LDEV-3726 this.sessionCookie.timeout = -1 (browser session)", function() {
			it( title="no sessionCookie setting: cfid/cftoken are persistent cookies", body=function() { check( "default", true ); });
			it( title="sessionCookie timeout 1 (day): cfid/cftoken are persistent cookies", body=function() { check( "1", true ); });
			it( title="sessionCookie timeout -1: cfid/cftoken have no Expires (browser session)", body=function() { check( "-1", false ); });
			it( title="sessionCookie timeout -0.5: cfid/cftoken have no Expires (browser session)", body=function() { check( "-0.5", false ); });
		});
	}
	private void function check( required string mode, required boolean expectExpires ) {
		var res = _internalRequest( template: "/test/tickets/LDEV3726/index.cfm", urls: { mode: mode } );
		var sc = [];
		for ( var k in res.headers ) {
			if ( compareNoCase( k, "Set-Cookie" ) == 0 ) sc.append( res.headers[ k ], true );
		}
		expect( res.filecontent ).toInclude( "ok" );
		expect( sc.len() ).toBeGTE( 2 );
		for ( var c in sc ) {
			if ( findNoCase( "cfid=", c ) == 1 || findNoCase( "cftoken=", c ) == 1 ) {
				if ( expectExpires ) expect( findNoCase( "Expires=", c ) ).toBeGT( 0, c );
				else expect( findNoCase( "Expires=", c ) ).toBe( 0, c );
			}
		}
	}
}
