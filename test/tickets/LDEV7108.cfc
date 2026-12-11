component extends="org.lucee.cfml.test.LuceeTestCase" {

	function run( testResults, testBox ) {
		describe( "LDEV-7108 this.security.variableUsage", function() {

			it( "is applied when Application.cfc has no this.query", function() {
				var result = _InternalRequest( template: createURI( "LDEV7108/test.cfm" ), url: { withQuery: false } );
				expect( trim( result.fileContent ) ).toBe( "blocked" );
			});

			it( "is applied when Application.cfc also sets this.query", function() {
				var result = _InternalRequest( template: createURI( "LDEV7108/test.cfm" ), url: { withQuery: true } );
				expect( trim( result.fileContent ) ).toBe( "blocked" );
			});

		});
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & calledName;
	}
}