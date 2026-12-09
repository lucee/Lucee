component extends="org.lucee.cfml.test.LuceeTestCase" labels="cookie" {

	function beforeAll() {
		// _internalRequest cannot set the host name, so the cookie domain is calculated directly
		variables.util = createObject( "java", "lucee.runtime.util.PageContextUtil" );
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-7115 domain cookies: cookie domain for hosts under a country TLD", body=function() {

			it( title="uses the domain of a short domain name, like www.abc.de", body=function() {
				expect( util.getCookieDomain( "www.abc.de" ) ).toBe( ".abc.de" );
				expect( util.getCookieDomain( "shop.abc.de" ) ).toBe( ".abc.de" );
				expect( util.getCookieDomain( "www.ibm.io" ) ).toBe( ".ibm.io" );
				expect( util.getCookieDomain( "www.hp.fr" ) ).toBe( ".hp.fr" );
			});

			it( title="keeps the domain under a country suffix, like www.example.co.uk", body=function() {
				expect( util.getCookieDomain( "www.example.co.uk" ) ).toBe( ".example.co.uk" );
				expect( util.getCookieDomain( "www.example.com.au" ) ).toBe( ".example.com.au" );
				expect( util.getCookieDomain( "www.example.org.il" ) ).toBe( ".example.org.il" );
			});

			it( title="does not change the domain of other hosts", body=function() {
				expect( util.getCookieDomain( "www.example.com" ) ).toBe( ".example.com" );
				expect( util.getCookieDomain( "example.com" ) ).toBe( ".example.com" );
				expect( util.getCookieDomain( "www.lucee.de" ) ).toBe( ".lucee.de" );
				expect( util.getCookieDomain( "abc.de" ) ).toBe( ".abc.de" );
				expect( util.getCookieDomain( "localhost" ) ).toBe( "localhost" );
				expect( util.getCookieDomain( "127.0.0.1" ) ).toBe( "127.0.0.1" );
			});

		});
	}
}
