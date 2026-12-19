component extends="org.lucee.cfml.test.LuceeTestCase" labels="application" {

	function beforeAll() {
		variables.uri = createURI( "LDEV7159" );
		admin action="getApplicationListener" type="server" password=server.SERVERADMINPASSWORD returnVariable="variables.listener";
	}

	function afterAll() {
		setListener( listener.type, listener.mode );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7159 application listener modes Current and Current or root", function() {

			it( "modern: Current uses the Application.cfc of the requested directory", function() {
				setListener( "modern", "current" );
				expect( appName( "modern/sub" ) ).toBe( "lm_sub" );
			});

			it( "modern: Current or root uses the webroot, not a parent directory", function() {
				setListener( "modern", "root" );
				var rootName = appName( "modern/sub/deep" );
				setListener( "modern", "currorroot" );
				expect( appName( "modern/sub" ) ).toBe( "lm_sub" );
				expect( appName( "modern/sub/deep" ) ).toBe( rootName );
				expect( appName( "modern/sub/deep" ) ).notToBe( "lm_sub" );
			});

			it( "classic: Current uses the Application.cfm of the requested directory", function() {
				setListener( "classic", "current" );
				expect( appName( "classic/sub" ) ).toBe( "lc_sub" );
			});

			it( "classic: Current or root uses the webroot, not a parent directory", function() {
				setListener( "classic", "root" );
				var rootName = appName( "classic/sub/deep" );
				setListener( "classic", "currorroot" );
				expect( appName( "classic/sub" ) ).toBe( "lc_sub" );
				expect( appName( "classic/sub/deep" ) ).toBe( rootName );
				expect( appName( "classic/sub/deep" ) ).notToBe( "lc_sub" );
			});

			it( "Current to root still uses the parent directory", function() {
				setListener( "modern", "curr2root" );
				expect( appName( "modern/sub/deep" ) ).toBe( "lm_sub" );
				setListener( "classic", "curr2root" );
				expect( appName( "classic/sub/deep" ) ).toBe( "lc_sub" );
			});
		});
	}

	private function setListener( required string type, required string mode ) {
		admin action="updateApplicationListener" type="server" password=server.SERVERADMINPASSWORD
			listenerType=arguments.type listenerMode=arguments.mode applicationPathTimeout=variables.listener.applicationPathTimeout;
	}

	private string function appName( required string dir ) {
		return trim( _internalRequest( template: "#variables.uri#/#arguments.dir#/index.cfm" ).fileContent );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & "" & calledName;
	}
}
