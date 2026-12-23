component extends="org.lucee.cfml.test.LuceeTestCase" labels="debug" {

	function beforeAll() {
		// the class reference gives access to the static methods without creating an instance
		variables.metricToken = createObject( "java", "lucee.runtime.debug.MetricToken" );
		variables.cfg = getPageContext().getConfig();
		variables.threadUtil = new java:lucee.runtime.thread.ThreadUtil();
		// the CI build maps the context source to /context/, a plain jar serves it from /lucee/ (archive)
		variables.root = "/lucee";
		for ( var r in [ "/context", "/lucee" ] ) {
			if ( !isNull( getPageContext().getRelativePageSourceExisting( r & "/debug/modern/metrics.cfm" ) ) ) { variables.root = r; break; }
		}
		// every endpoint called by the debug/monitor overlay (admin/info/Info.cfc) that returns data
		variables.endpoints = {
			"metrics.cfm": { file: "debug/modern/metrics.cfm", marker: "cpuSystem" },
			"reference.cfm": { file: "debug/modern/reference.cfm", marker: "recipes" }
		};
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7215 metric token helper", function() {

			it( title="a newly created token is valid", body=function() {
				var token = variables.metricToken.create();
				expect( token ).toMatch( "^[0-9]+\.[A-Za-z0-9_-]{43}$" );
				expect( variables.metricToken.isValid( token ) ).toBeTrue();
			});

			it( title="a missing or empty token is not valid", body=function() {
				expect( variables.metricToken.isValid( javacast( "null", "" ) ) ).toBeFalse();
				expect( variables.metricToken.isValid( "" ) ).toBeFalse();
			});

			it( title="a token with a tampered signature or expiry is not valid", body=function() {
				var token = variables.metricToken.create();
				expect( variables.metricToken.isValid( tamperSignature( token ) ) ).toBeFalse();
				expect( variables.metricToken.isValid( tamperExpiry( token ) ) ).toBeFalse();
			});

			it( title="an expired token is not valid", body=function() {
				expect( variables.metricToken.isValid( expiredToken() ) ).toBeFalse();
			});

			it( title="a malformed token is not valid", body=function() {
				for ( var bad in [ "abc", ".", "123.", ".abc", "123.abc.def", "-1.abc", "99999999999999999999.abc" ] ) {
					expect( variables.metricToken.isValid( bad ) ).toBeFalse( "token [#bad#] was accepted" );
				}
			});

		});

		for ( var epName in [ "metrics.cfm", "reference.cfm" ] ) {
			describe( "LDEV-7215 /lucee/debug/modern/#epName# requires a valid token", function() {

				it( title="a POST without a token returns 403 and no data", body=function() {
					var res = request( epName, "POST" );
					expect( res.status ).toBe( 403, res.body );
					expect( res.body ).notToInclude( variables.endpoints[ epName ].marker );
				} );

				it( title="a GET without a token returns 403 and no data", body=function() {
					var res = request( epName, "GET" );
					expect( res.status ).toBe( 403, res.body );
					expect( res.body ).notToInclude( variables.endpoints[ epName ].marker );
				} );

				it( title="an invalid, tampered, expired or malformed token returns 403 and no data", body=function() {
					var token = variables.metricToken.create();
					var badTokens = [ "abc", tamperSignature( token ), tamperExpiry( token ), expiredToken(), token & "x", repeatString( "a", 5000 ) ];
					for ( var bad in badTokens ) {
						var res = request( epName, "POST", bad );
						expect( res.status ).toBe( 403, "token [#left( bad, 80 )#]: #res.body#" );
						expect( res.body ).notToInclude( variables.endpoints[ epName ].marker );

						var resForm = request( epName, "POST", "", [ bad ] );
						expect( resForm.status ).toBe( 403, "form token [#left( bad, 80 )#]: #resForm.body#" );
					}
				} );

				it( title="a token passed more than once as form field returns 403 instead of an error", body=function() {
					var res = request( epName, "POST", "", [ variables.metricToken.create(), "x" ] );
					expect( res.status ).toBe( 403, res.body );
					expect( res.body ).notToInclude( variables.endpoints[ epName ].marker );
				} );

				it( title="a valid token in the request header returns 200 with the data and a refreshed token", body=function() {
					var res = request( epName, "GET", variables.metricToken.create() );
					expect( res.status ).toBe( 200, res.body );
					expect( res.body ).toInclude( variables.endpoints[ epName ].marker );
					expect( len( res.refreshed ) ).toBeGT( 0, "no refreshed token header" );
					expect( variables.metricToken.isValid( res.refreshed ) ).toBeTrue();

					// the refreshed token works for the next request
					var next = request( epName, "POST", res.refreshed );
					expect( next.status ).toBe( 200, next.body );
				} );

				it( title="a valid token in the form field returns 200 with the data and a refreshed token", body=function() {
					var res = request( epName, "POST", "", [ variables.metricToken.create() ] );
					expect( res.status ).toBe( 200, res.body );
					expect( res.body ).toInclude( variables.endpoints[ epName ].marker );
					expect( variables.metricToken.isValid( res.refreshed ) ).toBeTrue();
				} );

			});
		}

		describe( "LDEV-7215 the debug/monitor overlay (admin/info/Info.cfc) creates and sends the token", function() {

			it( title="the overlay contains a valid token and sends it with every request to metrics.cfm and reference.cfm", body=function() {
				var html = renderOverlay();
				var m = reFind( 'var ldMetricToken = "([^"]*)";', html, 1, true );
				expect( arrayLen( m.pos ) ).toBeGTE( 2, "no token found in the overlay" );
				var token = replace( mid( html, m.pos[ 2 ], m.len[ 2 ] ), "\", "", "all" );
				expect( variables.metricToken.isValid( token ) ).toBeTrue( "token in overlay is not valid: [#token#]" );

				// every XHR call in the overlay goes through ldSend, which adds the token header
				expect( arrayLen( reMatch( "xhttp\.send\(", html ) ) ).toBe( 1, "an XHR call in the overlay does not use ldSend" );
				var calls = reMatchNoCase( 'xhttp\.open\(\s*"(GET|POST)",\s*"/lucee/debug/modern/[^"]+"', html );
				expect( arrayLen( calls ) ).toBeGTE( 4 );
				expect( arrayLen( reMatch( "ldSend\(xhttp", html ) ) - 1 ).toBe( 5, "not every XHR call uses ldSend" );
				expect( html ).toInclude( '"/lucee/debug/modern/metrics.cfm"' );
				expect( html ).notToInclude( '"	/lucee/debug/modern/metrics.cfm"' );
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

	// creates a token that expired a minute ago through the package private create(long)
	private string function expiredToken() {
		var m = variables.metricToken.getClass().getDeclaredMethod( "create", [ createObject( "java", "java.lang.Long" ).TYPE ] );
		m.setAccessible( true );
		return m.invoke( javacast( "null", "" ), [ javacast( "long", getTickCount() - 60000 ) ] );
	}

	// runs an endpoint as its own web request (onlyTopLevel=true) in a fresh page context
	private struct function request( required string endpoint, required string method, string headerToken = "", array formTokens = [] ) {
		var path = variables.root & "/" & variables.endpoints[ arguments.endpoint ].file;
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
