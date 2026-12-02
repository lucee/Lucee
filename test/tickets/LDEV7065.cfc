component extends="org.lucee.cfml.test.LuceeTestCase" labels="ai" {

	function beforeAll() {
		variables.aimock = server.getTestService( "aimock" );
		variables.connections = structKeyExists( variables.aimock, "connections" ) ? variables.aimock.connections : {
			openai: "aimock-openai",
			claude: "aimock-claude",
			gemini: "aimock-gemini"
		};
	}

	function skipAimock() {
		return structCount( server.getTestService( "aimock" ) ) == 0;
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-7065 inquiryAISession() with an unhandled question type", skip=skipAimock, body=function() {

			it( title="throws for a struct question", body=function() {
				var ais = createAISession( name=variables.connections.openai );
				expect( function() {
					inquiryAISession( ais, { a: 1 } );
				}).toThrow();
			});

			it( title="throws for an empty struct question", body=function() {
				var ais = createAISession( name=variables.connections.openai );
				expect( function() {
					inquiryAISession( ais, {} );
				}).toThrow();
			});

			it( title="throws for a query question", body=function() {
				var ais = createAISession( name=variables.connections.openai );
				var q = queryNew( "a", "varchar", [ [ "hi" ] ] );
				expect( function() {
					inquiryAISession( ais, q );
				}).toThrow();
			});

			it( title="returns the answer for a string question", body=function() {
				var ais = createAISession( name=variables.connections.openai );
				expect( inquiryAISession( ais, "ping" ) ).toBe( "ping" );
			});

		});
	}

}
