component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV7179" {

	function run( testResults, testBox ) {
		describe( "LDEV-7179 returnformat of a remote function with onCFCRequest", function() {

			for ( var folder in [ "with", "without" ] ) {

				it( title="returnformat plain, #folder# onCFCRequest", data={ folder: folder }, body=function( data ) {
					expect( callMethod( data.folder, "txt" ) ).toBe( "hello" );
				});

				it( title="returnformat json, #folder# onCFCRequest", data={ folder: folder }, body=function( data ) {
					expect( callMethod( data.folder, "data" ) ).toBe( '{"a":1}' );
				});

				it( title="secureJson adds the prefix, #folder# onCFCRequest", data={ folder: folder }, body=function( data ) {
					expect( callMethod( data.folder, "secure" ) ).toBe( '//{"a":1}' );
				});

				it( title="returnformat of an inherited function, #folder# onCFCRequest", data={ folder: folder }, body=function( data ) {
					expect( callMethod( data.folder, "inherited" ) ).toBe( "base" );
				});

				it( title="returnformat in the URL wins, #folder# onCFCRequest", data={ folder: folder }, body=function( data ) {
					expect( callMethod( data.folder, "txt", { returnformat: "json" } ) ).toBe( '"hello"' );
				});

				it( title="no returnformat returns WDDX, #folder# onCFCRequest", data={ folder: folder }, body=function( data ) {
					expect( callMethod( data.folder, "noFormat" ) ).toInclude( "<wddxPacket" );
				});
			}

			it( title="onCFCRequest can return a different type than the function", body=function( currentSpec ) {
				expect( callMethod( "with", "wrapped" ) ).toBe( '{"wrapped":true}' );
			});

			it( title="onCFCRequest can handle a method that does not exist", body=function( currentSpec ) {
				expect( callMethod( "with", "notExisting" ) ).toInclude( "handled" );
			});

			it( title="onCFCRequest can handle a component that does not exist", body=function( currentSpec ) {
				expect( callMethod( "with", "notExisting", {}, "NotExisting.cfc" ) ).toInclude( "handled" );
			});

			it( title="the body of the component is executed only once", body=function( currentSpec ) {
				var result = _InternalRequest( template: createURI( "LDEV7179/with/R.cfc" ), urls: { method: "txt" } );
				expect( result.headers[ "X-Body-Count" ] ).toBe( 1 );
			});
		});
	}

	private string function callMethod( required string folder, required string method, struct params={}, string cfc="R.cfc" ) {
		var urls = { method: arguments.method };
		structAppend( urls, arguments.params );
		var result = _InternalRequest(
			template: createURI( "LDEV7179/#arguments.folder#/#arguments.cfc#" ),
			urls: urls
		);
		return trim( result.filecontent );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & arguments.calledName;
	}

}
