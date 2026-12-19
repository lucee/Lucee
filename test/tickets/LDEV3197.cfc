component extends="org.lucee.cfml.test.LuceeTestCase" labels="switch" {

	function beforeAll() {
		variables.uri = createURI( "LDEV3197" );
	}

	function run( testResults, testBox ) {
		describe( "Testcase for LDEV-3197: duplicate case values in switch", function() {
			it( title="switch with different cases", body=function( currentSpec ) {
				var a = "a";
				var res = "";
				switch ( a ) {
					case "a":
						res = "a";
						break;
					case "b":
						res = "b";
						break;
					case "c":
						res = "c";
						break;
				}
				expect( res ).toBe( "a" );
			});
			it( title="duplicate literal cases are allowed when only a dynamic case matches the same value", body=function( currentSpec ) {
				expect( trim( test( "ok.cfm" ) ) ).toBe( "dynamic-tag" );
			});
			it( title="script switch with a duplicate case fails to compile", body=function( currentSpec ) {
				expect( test( "script.cfm" ) ).toInclude( "switch has a duplicate case for value [B]" );
			});
			it( title="cfswitch with a duplicate cfcase fails to compile", body=function( currentSpec ) {
				expect( test( "tag.cfm" ) ).toInclude( "cfswitch has a duplicate case for value [b]" );
			});
			it( title="cfswitch with a duplicate value in a cfcase list fails to compile", body=function( currentSpec ) {
				expect( test( "taglist.cfm" ) ).toInclude( "cfswitch has a duplicate case for value [B]" );
			});
		});
	}

	private string function test( required string template ) {
		try {
			return _InternalRequest( template: "#variables.uri#/#arguments.template#" ).filecontent;
		}
		catch ( any e ) {
			return e.message;
		}
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & calledName;
	}
}
