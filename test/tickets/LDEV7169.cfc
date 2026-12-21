component extends="org.lucee.cfml.test.LuceeTestCase" labels="requesttimeout" {

	function run( testResults, testBox ) {
		describe( "LDEV-7169 request timeout CPU threshold: CPU usage is measured once and shared", function() {

			it( "a second call right after a measurement reuses it instead of measuring again", function() {
				var su = createObject( "java", "lucee.commons.io.SystemUtil" );
				sleep( 1100 ); // let any earlier measurement expire
				var first = su.getCpuPercentage();
				var start = getTickCount();
				var second = su.getCpuPercentage();
				expect( getTickCount() - start ).toBeLT( 50 );
				expect( second ).toBe( first );
			});

			it( "a new measurement takes at most about one second", function() {
				var su = createObject( "java", "lucee.commons.io.SystemUtil" );
				sleep( 1100 );
				var start = getTickCount();
				var cpu = su.getCpuPercentage();
				expect( getTickCount() - start ).toBeLT( 3000 );
				expect( cpu ).toBeLTE( 1 );
			});
		});
	}
}
