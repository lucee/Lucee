component extends="org.lucee.cfml.test.LuceeTestCase" labels="cgi" {

	function beforeAll() {
		variables.uri = createURI( "LDEV7157" );
		variables.pathInfo = "/<script>alert(1)</script>";
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7157: Script-protect applies to cgi.path_info", function() {

			loop list="true,false" item="local.readOnly" {
				it( title="scriptProtect=all cleans path_info (cgiReadOnly=#readOnly#)", data={ readOnly: readOnly }, body=function( data ) {
					var result = getPathInfo( "all", data.readOnly );
					expect( result ).notToInclude( "<script>" );
					expect( result ).toInclude( "<invalidTag>" );
				});

				it( title="scriptProtect=none leaves path_info unchanged (cgiReadOnly=#readOnly#)", data={ readOnly: readOnly }, body=function( data ) {
					expect( getPathInfo( "none", data.readOnly ) ).toBe( variables.pathInfo );
				});
			}
		});
	}

	private string function getPathInfo( required string scriptProtect, required boolean readOnly ) {
		var result = _internalRequest(
			template: "#variables.uri#/index.cfm",
			urls: { scriptProtect: arguments.scriptProtect, readOnly: arguments.readOnly },
			headers: { "xajp-path-info": variables.pathInfo }
		);
		return trim( result.fileContent );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & "" & calledName;
	}
}
