component extends="org.lucee.cfml.test.LuceeTestCase" labels="form,url" {

	function beforeAll() {
		variables.limitUri = createURI( "LDEV7091/limit" );
		variables.unlimitedUri = createURI( "LDEV7091/unlimited" );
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

		});
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & "" & calledName;
	}

}
