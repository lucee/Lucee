component extends="org.lucee.cfml.test.LuceeTestCase" labels="application" {

	function beforeAll() {
		variables.uri = createURI( "LDEV7237" );
		admin action="getApplicationListener" type="server" password=server.SERVERADMINPASSWORD returnVariable="variables.listener";
	}

	function afterAll() {
		setListener( variables.listener.type );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7237: Lucee 9 default application listener type is modern", function() {

			it( "the default listener type is modern", function() {
				setListener( variables.listener.type );
				expect( getApplicationSettings().listenerType ).toBe( "modern" );
				expect( variables.listener.type ).toBe( "modern" );
			} );

			it( "by default a directory with only an Application.cfm is ignored, without an error", function() {
				setListener( variables.listener.type );
				var res = _internalRequest( template: "#variables.uri#/cfmonly/index.cfm", throwonerror: false );
				expect( res.status_code ).toBe( 200 );
				var out = trim( res.fileContent );
				expect( out ).notToInclude( "ldev7237_cfm" );
				expect( listLast( out, "|", true ) ).toBe( "none" );
			} );

			it( "with listenerType mixed the same Application.cfm is executed again", function() {
				setListener( "mixed" );
				var res = _internalRequest( template: "#variables.uri#/cfmonly/index.cfm" );
				expect( trim( res.fileContent ) ).toBe( "ldev7237_cfm|cfm" );
			} );

			it( "with listenerType classic the same Application.cfm is executed", function() {
				setListener( "classic" );
				var res = _internalRequest( template: "#variables.uri#/cfmonly/index.cfm" );
				expect( trim( res.fileContent ) ).toBe( "ldev7237_cfm|cfm" );
			} );
		} );
	}

	private function setListener( required string type ) {
		admin action="updateApplicationListener" type="server" password=server.SERVERADMINPASSWORD
			listenerType=arguments.type listenerMode=variables.listener.mode applicationPathTimeout=variables.listener.applicationPathTimeout;
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & "" & calledName;
	}
}
