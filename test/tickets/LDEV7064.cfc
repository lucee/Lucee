component extends="org.lucee.cfml.test.LuceeTestCase" labels="ai" {

	function beforeAll() {
		variables.mock = new LDEV7064.ErrorMock();
		variables.baseUrl = "http://127.0.0.1:#mock.start()#";
		variables.engines = {
			openai: { class: "lucee.runtime.ai.openai.OpenAIEngine", custom: { type: "other", url: baseUrl & "/v1/", secretKey: "mock", model: "mock-model" } },
			claude: { class: "lucee.runtime.ai.anthropic.ClaudeEngine", custom: { type: "other", url: baseUrl & "/v1/", apiKey: "mock", model: "mock-model" } },
			gemini: { class: "lucee.runtime.ai.google.GeminiEngine", custom: { type: "other", url: baseUrl & "/v1beta/", apiKey: "mock", model: "mock-model" } }
		};
		for ( var name in engines ) {
			admin
				action="updateAIConnection"
				type="server"
				password="#server.SERVERADMINPASSWORD#"
				name="ldev7064-#name#"
				class="#engines[ name ].class#"
				custom="#engines[ name ].custom#";
		}
	}

	function afterAll() {
		for ( var name in [ "openai", "claude", "gemini" ] ) {
			try {
				admin action="removeAIConnection" type="server" password="#server.SERVERADMINPASSWORD#" name="ldev7064-#name#";
			}
			catch ( any e ) {
				systemOutput( "could not remove the AI connection ldev7064-#name#: #e.message#", true );
			}
		}
		if ( !isNull( variables.mock ) ) variables.mock.stop();
	}

	// the provider's message, the HTTP status and the declared content type are all the test needs
	private string function errorOf( required string engine ) {
		try {
			var ais = createAISession( name="ldev7064-#arguments.engine#" );
			inquiryAISession( ais, "go" );
		}
		catch ( any e ) {
			return e.message;
		}
		throw "inquiryAISession() did not throw for engine #arguments.engine#";
	}

	// the catch scope, the status and the connection have to be reachable without parsing the message
	private struct function catchOf( required string engine ) {
		try {
			var ais = createAISession( name="ldev7064-#arguments.engine#" );
			inquiryAISession( ais, "go" );
		}
		catch ( any e ) {
			return e;
		}
		throw "inquiryAISession() did not throw for engine #arguments.engine#";
	}

	function run( testResults, testBox ) {

		for ( var engine in [ "openai", "claude", "gemini" ] ) {

			describe( title="LDEV-7064 a plain text error body, engine #engine#", body=function( data ) {
				it( title="reports the provider message and the status, not an unsupported mime type", data={ engine: engine }, body=function( data ) {
					mock.setResponse( status=400, statusText="Bad Request", contentType="text/plain", body="No model is loaded." );
					var e = catchOf( data.engine );
					expect( e.message ).toInclude( "No model is loaded." );
					expect( e.statusCode ).toBe( "400" );
					expect( e.message ).notToInclude( "Unsupported mime type" );
				} );

				it( title="reports the provider message for a text/html error page", data={ engine: engine }, body=function( data ) {
					mock.setResponse( status=502, statusText="Bad Gateway", contentType="text/html", body="<html><body>upstream is down</body></html>" );
					var e = catchOf( data.engine );
					expect( e.message ).toInclude( "upstream is down" );
					expect( e.statusCode ).toBe( "502" );
					expect( e.message ).notToInclude( "Unsupported mime type" );
				} );

				it( title="reports the status when the response has no content type", data={ engine: engine }, body=function( data ) {
					mock.setResponse( status=500, statusText="Internal Server Error", contentType="", body="something broke", omitContentType=true );
					var e = catchOf( data.engine );
					expect( e.message ).toInclude( "something broke" );
					expect( e.statusCode ).toBe( "500" );
				} );

				it( title="a 2xx with an unexpected content type is still an unsupported mime type", data={ engine: engine }, body=function( data ) {
					mock.setResponse( status=200, statusText="OK", contentType="text/plain", body="hello" );
					var message = errorOf( data.engine );
					expect( message ).toInclude( "Unsupported mime type" );
				} );
				it( title="exposes the status and the connection without parsing the message", data={ engine: engine }, body=function( data ) {
					mock.setResponse( status=400, statusText="Bad Request", contentType="text/plain", body="No model is loaded." );
					var e = catchOf( data.engine );
					expect( e.statusCode ).toBe( "400" );
					expect( e.statusText ).toBe( "Bad Request" );
					expect( e.connection ).toBe( "ldev7064-#data.engine#" );
					expect( e.detail ).toInclude( "status-code:400" );
				} );

			} );

		}

	}

}
