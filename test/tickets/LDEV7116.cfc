component extends="org.lucee.cfml.test.LuceeTestCase" labels="scope" {

	function beforeAll() {
		admin action="getScope" type="server" password=server.SERVERADMINPASSWORD returnVariable="variables.scopeBefore";
	}

	function afterAll() {
		setMergeFormAndUrl( scopeBefore.mergeFormAndUrl );
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-7116 Merge URL and Form", body=function() {

			it( title="a key in form and url uses the form value", body=function() {
				setMergeFormAndUrl( true );
				var result = sendRequest();
				expect( result.form ).toBe( "FORM" );
				expect( result.url ).toBe( "FORM" );
			});

			it( title="keys only in form or only in url are still merged", body=function() {
				setMergeFormAndUrl( true );
				var result = sendRequest();
				expect( result.formKeyInUrl ).toBe( "F" );
				expect( result.urlKeyInForm ).toBe( "Q" );
			});

			it( title="form and url stay separate when merge is disabled", body=function() {
				setMergeFormAndUrl( false );
				var result = sendRequest();
				expect( result.form ).toBe( "FORM" );
				expect( result.url ).toBe( "URL" );
			});

		});
	}

	private struct function sendRequest() {
		var uri = createURI( "LDEV7116" );
		// a real request body, the "forms" argument of _internalRequest is added after the scopes are merged
		var result = _internalRequest(
			template: "#uri#/index.cfm",
			method: "POST",
			urls: { u: "URL", q: "Q" },
			headers: { "content-type": "application/x-www-form-urlencoded" },
			body: "u=FORM&f=F"
		);
		return deserializeJSON( result.fileContent );
	}

	private void function setMergeFormAndUrl( required boolean merge ) {
		admin action="updateScope" type="server" password=server.SERVERADMINPASSWORD
			scopeCascadingType=scopeBefore.scopeCascadingType
			sessionType=scopeBefore.sessionType
			localMode=scopeBefore.localMode
			allowImplicidQueryCall=scopeBefore.allowImplicidQueryCall
			mergeFormAndUrl=arguments.merge
			formUrlAsStruct=scopeBefore.formUrlAsStruct
			clientTimeout=scopeBefore.clientTimeout
			sessionTimeout=scopeBefore.sessionTimeout
			applicationTimeout=scopeBefore.applicationTimeout
			sessionManagement=scopeBefore.sessionManagement
			clientManagement=scopeBefore.clientManagement
			clientCookies=scopeBefore.clientCookies
			domaincookies=scopeBefore.domaincookies
			sessionStorage=scopeBefore.sessionStorage
			clientStorage=scopeBefore.clientStorage
			cgiReadonly=scopeBefore.cgiReadonly;
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & "" & calledName;
	}
}
