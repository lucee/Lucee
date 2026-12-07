component extends="org.lucee.cfml.test.LuceeTestCase" labels="url,form" {

	function beforeAll() {
		variables.uri = createURI( "LDEV3612" );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-3612 square brackets in url / form field names", function() {
			it( "default (formUrlAsStruct=true): q[] becomes the array q", function() {
				var res = call( "on" );
				expect( res.url ).toHaveKey( "q" );
				expect( res.url.q ).toBe( [ "1", "2" ] );
				expect( res.form.f ).toBe( [ "a", "b" ] );
			});
			it( "formUrlAsStruct=false: q[] stays the key [q[]] with the list 1,2", function() {
				var res = call( "off" );
				expect( res.url ).toHaveKey( "q[]" );
				expect( res.url ).notToHaveKey( "q" );
				expect( res.url[ "q[]" ] ).toBe( "1,2" );
				expect( res.form[ "f[]" ] ).toBe( "a,b" );
			});
			it( "formUrlAsStruct=false and sameURLFieldsAsArray=true: [q[]] is an array", function() {
				var res = call( "offarray" );
				expect( res.url[ "q[]" ] ).toBe( [ "1", "2" ] );
				expect( res.form[ "f[]" ] ).toBe( [ "a", "b" ] );
			});
		});
	}

	private struct function call( required string dir ) {
		var r = _internalRequest( template: "#variables.uri#/#arguments.dir#/index.cfm", url: "q[]=1&q[]=2", form: "f[]=a&f[]=b" );
		return deserializeJSON( r.filecontent );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & calledName;
	}
}
