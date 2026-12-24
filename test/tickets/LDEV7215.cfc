component extends="org.lucee.cfml.test.LuceeTestCase" labels="debug" {

	function beforeAll() {
		variables.cfg = getPageContext().getConfig();
		variables.threadUtil = new java:lucee.runtime.thread.ThreadUtil();
		variables.purpose = "lucee.debug.modern";
		// /lucee serves Lucee's own context (archive or deployed context)
		variables.roots = [];
		// the test build runs against a core without the bundled lucee-context.lar, so /lucee has no archive and
		// debug/modern/*.cfm cannot be resolved; deploy the archive built by the build so the endpoint tests really run
		variables.larCopied = false;
		variables.contextLar = getPageContext().getConfig().getConfigDir() & "/context/lucee-context.lar";
		variables.buildLar = expandPath( "/test" ) & "/../temp/archive/lucee-context.lar";
		if ( !fileExists( variables.contextLar ) && fileExists( variables.buildLar ) ) {
			fileCopy( variables.buildLar, variables.contextLar );
			variables.larCopied = true;
		}
		if ( !isNull( getPageContext().getRelativePageSourceExisting( "/lucee/debug/modern/metrics.cfm" ) ) ) arrayAppend( variables.roots, "/lucee" );
		// every endpoint called by the debug/monitor overlay (admin/info/Info.cfc) that returns data
		variables.endpoints = {
			"metrics.cfm": { file: "debug/modern/metrics.cfm", marker: "cpuSystem" },
			"reference.cfm": { file: "debug/modern/reference.cfm", marker: "recipes" }
		};
	}

	function afterAll() {
		if ( variables.larCopied ?: false ) {
			try { fileDelete( variables.contextLar ); } catch ( any e ) {}
		}
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7215 test setup", function() {

			it( title="the /lucee context mapping is available, so the endpoint tests run", body=function() {
				expect( variables.roots ).notToBeEmpty( "/lucee/debug/modern/metrics.cfm cannot be resolved" );
			});

		});

		describe( "LDEV-7215 generateSignedToken() and verifySignedToken()", function() {

			it( title="a newly created token is valid", body=function() {
				var token = generateSignedToken();
				expect( token ).toMatch( "^[0-9]+\.[A-Za-z0-9_-]{43}$" );
				expect( verifySignedToken( token ) ).toBeTrue();
				// default lifetime is 15 minutes
				var expiry = val( listFirst( token, "." ) );
				expect( expiry - getTickCount() ).toBeBetween( 890000, 901000 );
			});

			it( title="a token is bound to its purpose", body=function() {
				var token = generateSignedToken( purpose="download" );
				expect( verifySignedToken( token, "download" ) ).toBeTrue();
				expect( verifySignedToken( token, "upload" ) ).toBeFalse();
				expect( verifySignedToken( token ) ).toBeFalse();
				expect( verifySignedToken( generateSignedToken(), "download" ) ).toBeFalse();
			});

			it( title="a token is bound to its secret", body=function() {
				var token = generateSignedToken( secret="secret-a" );
				expect( verifySignedToken( token, "", "secret-a" ) ).toBeTrue();
				expect( verifySignedToken( token, "", "secret-b" ) ).toBeFalse();
				expect( verifySignedToken( token ) ).toBeFalse();
				expect( verifySignedToken( generateSignedToken(), "", "secret-a" ) ).toBeFalse();
			});

			it( title="a missing or empty token is not valid", body=function() {
				expect( verifySignedToken( "" ) ).toBeFalse();
			});

			it( title="a token with a tampered signature or expiry is not valid", body=function() {
				var token = generateSignedToken();
				expect( verifySignedToken( tamperSignature( token ) ) ).toBeFalse();
				expect( verifySignedToken( tamperExpiry( token ) ) ).toBeFalse();
			});

			it( title="an expired token is not valid", body=function() {
				var token = generateSignedToken( timeout=1 );
				expect( verifySignedToken( token ) ).toBeTrue();
				sleep( 2500 );
				expect( verifySignedToken( token ) ).toBeFalse();
			});

			it( title="a malformed token is not valid", body=function() {
				for ( var bad in [ "abc", ".", "123.", ".abc", "123.abc.def", "-1.abc", "99999999999999999999.abc", repeatString( "a", 5000 ) ] ) {
					expect( verifySignedToken( bad ) ).toBeFalse( "token [#left( bad, 80 )#] was accepted" );
				}
			});

			it( title="an invalid timeout throws", body=function() {
				for ( var bad in [ 0, -1, "abc" ] ) {
					var thrown = false;
					try {
						generateSignedToken( timeout=bad );
					}
					catch ( any e ) {
						thrown = true;
					}
					expect( thrown ).toBeTrue( "timeout [#bad#] was accepted" );
				}
			});

			it( title="purposes starting with lucee. are reserved for Lucee's own templates", body=function() {
				for ( var p in [ "lucee.debug.modern", "LUCEE.other" ] ) {
					var thrown = false;
					try {
						generateSignedToken( purpose=p );
					}
					catch ( any e ) {
						thrown = true;
					}
					expect( thrown ).toBeTrue( "generateSignedToken accepted reserved purpose [#p#]" );

					thrown = false;
					try {
						verifySignedToken( "1.a", p );
					}
					catch ( any e ) {
						thrown = true;
					}
					expect( thrown ).toBeTrue( "verifySignedToken accepted reserved purpose [#p#]" );
				}
				// similar purposes that do not start with the prefix are fine
				expect( verifySignedToken( generateSignedToken( "lucee" ), "lucee" ) ).toBeTrue();
			});

		});

		for ( var epName in [ "metrics.cfm", "reference.cfm" ] ) {
			describe( "LDEV-7215 /lucee/debug/modern/#epName# requires a valid token", function() {

				it( title="a POST without a token returns 403 and no data", body=function() {
					for ( var root in variables.roots ) {
						var res = request( root, epName, "POST" );
						expect( res.status ).toBe( 403, root & ": " & res.body );
						expect( res.body ).notToInclude( variables.endpoints[ epName ].marker );
					}
				} );

				it( title="a GET without a token returns 403 and no data", body=function() {
					for ( var root in variables.roots ) {
						var res = request( root, epName, "GET" );
						expect( res.status ).toBe( 403, root & ": " & res.body );
						expect( res.body ).notToInclude( variables.endpoints[ epName ].marker );
					}
				} );

				it( title="an invalid, tampered or malformed token returns 403 and no data", body=function() {
					var token = overlayToken();
					var badTokens = [ "abc", tamperSignature( token ), tamperExpiry( token ), generateSignedToken(), generateSignedToken( purpose="other" ), token & "x", repeatString( "a", 5000 ) ];
					for ( var root in variables.roots ) {
						for ( var bad in badTokens ) {
							var res = request( root, epName, "POST", bad );
							expect( res.status ).toBe( 403, "#root# token [#left( bad, 80 )#]: #res.body#" );
							expect( res.body ).notToInclude( variables.endpoints[ epName ].marker );

							var resForm = request( root, epName, "POST", "", [ bad ] );
							expect( resForm.status ).toBe( 403, "#root# form token [#left( bad, 80 )#]: #resForm.body#" );
						}
					}
				} );

				it( title="a token passed more than once as form field returns 403 instead of an error", body=function() {
					for ( var root in variables.roots ) {
						var res = request( root, epName, "POST", "", [ overlayToken(), "x" ] );
						expect( res.status ).toBe( 403, root & ": " & res.body );
						expect( res.body ).notToInclude( variables.endpoints[ epName ].marker );
					}
				} );

				it( title="a valid token in the request header returns 200 with the data and a refreshed token", body=function() {
					for ( var root in variables.roots ) {
						var res = request( root, epName, "GET", overlayToken() );
						expect( res.status ).toBe( 200, root & ": " & res.body );
						expect( res.body ).toInclude( variables.endpoints[ epName ].marker );
						expect( len( res.refreshed ) ).toBeGT( 0, root & ": no refreshed token header" );

						// the refreshed token works for the next request
						var next = request( root, epName, "POST", res.refreshed );
						expect( next.status ).toBe( 200, root & ": " & next.body );
					}
				} );

				it( title="a valid token in the form field returns 200 with the data and a refreshed token", body=function() {
					for ( var root in variables.roots ) {
						var res = request( root, epName, "POST", "", [ overlayToken() ] );
						expect( res.status ).toBe( 200, root & ": " & res.body );
						expect( res.body ).toInclude( variables.endpoints[ epName ].marker );
						expect( len( res.refreshed ) ).toBeGT( 0, root & ": no refreshed token header" );
					}
				} );

			});
		}

		describe( "LDEV-7215 context source mapping is not treated as Lucee's own templates", function() {

			it( title="metrics.cfm and reference.cfm served from the /context source mapping reject even an overlay token", body=function() {
				for ( var root in [ "/context" ] ) {
					if ( isNull( getPageContext().getRelativePageSourceExisting( root & "/debug/modern/metrics.cfm" ) ) ) continue;
					for ( var epName in [ "metrics.cfm", "reference.cfm" ] ) {
						var res = request( root, epName, "GET", overlayToken() );
						expect( res.status ).toBe( 403, root & "/" & epName & ": " & res.body );
					}
				}
			});

		});

		describe( "LDEV-7215 the debug/monitor overlay (admin/info/Info.cfc) creates and sends the token", function() {

			it( title="the overlay contains a token that is accepted by metrics.cfm and reference.cfm and sends it with every request", body=function() {
				var token = overlayToken();
				expect( token ).toMatch( "^[0-9]+\.[A-Za-z0-9_-]{43}$" );
				// the token is bound to the reserved purpose, application code cannot verify it
				expect( verifySignedToken( token ) ).toBeFalse();

				var html = renderOverlay();
				// every XHR call in the overlay goes through ldSend, which adds the token header
				expect( arrayLen( reMatch( "xhttp\.send\(", html ) ) ).toBe( 1, "an XHR call in the overlay does not use ldSend" );
				expect( arrayLen( reMatch( "ldSend\(xhttp", html ) ) - 1 ).toBe( 5, "not every XHR call uses ldSend" );
				expect( html ).toInclude( '"/lucee/debug/modern/metrics.cfm"' );
				expect( html ).notToInclude( '"	/lucee/debug/modern/metrics.cfm"' );
				expect( html ).notToInclude( "MetricToken::" );
			});

		});

		describe( "LDEV-7215 signed tokens work when direct Java access is disabled", function() {

			it( title="generateSignedToken(), verifySignedToken() and the overlay endpoints work with direct_java_access=false", body=function() {
				var adminPassword = request.SERVERADMINPASSWORD ?: server.SERVERADMINPASSWORD ?: "";
				var previous = "";
				admin action="getDefaultSecurityManager" type="server" password=adminPassword returnVariable="previous";
				try {
					admin action="updateDefaultSecurityManager" type="server" password=adminPassword attributeCollection=previous direct_java_access=false;

					// direct Java access is really disabled
					var blocked = false;
					try {
						var sys = createObject( "java", "java.lang.System" );
					}
					catch ( any e ) {
						blocked = true;
					}
					expect( blocked ).toBeTrue( "direct Java access is still enabled" );

					var token = generateSignedToken( purpose="dja", secret="s" );
					expect( verifySignedToken( token, "dja", "s" ) ).toBeTrue();
					expect( verifySignedToken( token, "dja" ) ).toBeFalse();

					// the test helpers use Java themselves, so the overlay and the endpoints are called without Java here
					var show = { debug: true, doc: true, metric: true, test: false };
					var info = new "lucee-server.admin.info.Info"();
					savecontent variable="local.html" {
						info.info( show=show );
					}
					var m = reFind( 'var ldMetricToken = "([^"]*)";', local.html, 1, true );
					expect( arrayLen( m.pos ) >= 2 ).toBeTrue( "no token found in the overlay" );
					var overlay = replace( mid( local.html, m.pos[ 2 ], m.len[ 2 ] ), "\", "", "all" );
					expect( reFind( "^[0-9]+\.[A-Za-z0-9_-]{43}$", overlay ) ).toBe( 1, "overlay token [" & overlay & "]" );

					for ( var root in variables.roots ) {
						for ( var epName in [ "metrics.cfm", "reference.cfm" ] ) {
							var path = root & "/" & variables.endpoints[ epName ].file;
							var res = _internalRequest( template=path, method="GET", headers={ "X-Lucee-Metric-Token": overlay } );
							expect( res.status_code ).toBe( 200, path & ": " & res.filecontent );
							// findNoCase instead of toInclude(): when toInclude() fails, TestBox builds its message with target.toString(), which fails with direct Java access disabled
							expect( findNoCase( variables.endpoints[ epName ].marker, res.filecontent ) > 0 ).toBeTrue( path & " did not return the expected data" );
							expect( reFind( "^[0-9]+\.[A-Za-z0-9_-]{43}$", "" & ( res.headers[ "X-Lucee-Metric-Token" ] ?: "" ) ) ).toBe( 1, path & " did not refresh the token" );
							var viaForm = _internalRequest( template=path, method="POST", forms={ token: overlay } );
							expect( viaForm.status_code ).toBe( 200, path & " (form): " & viaForm.filecontent );
							var denied = _internalRequest( template=path, method="GET" );
							expect( denied.status_code ).toBe( 403, path & ": " & denied.filecontent );
							var wrong = _internalRequest( template=path, method="GET", headers={ "X-Lucee-Metric-Token": generateSignedToken() } );
							expect( wrong.status_code ).toBe( 403, path & ": " & wrong.filecontent );
						}
					}
				}
				finally {
					if ( isStruct( previous ) ) {
						admin action="updateDefaultSecurityManager" type="server" password=adminPassword attributeCollection=previous;
					}
					else {
						admin action="updateDefaultSecurityManager" type="server" password=adminPassword file="all" direct_java_access=true;
					}
				}
			});

		});
	}

	private string function tamperSignature( required string token ) {
		var dot = find( ".", arguments.token );
		var sig = mid( arguments.token, dot + 1, len( arguments.token ) );
		var first = left( sig, 1 );
		return left( arguments.token, dot ) & ( first == "A" ? "B" : "A" ) & mid( sig, 2, len( sig ) );
	}

	private string function tamperExpiry( required string token ) {
		var dot = find( ".", arguments.token );
		return ( val( left( arguments.token, dot - 1 ) ) + 60000 ) & mid( arguments.token, dot, len( arguments.token ) );
	}

	private string function overlayToken() {
		var html = renderOverlay();
		var m = reFind( 'var ldMetricToken = "([^"]*)";', html, 1, true );
		if ( arrayLen( m.pos ) < 2 ) throw "no token found in the overlay: " & left( html, 500 );
		return replace( mid( html, m.pos[ 2 ], m.len[ 2 ] ), "\", "", "all" );
	}

	// runs an endpoint as its own web request (onlyTopLevel=true) in a fresh page context
	private struct function request( required string root, required string endpoint, required string method, string headerToken = "", array formTokens = [] ) {
		var path = arguments.root & "/" & variables.endpoints[ arguments.endpoint ].file;
		var out = new java:java.io.ByteArrayOutputStream();
		var headers = [ new java:lucee.commons.lang.Pair( "Content-Type", "application/x-www-form-urlencoded" ) ];
		if ( len( arguments.headerToken ) ) arrayAppend( headers, new java:lucee.commons.lang.Pair( "X-Lucee-Metric-Token", arguments.headerToken ) );
		// form fields are read from the request body
		var reqBody = charsetDecode( "", "UTF-8" );
		if ( arrayLen( arguments.formTokens ) ) {
			var parts = [];
			for ( var t in arguments.formTokens ) arrayAppend( parts, "token=" & encodeForURL( t ) );
			reqBody = charsetDecode( arrayToList( parts, "&" ), "UTF-8" );
		}
		var _pc = variables.threadUtil.createPageContext(
			variables.cfg, out, "localhost", path, "",
			javacast( "null", "" ), headers, reqBody, javacast( "null", "" ), javacast( "null", "" ),
			false, javacast( "long", 20000 ), javacast( "null", "" ), arguments.method
		);
		try {
			_pc.executeCFML( path, true, true );
		}
		catch ( any e ) {
			// abort after cfheader/cfcontent ends the request
			if ( !findNoCase( "abort", e.type ?: "" ) && !findNoCase( "abort", e.getClass().getName() ) ) rethrow;
		}
		finally {
			try { _pc.getOut().flush(); } catch ( any e ) {}
		}
		var rsp = _pc.getHttpServletResponse();
		var result = {
			status: rsp.getStatus(),
			body: out.toString( "UTF-8" ),
			refreshed: rsp.getHeader( "X-Lucee-Metric-Token" ) ?: ""
		};
		variables.cfg.getFactory().releaseLuceePageContext( _pc, true );
		return result;
	}

	// renders the debug/monitor overlay with debugging, documentation and metrics shown
	private string function renderOverlay() {
		var out = new java:java.io.ByteArrayOutputStream();
		var _pc = variables.threadUtil.createPageContext(
			variables.cfg, out, "localhost", "/index.cfm", "",
			javacast( "null", "" ), javacast( "null", "" ), javacast( "null", "" ), javacast( "null", "" ), javacast( "null", "" ),
			false, javacast( "long", 20000 )
		);
		try {
			var show = { debug: true, doc: true, metric: true, test: false };
			var info = new "lucee-server.admin.info.Info"();
			savecontent variable="local.html" {
				info.info( show=show );
			}
			return local.html;
		}
		finally {
			variables.cfg.getFactory().releaseLuceePageContext( _pc, true );
		}
	}

}
