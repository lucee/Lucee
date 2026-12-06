component extends="org.lucee.cfml.test.LuceeTestCase" labels="http" {

	function run( testResults, testBox ) {
		describe( "LDEV-7002 Lucee version in the User-Agent of extension downloads", function() {

			it( title="the user agent for extension and bundle downloads contains the Lucee version", body=function( currentSpec ) {
				var ua = createObject( "java", "lucee.runtime.config.Constants" ).getUserAgent();
				expect( ua ).toBe( "Lucee/" & server.lucee.version & " (CFML Engine)" );
			});

		});
	}

}
