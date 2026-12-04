component extends="org.lucee.cfml.test.LuceeTestCase" labels="ai" {

	variables.names = [ "ldev7087-openai", "ldev7087-openai-custom", "ldev7087-claude", "ldev7087-claude-limit", "ldev7087-gemini" ];

	function beforeAll() {
		variables.handler = new LDEV6527.MockProvider();
		variables.handler.start();
		variables.base = "http://127.0.0.1:#variables.handler.getPort()#";

		var openai = { type: "other", url: base & "/openai/v1/", secretKey: "mock", model: "gpt-mock" };
		var claude = { type: "other", url: base & "/claude/v1/", apiKey: "mock", model: "claude-mock" };
		var gemini = { type: "other", url: base & "/gemini/", apiKey: "mock", model: "gemini-mock" };
		var oai = "lucee.runtime.ai.openai.OpenAIEngine";
		var cld = "lucee.runtime.ai.anthropic.ClaudeEngine";

		createConnection( "ldev7087-openai", oai, openai );
		createConnection( "ldev7087-openai-custom", oai, duplicate( openai ).append( { max_tokens: 99 } ) );
		createConnection( "ldev7087-claude", cld, claude );
		createConnection( "ldev7087-claude-limit", cld, duplicate( claude ).append( { maxTokensPerRequest: 30 } ) );
		createConnection( "ldev7087-gemini", "lucee.runtime.ai.google.GeminiEngine", gemini );
	}

	function afterAll() {
		if ( !isNull( variables.handler ) ) variables.handler.stop();
		for ( var name in variables.names ) {
			try {
				admin action="removeAIConnection" type="server" password="#server.SERVERADMINPASSWORD#" name="#name#";
			}
			catch ( any e ) {
				systemOutput( "could not remove the AI connection [#name#]: #e.message#", true );
			}
		}
	}

	function run( testResults, testBox ) {

		describe( "LDEV-7087 inquiryAISession options, Claude", function() {

			it( "does not cap the answer at 4096 tokens any more", function() {
				var body = call( "ldev7087-claude", "one" );
				expect( body.max_tokens ).toBe( 16000 );
				expect( body.model ).toBe( "claude-mock" );
			});

			it( "the default depends on the model", function() {
				expect( call( "ldev7087-claude", "one", { model: "claude-3-haiku-20240307" } ).max_tokens ).toBe( 4096 );
				expect( call( "ldev7087-claude", "one", { model: "claude-3-opus-20240229" } ).max_tokens ).toBe( 4096 );
				expect( call( "ldev7087-claude", "one", { model: "claude-3-5-sonnet-20241022" } ).max_tokens ).toBe( 8192 );
				expect( call( "ldev7087-claude", "one", { model: "claude-3-5-haiku-20241022" } ).max_tokens ).toBe( 8192 );
				expect( call( "ldev7087-claude", "one", { model: "claude-sonnet-4-5" } ).max_tokens ).toBe( 16000 );
				expect( call( "ldev7087-claude", "one", { model: "some-proxy-model" } ).max_tokens ).toBe( 8192 );
			});

			it( "maxTokens, model and temperature are sent for this call", function() {
				var body = call( "ldev7087-claude", "one", { model: "claude-other", temperature: 0.3, maxTokens: 30000 } );
				expect( body.max_tokens ).toBe( 30000 );
				expect( body.model ).toBe( "claude-other" );
				expect( body.temperature ).toBe( 0.3 );
				expect( body ).notToHaveKey( "maxTokens" );
				expect( body ).notToHaveKey( "listener" );
			});

			it( "a temperature of 0 is sent", function() {
				expect( call( "ldev7087-claude", "one", { temperature: 0 } ).temperature ).toBe( 0 );
			});

			it( "the options apply to this call only", function() {
				var defaultTemperature = call( "ldev7087-claude", "one" ).temperature;
				variables.handler.reset();
				var sess = createAISession( name="ldev7087-claude" );
				inquiryAISession( sess, "one", { model: "claude-other", temperature: 0.3, maxTokens: 30000 } );
				inquiryAISession( sess, "two" );
				var requests = variables.handler.getRequests();
				expect( requests ).toHaveLength( 2 );
				expect( requests[ 2 ].body.model ).toBe( "claude-mock" );
				expect( requests[ 2 ].body.max_tokens ).toBe( 16000 );
				expect( requests[ 2 ].body.temperature ).toBe( defaultTemperature );
				// the history is still the one of the session
				expect( requests[ 2 ].body.messages ).toHaveLength( 3 );
			});

			it( "maxTokensPerRequest of the connection limits the answer", function() {
				expect( call( "ldev7087-claude-limit", "one" ).max_tokens ).toBe( 30 );
				expect( call( "ldev7087-claude-limit", "one", { maxTokens: 5000 } ).max_tokens ).toBe( 30 );
				expect( call( "ldev7087-claude-limit", "one", { maxTokens: 10 } ).max_tokens ).toBe( 10 );
			});

			it( "a multipart question accepts the options as well", function() {
				var body = call( "ldev7087-claude", [ "one", "two" ], { maxTokens: 777, model: "claude-multi" } );
				expect( body.max_tokens ).toBe( 777 );
				expect( body.model ).toBe( "claude-multi" );
			});
		});

		describe( "LDEV-7087 inquiryAISession options, OpenAI", function() {

			it( "without options nothing changes", function() {
				var body = call( "ldev7087-openai", "one" );
				expect( body.model ).toBe( "gpt-mock" );
				expect( body ).notToHaveKey( "max_tokens" );
				expect( body ).notToHaveKey( "max_completion_tokens" );
			});

			it( "maxTokens, model and temperature are sent for this call", function() {
				var body = call( "ldev7087-openai", "one", { model: "gpt-other", temperature: 0.5, maxTokens: 1234 } );
				expect( body.model ).toBe( "gpt-other" );
				expect( body.temperature ).toBe( 0.5 );
				expect( body.max_tokens ).toBe( 1234 );
				expect( body ).notToHaveKey( "max_completion_tokens" );
				expect( body ).notToHaveKey( "maxTokens" );
			});

			it( "maxTokens replaces the value of the connection", function() {
				expect( call( "ldev7087-openai-custom", "one" ).max_tokens ).toBe( 99 );
				var body = call( "ldev7087-openai-custom", "one", { maxTokens: 5 } );
				expect( body.max_tokens ).toBe( 5 );
				expect( body ).notToHaveKey( "max_completion_tokens" );
			});
		});

		describe( "LDEV-7087 inquiryAISession options, Gemini", function() {

			it( "without options nothing changes", function() {
				variables.handler.reset();
				inquiryAISession( createAISession( name="ldev7087-gemini" ), "one" );
				var req = variables.handler.getRequests()[ 1 ];
				expect( req.path ).toInclude( "models/gemini-mock:" );
				expect( req.body.generationConfig ).notToHaveKey( "maxOutputTokens" );
			});

			it( "maxTokens, model and temperature are sent for this call", function() {
				variables.handler.reset();
				inquiryAISession( createAISession( name="ldev7087-gemini" ), "one", { model: "gemini-other", temperature: 0.4, maxTokens: 321 } );
				var req = variables.handler.getRequests()[ 1 ];
				expect( req.path ).toInclude( "models/gemini-other:" );
				expect( req.path ).notToInclude( "gemini-mock" );
				expect( req.body.generationConfig.temperature ).toBe( 0.4 );
				expect( req.body.generationConfig.maxOutputTokens ).toBe( 321 );
			});
		});

		describe( "LDEV-7087 the 3rd argument", function() {

			it( "a function is still the listener", function() {
				variables.handler.reset();
				var parts = [];
				var result = inquiryAISession( createAISession( name="ldev7087-claude" ), "one", function( part ) { arrayAppend( parts, part ); } );
				expect( result ).toBe( "Hello" );
				expect( parts ).notToBeEmpty();
				expect( variables.handler.getRequests()[ 1 ].body.stream ).toBeTrue();
			});

			it( "a struct can have the listener and the options", function() {
				variables.handler.reset();
				var parts = [];
				var result = inquiryAISession( createAISession( name="ldev7087-claude" ), "one", { listener: function( part ) { arrayAppend( parts, part ); }, maxTokens: 4321 } );
				expect( result ).toBe( "Hello" );
				expect( parts ).notToBeEmpty();
				var body = variables.handler.getRequests()[ 1 ].body;
				expect( body.stream ).toBeTrue();
				expect( body.max_tokens ).toBe( 4321 );
			});

			it( "an empty struct is the same as no options", function() {
				var body = call( "ldev7087-claude", "one", {} );
				expect( body.max_tokens ).toBe( 16000 );
				expect( body.stream ).toBeFalse();
			});

			it( "can be passed as named argument options", function() {
				variables.handler.reset();
				inquiryAISession( session=createAISession( name="ldev7087-claude" ), question="one", options={ maxTokens: 55 } );
				expect( variables.handler.getRequests()[ 1 ].body.max_tokens ).toBe( 55 );
			});

			it( "numbers as strings are accepted", function() {
				var body = call( "ldev7087-claude", "one", { maxTokens: "1500", temperature: "0.5" } );
				expect( body.max_tokens ).toBe( 1500 );
				expect( body.temperature ).toBe( 0.5 );
			});
		});

		describe( "LDEV-7087 invalid options", function() {

			it( "are refused and nothing is sent", function() {
				var cases = [
					{ opts: { maxTokens: 0 }, name: "maxTokens" },
					{ opts: { maxTokens: -5 }, name: "maxTokens" },
					{ opts: { maxTokens: 1.5 }, name: "maxTokens" },
					{ opts: { maxTokens: "abc" }, name: "maxTokens" },
					{ opts: { maxTokens: true }, name: "maxTokens" },
					{ opts: { temperature: 1.5 }, name: "temperature" },
					{ opts: { temperature: -0.1 }, name: "temperature" },
					{ opts: { temperature: "hot" }, name: "temperature" },
					{ opts: { model: "has space" }, name: "model" },
					{ opts: { model: "a?b=c" }, name: "model" },
					{ opts: { model: "a##b" }, name: "model" },
					{ opts: { model: "%2e%2e" }, name: "model" },
					{ opts: { model: "   " }, name: "model" },
					{ opts: { listener: "nope" }, name: "listener" },
					{ opts: { maxToken: 5 }, name: "maxToken" }
				];
				variables.handler.reset();
				var sess = createAISession( name="ldev7087-claude" );
				for ( var c in cases ) {
					var caught = {};
					try {
						inquiryAISession( sess, "one", c.opts );
					}
					catch ( any e ) {
						caught = e;
					}
					expect( caught ).toHaveKey( "message", "no error for #serializeJSON( c.opts )#" );
					expect( caught.message ).toInclude( c.name );
				}
				expect( variables.handler.getRequests() ).toBeEmpty();
			});

			it( "an unsupported option lists the supported ones", function() {
				var caught = {};
				try {
					inquiryAISession( createAISession( name="ldev7087-claude" ), "one", { topP: 0.5 } );
				}
				catch ( any e ) {
					caught = e;
				}
				expect( caught ).toHaveKey( "message" );
				expect( caught.message ).toInclude( "topP" );
				expect( caught.message ).toInclude( "maxTokens" );
			});
		});
	}

	/** runs one inquiry with a new session and returns the body of the request that was sent to the provider */
	private struct function call( required string name, required any question, any options ) {
		variables.handler.reset();
		var sess = createAISession( name=arguments.name );
		if ( isNull( arguments.options ) ) inquiryAISession( sess, arguments.question );
		else inquiryAISession( sess, arguments.question, arguments.options );
		var requests = variables.handler.getRequests();
		expect( requests ).toHaveLength( 1 );
		return requests[ 1 ].body;
	}

	private function createConnection( required string name, required string class, required struct custom ) {
		admin
			action="updateAIConnection"
			type="server"
			password="#server.SERVERADMINPASSWORD#"
			name="#arguments.name#"
			class="#arguments.class#"
			custom="#arguments.custom#";
	}
}
