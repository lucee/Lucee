component extends="org.lucee.cfml.test.LuceeTestCase" labels="customtag" {

	function afterAll() {
		ctCacheClear();
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7067 the custom tag path cache respects the order of the custom tag paths", function() {

			beforeEach( function() {
				ctCacheClear();
			});

			it( "a tag cached from a later path does not hide the tag in an earlier path", function() {
				expect( hit( "a", "header" ) ).toBe( "shared-header" );
				expect( hit( "b", "header" ) ).toBe( "b-header" );
				// and the other way around, now with both in the cache
				expect( hit( "a", "header" ) ).toBe( "shared-header" );
				expect( hit( "b", "header" ) ).toBe( "b-header" );
			});

			it( "a tag cached from a custom tag path does not hide the tag next to the calling template", function() {
				expect( hit( "a", "local" ) ).toBe( "shared-footer" );
				expect( hit( "b", "local" ) ).toBe( "b-footer" );
				expect( hit( "a", "local" ) ).toBe( "shared-footer" );
				expect( hit( "b", "local" ) ).toBe( "b-footer" );
			});

			it( "the cache is still used for repeated calls", function() {
				hit( "b", "header" );
				var cached = ctCacheList();
				expect( structCount( cached ) ).toBe( 1 );

				hit( "b", "header" );
				expect( ctCacheList() ).toBe( cached );
			});

		});
	}

	private string function hit( required string skin, required string call ) {
		return trim( _internalRequest(
			template: createURI( "LDEV7067/index.cfm" ),
			urls: { skin: arguments.skin, call: arguments.call }
		).fileContent );
	}

	private string function createURI( required string calledName ) {
		return "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/" & arguments.calledName;
	}
}
