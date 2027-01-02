component extends="org.lucee.cfml.test.LuceeTestCase" labels="application" {

	function beforeAll() {
		variables.uri = createURI( "LDEV7105" );
		// LDEV-7237: since Lucee 9 the default listener type is "modern", Application.cfm needs "mixed"
		admin action="getApplicationListener" type="server" password=server.SERVERADMINPASSWORD returnVariable="variables.ldev7237Listener";
		admin action="updateApplicationListener" type="server" password=server.SERVERADMINPASSWORD
			listenerType="mixed" listenerMode=variables.ldev7237Listener.mode applicationPathTimeout=variables.ldev7237Listener.applicationPathTimeout;
	}

	function afterAll() {
		admin action="updateApplicationListener" type="server" password=server.SERVERADMINPASSWORD
			listenerType=variables.ldev7237Listener.type listenerMode=variables.ldev7237Listener.mode applicationPathTimeout=variables.ldev7237Listener.applicationPathTimeout;
	}

	private struct function call( string dir ) {
		var res = _internalRequest(
			template: "#variables.uri#/#arguments.dir#/index.cfm",
			urls: "u=1&u=2",
			forms: "f=1&f=2"
		);
		return deserializeJSON( res.fileContent.trim() );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7105 cfapplication sameURLFieldsAsArray / sameFormFieldsAsArray", function() {

			it( title="<cfapplication sameURLFieldsAsArray=true sameFormFieldsAsArray=true>", body=function( currentSpec ) {
				var r = call( "tag" );
				expect( r.urlSetting ).toBeTrue();
				expect( r.formSetting ).toBeTrue();
				expect( r.urlIsArray ).toBeTrue();
				expect( r.urlValue ).toBe( [ "1", "2" ] );
				expect( r.formIsArray ).toBeTrue();
				expect( r.formValue ).toBe( [ "1", "2" ] );
			});

			it( title="script application sameURLFieldsAsArray=true sameFormFieldsAsArray=true", body=function( currentSpec ) {
				var r = call( "script" );
				expect( r.urlSetting ).toBeTrue();
				expect( r.formSetting ).toBeTrue();
				expect( r.urlIsArray ).toBeTrue();
				expect( r.formIsArray ).toBeTrue();
			});

			it( title="<cfapplication sameURLFieldsAsArray=false sameFormFieldsAsArray=false>", body=function( currentSpec ) {
				var r = call( "off" );
				expect( r.urlSetting ).toBeFalse();
				expect( r.formSetting ).toBeFalse();
				expect( r.urlIsArray ).toBeFalse();
				expect( r.urlValue ).toBe( "1,2" );
				expect( r.formIsArray ).toBeFalse();
				expect( r.formValue ).toBe( "1,2" );
			});
		});
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & "" & calledName;
	}
}
