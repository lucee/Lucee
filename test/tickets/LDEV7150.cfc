component extends="org.lucee.cfml.test.LuceeTestCase" labels="request" {

	function beforeAll() {
		variables.template = createURI( "LDEV7150/body.cfm" );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7150 getHTTPRequestData().content when the request has no Content-Length", function() {

			it( title="text body is returned when the length is unknown (HTTP/2, decompressed body)", body=function( currentSpec ) {
				var body = '{"name":"Zürich"}';
				var r = send( method="POST", contentType="application/json; charset=utf-8", body=body, unknownLength=true );
				expect( r.contentLength ).toBe( -1 );
				expect( r.isBinary ).toBeFalse();
				expect( r.content ).toBe( body );
			});

			it( title="chunked text body is returned", body=function( currentSpec ) {
				var r = send( method="POST", contentType="text/plain; charset=utf-8", body="hello chunked body", unknownLength=true, headers={ "Transfer-Encoding": "chunked" } );
				expect( r.contentLength ).toBe( -1 );
				expect( r.content ).toBe( "hello chunked body" );
			});

			it( title="binary body is returned when the length is unknown", body=function( currentSpec ) {
				var body = repeatString( "binary-data-", 100 );
				var r = send( method="POST", contentType="application/octet-stream", body=body, unknownLength=true );
				expect( r.contentLength ).toBe( -1 );
				expect( r.isBinary ).toBeTrue();
				expect( toString( toBinary( r.content ) ) ).toBe( body );
			});

			it( title="no body and unknown length still returns an empty string", body=function( currentSpec ) {
				var r = send( method="POST", contentType="text/plain; charset=utf-8", body="", unknownLength=true );
				expect( r.contentLength ).toBe( -1 );
				expect( r.content ).toBe( "" );
			});

			it( title="GET without a body returns an empty string", body=function( currentSpec ) {
				var r = send( method="GET", unknownLength=true );
				expect( r.contentLength ).toBe( -1 );
				expect( r.content ).toBe( "" );
			});

			it( title="body with a known length is still returned", body=function( currentSpec ) {
				var r = send( method="POST", contentType="text/plain; charset=utf-8", body="known length" );
				expect( r.contentLength ).toBe( len( "known length" ) );
				expect( r.content ).toBe( "known length" );
			});
		});
	}

	private struct function send( required string method, string contentType="", string body="", boolean unknownLength=false, struct headers={} ) {
		var h = duplicate( arguments.headers );
		if ( len( arguments.contentType ) ) h[ "content-type" ] = arguments.contentType;
		var r = _internalRequest(
			template=variables.template,
			method=arguments.method,
			urls={ unknownLength: arguments.unknownLength },
			headers=h,
			body=arguments.body
		);
		expect( r.status ).toBe( 200, r.fileContent );
		return deserializeJSON( r.fileContent.trim() );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & arguments.calledName;
	}
}
