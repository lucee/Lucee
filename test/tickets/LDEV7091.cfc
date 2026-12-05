component extends="org.lucee.cfml.test.LuceeTestCase" labels="form,url" {

	function beforeAll() {
		variables.limitUri = createURI( "LDEV7091/limit" );
		variables.unlimitedUri = createURI( "LDEV7091/unlimited" );
		variables.raiseUri = createURI( "LDEV7091/raise" );
		variables.defaultUri = createURI( "LDEV7091/default" );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7091 form/URL parameter count limit", function() {

			it( "allows a form post that is within this.formMaxParameters", function() {
				var result = _internalRequest(
					template: "#variables.limitUri#/test.cfm",
					forms: "foo=a&foo=b&foo=c&foo=d&foo=e"
				);
				expect( trim( result.filecontent ) ).toInclude( "form.foo=a,b,c,d,e" );
				expect( trim( result.filecontent ) ).toInclude( "formMaxParameters=5" );
			});

			it( "allows a URL that is within this.formMaxParameters", function() {
				var result = _internalRequest(
					template: "#variables.limitUri#/test.cfm",
					urls: "foo=a&foo=b&foo=c&foo=d&foo=e"
				);
				expect( trim( result.filecontent ) ).toInclude( "url.foo=a,b,c,d,e" );
			});

			it( "fails a form post that exceeds this.formMaxParameters with a clear error", function() {
				var message = "";
				try {
					_internalRequest(
						template: "#variables.limitUri#/test.cfm",
						forms: "foo=a&foo=b&foo=c&foo=d&foo=e&foo=f",
						throwonerror: true
					);
				}
				catch ( any e ) {
					message = e.message;
				}
				expect( message ).toInclude( "maximum number of form or URL parameters (5)" );
				expect( message ).toInclude( "this.formMaxParameters" );
			});

			it( "fails a URL that exceeds this.formMaxParameters with a clear error", function() {
				var message = "";
				try {
					_internalRequest(
						template: "#variables.limitUri#/test.cfm",
						urls: "foo=a&foo=b&foo=c&foo=d&foo=e&foo=f",
						throwonerror: true
					);
				}
				catch ( any e ) {
					message = e.message;
				}
				expect( message ).toInclude( "maximum number of form or URL parameters (5)" );
			});

			it( "treats this.formMaxParameters=0 as no limit", function() {
				var result = _internalRequest(
					template: "#variables.unlimitedUri#/test.cfm",
					forms: "foo=a&foo=b&foo=c&foo=d&foo=e&foo=f"
				);
				expect( trim( result.filecontent ) ).toInclude( "form.foo=a,b,c,d,e,f" );
				expect( trim( result.filecontent ) ).toInclude( "formMaxParameters=0" );
			});

			it( "the default limit allows exactly 10000 form fields", function() {
				var result = _internalRequest(
					template: "#variables.defaultUri#/test.cfm",
					forms: repeatField( 10000 )
				);
				expect( trim( result.filecontent ) ).toInclude( "formMaxParameters=10000" );
				expect( trim( result.filecontent ) ).toInclude( "form.foo=x" );
			});

			it( "the default limit rejects more than 10000 form fields", function() {
				expect( requestError( variables.defaultUri, repeatField( 10001 ), "" ) ).toInclude( "maximum number of form or URL parameters (10000)" );
			});

			it( "the default limit rejects more than 10000 URL parameters", function() {
				expect( requestError( variables.defaultUri, "", repeatField( 10001 ) ) ).toInclude( "maximum number of form or URL parameters (10000)" );
			});

			it( "an application can raise the limit above the default for form fields", function() {
				var result = _internalRequest(
					template: "#variables.raiseUri#/test.cfm",
					forms: repeatField( 15000 )
				);
				expect( trim( result.filecontent ) ).toInclude( "formMaxParameters=25000" );
				expect( listLen( extractField( result.filecontent, "form.foo" ) ) ).toBe( 15000 );
			});

			it( "an application can raise the limit above the default for URL parameters", function() {
				var result = _internalRequest(
					template: "#variables.raiseUri#/test.cfm",
					urls: repeatField( 15000 )
				);
				expect( listLen( extractField( result.filecontent, "url.foo" ) ) ).toBe( 15000 );
			});

			it( "a raised limit is still enforced", function() {
				expect( requestError( variables.raiseUri, repeatField( 25001 ), "" ) ).toInclude( "maximum number of form or URL parameters (25000)" );
			});

			it( "this.formMaxParameters=0 allows more than the default", function() {
				var result = _internalRequest(
					template: "#variables.unlimitedUri#/test.cfm",
					forms: repeatField( 12000 )
				);
				expect( listLen( extractField( result.filecontent, "form.foo" ) ) ).toBe( 12000 );
			});

		});
	}

	private string function repeatField( required numeric n ) {
		var parts = [];
		arrayResize( parts, arguments.n );
		for ( var i = 1; i <= arguments.n; i++ ) {
			parts[ i ] = "foo=x";
		}
		return arrayToList( parts, "&" );
	}

	private string function requestError( required string uri, required string forms, required string urls ) {
		try {
			_internalRequest(
				template: "#arguments.uri#/test.cfm",
				forms: arguments.forms,
				urls: arguments.urls,
				throwonerror: true
			);
		}
		catch ( any e ) {
			return e.message;
		}
		return "";
	}

	private string function extractField( required string content, required string name ) {
		var prefix = arguments.name & "=";
		for ( var line in listToArray( arguments.content, chr( 10 ) ) ) {
			if ( left( line, len( prefix ) ) == prefix ) return mid( line, len( prefix ) + 1 );
		}
		return "";
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & "" & calledName;
	}

}
