component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function beforeAll() {
		variables.docRoot = getDocRoot();
		variables.adminRoot = getAdminRoot();
		variables.compName = "ldev7094pkg.Ldev7094Sample";
		variables.dir = getTempDirectory() & "ldev7094-" & createUUID() & "/";
		directoryCreate( dir & "ldev7094pkg", true );
		fileWrite( dir & "ldev7094pkg/Ldev7094Sample.cfc", 'component hint="ldev7094 sample" {
	server.ldev7094Counter = ( server.ldev7094Counter ?: 0 ) + 1;
	private function ldev7094Private() {}
}' );
		// a larger mapping for the timing check
		variables.bulkFiles = 0;
		for ( var d = 1; d <= 100; d++ ) {
			var sub = dir & "ldev7094bulk/p#d#/";
			directoryCreate( sub, true );
			for ( var f = 1; f <= 30; f++ ) {
				fileWrite( sub & "C#f#.cfc", "component {}" );
				variables.bulkFiles++;
			}
		}
		// the doc pages include /lucee/admin/resources/text.cfm, the CI build has the admin source under /admin/ only
		variables.addedAdminMapping = false;
		if ( len( docRoot ) && len( adminRoot ) && adminRoot != "/lucee/admin/"
				&& isNull( getPageContext().getRelativePageSourceExisting( "/lucee/admin/resources/text.cfm" ) ) ) {
			admin action="updateMapping" type="server" password=server.SERVERADMINPASSWORD
				virtual="/lucee/admin" physical=expandPath( adminRoot ) archive="" primary="physical" toplevel="true" trusted="no";
			variables.addedAdminMapping = true;
		}
		if ( len( docRoot ) ) {
			admin action="updateComponentMapping" type="server" password=server.SERVERADMINPASSWORD
				virtual="/ldev7094" physical=dir archive="" primary="physical" inspect="";
		}
	}

	function afterAll() {
		if ( len( docRoot ) ) {
			admin action="removeComponentMapping" type="server" password=server.SERVERADMINPASSWORD virtual="/ldev7094";
		}
		if ( variables.addedAdminMapping ?: false ) {
			admin action="removeMapping" type="server" password=server.SERVERADMINPASSWORD virtual="/lucee/admin";
		}
		if ( directoryExists( dir ) ) directoryDelete( dir, true );
		structDelete( server, "ldev7094Counter" );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7094 /lucee/doc component list and admin settings", function() {

			it( title="the components page lists Lucee's own components only without an admin login", skip=noDoc(), body=function( currentSpec ) {
				var r = _internalRequest( template: docRoot & "components.cfm", cookies: {} );
				expect( r.status ).toBe( 200 );
				expect( r.fileContent ).toInclude( "org.lucee.cfml.Query" );
				expect( r.fileContent ).notToInclude( "ldev7094pkg" );
				expect( r.fileContent ).notToInclude( "ldev7094bulk" );
			});

			it( title="the item page does not load a custom component without an admin login", skip=noDoc(), body=function( currentSpec ) {
				var before = server.ldev7094Counter ?: 0;
				var r = _internalRequest( template: docRoot & "components.cfm", urls: { item: compName }, cookies: {} );
				expect( r.status ).toBe( 200 );
				expect( r.fileContent ).notToInclude( "ldev7094Private" );
				expect( server.ldev7094Counter ?: 0 ).toBe( before );
			});

			it( title="the item page still shows Lucee's own components without an admin login", skip=noDoc(), body=function( currentSpec ) {
				var r = _internalRequest( template: docRoot & "components.cfm", urls: { item: "org.lucee.cfml.Query" }, cookies: {} );
				expect( r.status ).toBe( 200 );
				expect( r.fileContent ).toInclude( "org.lucee.cfml.Query" );
			});

			it( title="an admin session with a wrong password does not unlock the full list", skip=noDocOrAdmin(), body=function( currentSpec ) {
				var login = adminLogin();
				var cookies = { cfid: login.cfid, cftoken: login.cftoken };
				// the admin only checks the password on its own requests, so put a wrong one into its session
				var adminSession = getPageContext().getCFMLFactory().getScopeContext().getExistingCFSessionScope( "webadmin" & server.lucee.version, login.cfid );
				expect( isNull( adminSession ) ).toBeFalse();
				expect( structKeyExists( adminSession, "passwordServer" ) ).toBeTrue();
				adminSession.passwordServer = "wrong-" & createUUID();
				var r = _internalRequest( template: docRoot & "components.cfm", cookies: cookies );
				expect( r.status ).toBe( 200 );
				expect( r.fileContent ).notToInclude( "ldev7094pkg" );
			});

			it( title="with an admin login the components page lists the components of all mappings", skip=noDocOrAdmin(), body=function( currentSpec ) {
				var login = adminLogin();
				var cookies = { cfid: login.cfid, cftoken: login.cftoken };
				var start = getTickCount();
				var r = _internalRequest( template: docRoot & "components.cfm", cookies: cookies );
				var firstMs = getTickCount() - start;
				expect( r.status ).toBe( 200 );
				expect( r.fileContent ).toInclude( compName );

				// the list is cached, a second view does not walk the mappings again
				start = getTickCount();
				r = _internalRequest( template: docRoot & "components.cfm", cookies: cookies );
				var secondMs = getTickCount() - start;
				expect( r.fileContent ).toInclude( compName );
				systemOutput( "LDEV-7094 components page with #bulkFiles# extra files: first #firstMs#ms, cached #secondMs#ms", true );

				var before = server.ldev7094Counter ?: 0;
				r = _internalRequest( template: docRoot & "components.cfm", urls: { item: compName }, cookies: cookies );
				expect( r.status ).toBe( 200 );
				expect( r.fileContent ).toInclude( "ldev7094Private" );
				expect( server.ldev7094Counter ?: 0 ).toBeGT( before );
			});

			it( title="asset and other page requests do not build the component list", skip=noDoc(), body=function( currentSpec ) {
				// what walking the mappings costs, the old code did this for every request
				var start = getTickCount();
				directoryList( path: dir, recurse: true, listInfo: "query", type: "file" );
				var walkMs = getTickCount() - start;

				var runs = 10;
				start = getTickCount();
				for ( var i = 1; i <= runs; i++ ) {
					var r = _internalRequest( template: docRoot & "assets/css/base.min.css.cfm", cookies: {} );
				}
				var assetMs = ( getTickCount() - start ) / runs;
				expect( r.status ).toBe( 200 );

				start = getTickCount();
				for ( var i = 1; i <= runs; i++ ) {
					var p = _internalRequest( template: docRoot & "index.cfm", cookies: {} );
				}
				var pageMs = ( getTickCount() - start ) / runs;
				expect( p.status ).toBe( 200 );
				expect( p.fileContent ).notToInclude( "org.lucee.cfml.Query" );

				systemOutput( "LDEV-7094 walking the mappings: #walkMs#ms, asset request: #assetMs#ms, index page: #pageMs#ms (avg of #runs#)", true );
				expect( assetMs ).toBeLT( 1000 );
			});

			it( title="asset requests do not create a session", skip=noDoc(), body=function( currentSpec ) {
				var r = _internalRequest( template: docRoot & "assets/js/base.min.js.cfm", cookies: {} );
				expect( r.status ).toBe( 200 );
				expect( structKeyExists( r, "session" ) ).toBeFalse();
			});

			it( title="with the administrator turned off the docs return 404", skip=noDoc(), body=function( currentSpec ) {
				var sys = createObject( "java", "java.lang.System" );
				var envValue = server.system.environment.LUCEE_ADMIN_ENABLED ?: "";
				if ( len( envValue ) ) return; // an env var wins over the system property, nothing to test here
				var old = sys.getProperty( "lucee.admin.enabled" );
				try {
					sys.setProperty( "lucee.admin.enabled", "false" );
					var r = _internalRequest( template: docRoot & "index.cfm", cookies: {} );
					expect( r.status ).toBe( 404 );
					expect( trim( r.fileContent ) ).toBe( "" );
					r = _internalRequest( template: docRoot & "components.cfm", cookies: {} );
					expect( r.status ).toBe( 404 );
					r = _internalRequest( template: docRoot & "assets/css/base.min.css.cfm", cookies: {} );
					expect( r.status ).toBe( 404 );
				}
				finally {
					if ( isNull( old ) ) sys.clearProperty( "lucee.admin.enabled" );
					else sys.setProperty( "lucee.admin.enabled", old );
				}
				var r = _internalRequest( template: docRoot & "index.cfm", cookies: {} );
				expect( r.status ).toBe( 200 );
			});

			it( title="the admin session cookie covers the parent folder of the admin, so the docs see the login", skip=noDocOrAdmin(), body=function( currentSpec ) {
				var login = adminLogin();
				var paths = [];
				var setCookies = login.headers[ "Set-Cookie" ] ?: [];
				if ( !isArray( setCookies ) ) setCookies = [ setCookies ];
				for ( var sc in setCookies ) {
					if ( !reFindNoCase( "^cfid=", sc ) ) continue;
					var pathPart = reMatchNoCase( "path=[^;]*", sc );
					if ( len( pathPart ) ) arrayAppend( paths, trim( listRest( pathPart[ 1 ], "=" ) ) );
				}
				expect( paths ).toInclude( "/" & listFirst( adminRoot, "/" ) & "/" );
			});

		});
	}

	// the admin blocks a login within a second of the last try (loginDelay), so retry once that has passed
	private struct function adminLogin( string password=server.SERVERADMINPASSWORD ) {
		for ( var i = 1; i <= 3; i++ ) {
			var login = _internalRequest(
				template: adminRoot & "index.cfm",
				forms: { login_passwordserver: arguments.password, lang: "en", rememberMe: "s", submit: "submit" },
				cookies: {}
			);
			if ( !findNoCase( "Login disabled", login.fileContent ) ) break;
			sleep( 1100 );
		}
		expect( login.status ).toBe( 200 );
		return { cfid: login.session.cfid, cftoken: login.session.cftoken, headers: login.headers };
	}

	private string function getDocRoot() {
		// like the admin, the CI build maps the doc source to /doc/, a plain jar serves it from /lucee/doc/ (archive)
		for ( var root in [ "/doc/", "/lucee/doc/" ] ) {
			if ( !isNull( getPageContext().getRelativePageSourceExisting( root & "index.cfm" ) ) ) return root;
		}
		return "";
	}

	// the CI build maps the admin source to /admin/ (see AdminPages.cfc), a plain jar serves it from /lucee/admin/ (archive)
	private string function getAdminRoot() {
		var adminRoot = server.system.environment.LUCEE_TEST_ADMIN_PATH ?: "";
		if ( len( adminRoot ) ) return adminRoot;
		for ( adminRoot in [ "/admin/", "/lucee/admin/" ] ) {
			if ( !isNull( getPageContext().getRelativePageSourceExisting( adminRoot & "index.cfm" ) ) ) return adminRoot;
		}
		return "";
	}

	private boolean function noDoc() {
		return !len( getDocRoot() );
	}

	private boolean function noDocOrAdmin() {
		return noDoc() || !len( getAdminRoot() );
	}

}
