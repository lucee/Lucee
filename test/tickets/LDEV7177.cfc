component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function beforeAll() {
		admin action="getScope" type="server" password=server.SERVERADMINPASSWORD returnVariable="variables.scopeBefore";
	}

	function afterAll() {
		updateScope( scopeBefore.clientTimeout );
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-7177 Client scope default timeout", body=function() {

			it( title="without a configured client timeout the default is 90 days", body=function() {
				updateScope( "" );
				admin action="getScope" type="server" password=server.SERVERADMINPASSWORD returnVariable="local.scope";
				expect( scope.clientTimeout_day ).toBe( 90 );
				expect( scope.clientTimeout_hour ).toBe( 0 );
				expect( scope.clientTimeout_minute ).toBe( 0 );
				expect( scope.clientTimeout_second ).toBe( 0 );
			});

		});
	}

	private function updateScope( required any clientTimeout ) {
		admin action="updateScope" type="server" password=server.SERVERADMINPASSWORD
			scopeCascadingType=scopeBefore.scopeCascadingType
			sessionType=scopeBefore.sessionType
			localMode=scopeBefore.localMode
			allowImplicidQueryCall=scopeBefore.allowImplicidQueryCall
			mergeFormAndUrl=scopeBefore.mergeFormAndUrl
			formUrlAsStruct=scopeBefore.formUrlAsStruct
			clientTimeout=arguments.clientTimeout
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

}
