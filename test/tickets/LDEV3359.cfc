component extends="org.lucee.cfml.test.LuceeTestCase" labels="customtag" {
	function beforeAll() {
		variables.uri = createURI( "LDEV3359" );
	}

	function run( testresults, testbox ) {
		describe( "Testcase for LDEV-3359", function() {
			it( title="getBaseTagList() inside a template called with cfmodule", body=function( currentSpec ) {
				var result = _InternalRequest( template: "#uri#/LDEV3359.cfm" ).filecontent;
				expect( trim( result ) ).toBe( "CF_INNER" );
			});
			it( title="getBaseTagList() inside nested cfmodule calls", body=function( currentSpec ) {
				var result = _InternalRequest( template: "#uri#/nested.cfm" ).filecontent;
				expect( trim( result ) ).toBe( "CF_INNER2,CF_OUTER" );
			});
			it( title="getBaseTagList() inside nested cf_ custom tags", body=function( currentSpec ) {
				var result = _InternalRequest( template: "#uri#/customtag.cfm" ).filecontent;
				expect( trim( result ) ).toBe( "CF_INNER2,CF_OUTER" );
			});
		});
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & calledName;
	}
}
