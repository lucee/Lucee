component extends="org.lucee.cfml.test.LuceeTestCase" {

	variables.adminRoot = "/admin/";
	variables.adminPage = "index.cfm";
	variables.cookies = {};

	variables.engineClass = "lucee.runtime.ai.openai.OpenAIEngine";
	variables.deadUrl = "http://127.0.0.1:1/v1";

	variables.aiCfg = {
		// quoted url, the species from the ticket: parses nowhere, vanishes today
		bad: { name: "ldev7178bad", url: '"https://opencode.ai/inference/openai/v1/' },
		// Gemini engine with the same quoted url: the eager gemini url parse at save, the validator prerequisite
		geminiBad: { name: "ldev7178gemini", "class": "lucee.runtime.ai.google.GeminiEngine", url: '"https://opencode.ai/inference/openai/v1/', model: "gemini-2.0-flash", apikey: "local-only" },
		// 8.0 resolves the model lazily (LDEV-6618), so a model-less connection is not broken at init; Gemini type=other with no url passes save (url absent) but fails init
		dead: { name: "ldev7178dead", type: "other", "class": "lucee.runtime.ai.google.GeminiEngine" },
		// dead url + explicit model: no init I/O, loads offline
		fixed: { name: "ldev7178fixed", url: "#variables.deadUrl#", model: "gpt-4o" },
		tempAbc: { name: "ldev7178temp", url: "#variables.deadUrl#", model: "gpt-4o", temperature: "abc" },
		tempFive: { name: "ldev7178temp", url: "#variables.deadUrl#", model: "gpt-4o", temperature: 5 },
		tempStr: { name: "ldev7178temp", url: "#variables.deadUrl#", model: "gpt-4o", temperature: "0.5" },
		badCharset: { name: "ldev7178charset", url: "#variables.deadUrl#", model: "gpt-4o", charset: "foo bar" },
		badClass: { name: "ldev7178badclass", "class": "com.acme.NoSuchEngine", url: "#variables.deadUrl#", model: "gpt-4o" },
		// LDEV-6528 token limits: invalid at save on 8.0 (AITokenLimits.read in updateAIConnection)
		badtoken: { name: "ldev7178badtoken", url: "#variables.deadUrl#", model: "gpt-4o", maxTokensPerSession: "abc", expect: "maxTokensPerSession has to be" },
		badaction: { name: "ldev7178badaction", url: "#variables.deadUrl#", model: "gpt-4o", maxTokensPerSession: 10, tokenLimitAction: "ignore", expect: "tokenLimitAction has to be" },
		badthresh: { name: "ldev7178badthresh", url: "#variables.deadUrl#", model: "gpt-4o", maxTokensPerSession: 10, tokenWarningThreshold: "high", expect: "tokenWarningThreshold has to be" }
	};

	function afterAll() {
		structDelete( server, "TEST7178_flake_ai_provider" );
	}

	function run( testResults, testBox ) {
		setup();
		describe( "broken configs are refused at save: named, nothing written, valid ones pass even with the server down", function() {

			it( "save rejects an invalid url with a named, cause-chained error and writes nothing", function() {
				var before = connectionNames();
				var thrown = false;
				var c;
				var depth = 0;
				try {
					saveConnection( variables.aiCfg.bad );
				} catch ( any e ) {
					thrown = true;
					expect( e.message ).toInclude( "AI connection [ldev7178bad] property [url]" );
					c = e;
					while ( structKeyExists( c, "cause" ) && !isNull( c.cause ) && c.cause NEQ c && depth LT 10 ) {
						c = c.cause;
						depth++;
					}
					expect( depth GT 0 ).toBeTrue();
					expect( c.message ).toInclude( "Illegal character" );
				}
				expect( thrown ).toBeTrue();
				expect( connectionNames() ).toBe( before );
			} );

			it( "save rejects an invalid gemini url with a named error", function() {
				expect( function() {
					saveConnection( variables.aiCfg.geminiBad );
				} ).toThrow( regex="AI connection \[ldev7178gemini\] property \[url\]" );
			} );

			it( "save rejects a non-numeric temperature", function() {
				expect( function() {
					saveConnection( variables.aiCfg.tempAbc );
				} ).toThrow( regex="AI connection \[ldev7178temp\] property \[temperature\]" );
			} );

			it( "save rejects an out-of-range temperature", function() {
				expect( function() {
					saveConnection( variables.aiCfg.tempFive );
				} ).toThrow( regex="AI connection \[ldev7178temp\] property \[temperature\]" );
			} );

			it( "save rejects an unsupported charset", function() {
				expect( function() {
					saveConnection( variables.aiCfg.badCharset );
				} ).toThrow( regex="AI connection \[ldev7178charset\] property \[charset\]" );
			} );


			it( "save accepts a numeric-string temperature", function() {
				saveConnection( variables.aiCfg.tempStr );
				expect( aiHas( variables.aiCfg.tempStr.name ) ).toBeTrue();
			} );

			it( "save rejects invalid token limits, named and cause-chained, writing nothing", function() {
				var before = connectionNames();
				var trio = [ variables.aiCfg.badtoken, variables.aiCfg.badaction, variables.aiCfg.badthresh ];
				for ( var i = 1; i LTE arrayLen( trio ); i++ ) {
					var thrown = false;
					var c;
					var depth = 0;
					try {
						saveConnection( trio[ i ] );
					} catch ( any e ) {
						thrown = true;
						expect( e.message ).toInclude( "AI connection [" & trio[ i ].name & "]" );
						expect( e.message ).toInclude( trio[ i ].expect );
						c = e;
						while ( structKeyExists( c, "cause" ) && !isNull( c.cause ) && c.cause NEQ c && depth LT 10 ) {
							c = c.cause;
							depth++;
						}
						expect( depth GT 0 ).toBeTrue();
					}
					expect( thrown ).toBeTrue();
				}
				expect( connectionNames() ).toBe( before );
			} );

			it( "save rejects a bad class with a named error", function() {
				expect( function() {
					saveConnection( variables.aiCfg.badClass );
				} ).toThrow( regex="AI connection \[ldev7178badclass\] cannot load class" );
			} );

			it( "save accepts a dead server when the model is explicit", function() {
				saveConnection( variables.aiCfg.fixed );
				expect( connectionNames() ).toInclude( "ldev7178fixed" );
				// explicit model means no init I/O: the connection loads offline
				expect( aiHas( "ldev7178fixed" ) ).toBeTrue();
			} );

			it( "the broken connection can be saved fixed and then loads", function() {
				local.fixedCfg = duplicate( variables.aiCfg.fixed );
				local.fixedCfg.name = variables.aiCfg.dead.name;
				saveConnection( local.fixedCfg );
				expect( aiHas( "ldev7178dead" ) ).toBeTrue();
			} );

		} );

	describe( "a broken connection fails at the source with its real error instead of vanishing", function() {

		it( "createAISession replays the recorded init error, named exactly once", function() {
			saveConnection( variables.aiCfg.dead );
			var thrown = false;
			var e;
			try {
				createAISession( variables.aiCfg.dead.name );
			} catch ( any e2 ) {
				thrown = true;
				e = e2;
			}
			expect( thrown ).toBeTrue();
			expect( e.message ).toInclude( "AI connection [ldev7178dead]" );
			var count = 0;
			var pos = find( "AI connection [", e.message );
			while ( pos GT 0 ) {
				count++;
				pos = find( "AI connection [", e.message, pos + 1 );
			}
			expect( count ).toBe( 1 );
			expect( e.message ).notToInclude( "does not exist in the ai pool" );
			expect( structKeyExists( e, "cause" ) ).toBeTrue();
		} );

	} );


		describe( title="the admin ai page keeps broken connections visible with their error instead of vanishing", skip=noAdmin(), body=function() {

			it( "the admin ai page loads with a broken connection present", function() {
				// seed the deadurl species: valid url, no model, nothing listening
				saveConnection( variables.aiCfg.dead );
				checkUrl( "index.cfm?action=services.ai", 200 );
				// the broken entry must not poison valid connections (the cascade this ticket fixes)
				expect( aiHas( variables.aiCfg.fixed.name ) ).toBeTrue();
			} );

			it( "the admin ai page lists the broken connection with its error", function() {
				local.body = checkUrl( "index.cfm?action=services.ai", 200 );
				expect( local.body ).toInclude( "ldev7178dead" );
				var namePos = findNoCase( ">" & variables.aiCfg.dead.name & "</td>", local.body );
				expect( namePos GT 0 ).toBeTrue();
				var rowEnd = findNoCase( "</tr>", local.body, namePos );
				var row = mid( local.body, namePos, ( rowEnd GT 0 ? rowEnd - namePos : 500 ) );
				expect( row ).toInclude( "property [url] is required when [type] is [other]" );
			} );

			it( "the fixed connection is listed without an error", function() {
				local.body = checkUrl( "index.cfm?action=services.ai", 200 );
				expect( local.body ).toInclude( "ldev7178fixed" );
				expect( local.body ).notToInclude( "AI connection [ldev7178fixed]" );
			} );

		} );

	describe( "the flaky custom provider surfaces real errors and self-heals", function() {

		it( "createSession fails with the provider's real, named error while flaking", function() {
			server.TEST7178_flake_ai_provider = "createSession";
			local.body = _internalRequest( template: createURI( "LDEV7178/flake.cfm" ) ).fileContent;
			expect( local.body ).toInclude( "AI connection [ldev7178flake]" );
			expect( local.body ).toInclude( "503" );
		} );

		it( "the same connection self-heals once the flag is cleared", function() {
			structDelete( server, "TEST7178_flake_ai_provider" );
			expect( _internalRequest( template: createURI( "LDEV7178/flake.cfm" ) ).fileContent ).toBe( "ok" );
		} );

	} );
	}

	private function setup() {
		variables.adminRoot = getAdminRoot();
		if ( len( variables.adminRoot ) ) login();
		cleanupConnections();
	}

	private string function getAdminRoot() {
		var adminRoot = server.system.environment.LUCEE_TEST_ADMIN_PATH ?: "";
		if ( len( adminRoot ) ) return adminRoot;
		for ( adminRoot in [ "/admin/", "/lucee/admin/" ] ) {
			if ( !isNull( getPageContext().getRelativePageSourceExisting( adminRoot & "index.cfm" ) ) ) return adminRoot;
		}
		return "";
	}

	private boolean function noAdmin() {
		return !len( getAdminRoot() );
	}

	private function saveConnection( required struct cfg ) {
		local.custom = duplicate( arguments.cfg );
		local.class = local.custom.class ?: variables.engineClass;
		structDelete( local.custom, "name" );
		structDelete( local.custom, "class" );
		structDelete( local.custom, "expect" );
		admin
			action="updateAIConnection"
			type="server"
			password="#request.SERVERADMINPASSWORD#"
			name="#arguments.cfg.name#"
			class="#local.class#"
			custom="#local.custom#";
	}

	// AdminPages.cfc pattern: internal admin login, cookie jar for later requests
	private function login() {
		local.loginResult = _internalRequest(
			template: variables.adminRoot & variables.adminPage,
			forms: {
				login_passwordserver: request.SERVERADMINPASSWORD,
				lang: "en",
				rememberMe: "s",
				submit: "submit"
			}
		);
		variables.cookies = {
			cfid: local.loginResult.session.cfid,
			cftoken: local.loginResult.session.cftoken
		};
	}

	private function checkUrl( required string page, required numeric statusCode ) {
		local.result = _internalRequest(
			template: variables.adminRoot & listFirst( page, "?" ),
			urls: listRest( page, "?" ) & "&rawError=true",
			cookies: variables.cookies
		);
		expect( local.result.status ).toBe( arguments.statusCode, variables.adminRoot & page & " returned status code: " & local.result.status );
		return local.result.fileContent;
	}

	private function connectionNames() {
		admin
			action="getAIConnections"
			type="server"
			password="#request.SERVERADMINPASSWORD#"
			returnVariable="local.conns";
		return local.conns.recordcount ? valueList( local.conns.name ) : "";
	}

	private function cleanupConnections() {
		for ( local.key in variables.aiCfg ) {
			try {
				admin
					action="removeAIConnection"
					type="server"
					password="#request.SERVERADMINPASSWORD#"
					name="#variables.aiCfg[ local.key ].name#";
			} catch ( any e ) {
				// may not exist
			}
		}
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & arguments.calledName;
	}
}