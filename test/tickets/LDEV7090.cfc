component extends="org.lucee.cfml.test.LuceeTestCase" labels="form,url" {

	function beforeAll() {
		variables.uri = createURI( "LDEV7090" );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7090 repeated form/URL field names are joined in linear time", function() {

			it( "joins repeated form field values in order", function() {
				var result = _internalRequest(
					template: "#variables.uri#/test.cfm",
					forms: "foo=a&foo=b&foo=c"
				);
				expect( trim( result.filecontent ) ).toInclude( "form.foo=a,b,c" );
			});

			it( "joins repeated URL field values in order", function() {
				var result = _internalRequest(
					template: "#variables.uri#/test.cfm",
					urls: "foo=a&foo=b&foo=c"
				);
				expect( trim( result.filecontent ) ).toInclude( "url.foo=a,b,c" );
			});

			it( "skips empty form values after the first the same way as before", function() {
				var result = _internalRequest(
					template: "#variables.uri#/test.cfm",
					forms: "foo=a&foo=b&foo=&foo=c"
				);
				expect( trim( result.filecontent ) ).toInclude( "form.foo=a,b,c" );
			});

			it( "replaces a leading empty form value with the next value", function() {
				var result = _internalRequest(
					template: "#variables.uri#/test.cfm",
					forms: "foo=&foo=a&foo=b"
				);
				expect( trim( result.filecontent ) ).toInclude( "form.foo=a,b" );
			});

			it( "keeps a single form field as a simple value", function() {
				var result = _internalRequest(
					template: "#variables.uri#/test.cfm",
					forms: "foo=only"
				);
				expect( trim( result.filecontent ) ).toInclude( "form.foo=only" );
			});

			it( "a large number of repeated form fields completes quickly", function() {
				var n = 20000;
				var parts = [];
				arrayResize( parts, n );
				for ( var i = 1; i <= n; i++ ) {
					parts[ i ] = "foo=x";
				}
				var body = arrayToList( parts, "&" );
				var started = getTickCount();
				var result = _internalRequest(
					template: "#variables.uri#/test.cfm",
					forms: body
				);
				var elapsed = getTickCount() - started;
				expect( listLen( extractField( result.filecontent, "form.foo" ) ) ).toBe( n );
				// Generous bound so this is not flaky on a slow CI agent. After the fix this is typically well under a second.
				expect( elapsed ).toBeLT( 10000, "joining #n# repeated form fields took #elapsed#ms" );
			});

		});
	}

	private string function extractField( required string content, required string name ) {
		var prefix = arguments.name & "=";
		for ( var line in listToArray( arguments.content, chr( 10 ) ) ) {
			if ( left( line, len( prefix ) ) == prefix ) {
				return mid( line, len( prefix ) + 1 );
			}
		}
		return "";
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & "" & calledName;
	}

}
