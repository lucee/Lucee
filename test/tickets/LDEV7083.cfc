component extends="org.lucee.cfml.test.LuceeTestCase" labels="ai" {

	function run( testResults, testBox ) {
		describe( "LDEV-7083 strings in an array question are always text", function() {

			it( title="a string that names an existing file is sent as text, not as the file contents", body=function() {
				var result = call();
				var parts = result.stringAsText;
				expect( arrayLen( parts ) ).toBe( 1 );
				expect( parts[ 1 ].isText ).toBeTrue();
				expect( parts[ 1 ].content ).toBe( result.filePath );
				expect( parts[ 1 ].content ).notToInclude( "SECRET-FILE-BODY" );
			});

			it( title="a struct with a path key still attaches the file", body=function() {
				var result = call();
				var parts = result.structAsFile;
				expect( arrayLen( parts ) ).toBe( 1 );
				expect( parts[ 1 ].content ).toInclude( "SECRET-FILE-BODY" );
			});

			it( title="a mixed array keeps a later path string as text", body=function() {
				var result = call();
				var parts = result.mixed;
				expect( arrayLen( parts ) ).toBe( 2 );
				expect( parts[ 1 ].isText ).toBeTrue();
				expect( parts[ 1 ].content ).toBe( "please read" );
				expect( parts[ 2 ].isText ).toBeTrue();
				expect( parts[ 2 ].content ).toBe( result.filePath );
			});

			it( title="binary array elements are still sent as file content", body=function() {
				var result = call();
				var parts = result.binaryPart;
				expect( arrayLen( parts ) ).toBe( 1 );
				expect( parts[ 1 ].content ).toInclude( "SECRET-FILE-BODY" );
			});

		});
	}

	private struct function call() {
		return deserializeJSON( _InternalRequest( template: createURI( "LDEV7083/test.cfm" ) ).fileContent.trim() );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & arguments.calledName;
	}

}
