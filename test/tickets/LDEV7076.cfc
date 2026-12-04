component extends="org.lucee.cfml.test.LuceeTestCase" labels="query,struct,dump" {

	function beforeAll() {
		variables.uri = createURI( "LDEV7076" );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7076 structs built from dotted URL/form names track their origin", function() {

			it( title="dump shows the origin of a URL struct, also nested and duplicated", body=function() {
				var res = doRequest( "dump.cfm", "scope=url&user.name=x&user.address.city=y" );
				expect( res.top ).toInclude( "URL Struct" );
				expect( res.nested ).toInclude( "URL Struct" );
				expect( res.duplicate ).toInclude( "URL Struct" );
				expect( res.codeBuilt ).notToInclude( "URL Struct" );
			});

			it( title="dump shows the origin of a form struct", body=function() {
				var res = doRequest( "dump.cfm", "scope=form", "user.name=x&user.address.city=y" );
				expect( res.top ).toInclude( "Form Struct" );
				expect( res.nested ).toInclude( "Form Struct" );
				expect( res.duplicate ).toInclude( "Form Struct" );
			});

			it( title="query params shorthand binds a URL struct as its plain value (named)", body=function() {
				var res = doRequest( "query.cfm", "mode=named&code.value=two&code=one" );
				expect( res.ids ?: res.error ).toBe( "1" );
			});

			it( title="query params shorthand binds a URL struct from bracket notation as its plain value", body=function() {
				var res = doRequest( "query.cfm", "mode=named&code[value]=two&code=one" );
				expect( res.ids ?: res.error ).toBe( "1" );
			});

			it( title="query params shorthand binds a URL struct as its plain value (positional)", body=function() {
				var res = doRequest( "query.cfm", "mode=positional&code.value=two&code=one" );
				expect( res.ids ?: res.error ).toBe( "1" );
			});

			it( title="query params shorthand binds a duplicated URL struct as its plain value", body=function() {
				var res = doRequest( "query.cfm", "mode=duplicate&code.value=two&code=one" );
				expect( res.ids ?: res.error ).toBe( "1" );
			});

			it( title="query params shorthand binds a form struct as its plain value", body=function() {
				var res = doRequest( "query.cfm", "mode=named&scope=form", "code.value=two&code=one" );
				expect( res.ids ?: res.error ).toBe( "1" );
			});

			it( title="a URL struct without a plain value is not read as a param definition", body=function() {
				var res = doRequest( "query.cfm", "mode=named&code.value=two&code.list=true" );
				expect( structKeyExists( res, "ids" ) && res.ids == "2" ).toBeFalse( serializeJSON( res ) );
			});

			it( title="the explicit definition form with a URL value still works", body=function() {
				var res = doRequest( "query.cfm", "mode=explicit&code.value=two&code=one" );
				expect( res.ids ?: res.error ).toBe( "1" );
				res = doRequest( "query.cfm", "mode=explicit&code=two" );
				expect( res.ids ?: res.error ).toBe( "2" );
			});

			it( title="definition structs built in code still work", body=function() {
				expect( doRequest( "query.cfm", "mode=codeBuilt" ).ids ).toBe( "2" );
				expect( doRequest( "query.cfm", "mode=codeBuiltPositional" ).ids ).toBe( "2" );
				expect( doRequest( "query.cfm", "mode=codeBuiltList" ).ids ).toBe( "1,2" );
			});

			it( title="plain URL values still work", body=function() {
				expect( doRequest( "query.cfm", "mode=named&code=two" ).ids ).toBe( "2" );
				expect( doRequest( "query.cfm", "mode=positional&code=one" ).ids ).toBe( "1" );
			});

		});
	}

	private struct function doRequest( required string template, string urls = "", string forms = "" ) {
		var res = _internalRequest(
			  template : variables.uri & "/" & arguments.template
			, url      : arguments.urls
			, form     : arguments.forms
		);
		return deserializeJSON( trim( res.filecontent ) );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & calledName;
	}

}
