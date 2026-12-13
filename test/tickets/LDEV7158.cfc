component extends="org.lucee.cfml.test.LuceeTestCase" labels="thread" {

	// the interval is baked into the bytecode and read once from the system property / environment variable,
	// so the parsing is tested directly. This is the one place the test needs Java: there is no CFML way to call it.
	function run( testResults, testBox ) {
		describe( "LDEV-7158 the loop interrupt interval setting", function() {

			var injector = createObject( "java", "lucee.transformer.bytecode.util.InterruptHandlerInjector" );

			it( title="an unset or blank value is the default 1024", body=function( currentSpec ) {
				expect( injector.parseInterval( "" ) ).toBe( 1024 );
				expect( injector.parseInterval( "   " ) ).toBe( 1024 );
			});

			it( title="an integer within the range is used", body=function( currentSpec ) {
				expect( injector.parseInterval( "64" ) ).toBe( 64 );
				expect( injector.parseInterval( " 64 " ) ).toBe( 64 );
				expect( injector.parseInterval( "1" ) ).toBe( 1 );
				expect( injector.parseInterval( "65536" ) ).toBe( 65536 );
			});

			it( title="0 or off disables the polling", body=function( currentSpec ) {
				expect( injector.parseInterval( "0" ) ).toBe( 0 );
				expect( injector.parseInterval( "off" ) ).toBe( 0 );
				expect( injector.parseInterval( " OFF " ) ).toBe( 0 );
			});

			it( title="anything else falls back to the default, it is never clamped, so a typo can not disable the polling", body=function( currentSpec ) {
				loop array=[ "-1", "false", "no", "of", "00x", "65537", "2147483648", "abc", "1.5", "1e3", "64 iterations" ] item="local.raw" {
					expect( injector.parseInterval( raw ) ).toBe( 1024, "[#raw#]" );
				}
			});

			it( title="the effective interval is in range and, when it is the default, does not change the cfclasses marker", body=function( currentSpec ) {
				var interval = injector.getInterval();
				expect( interval ).toBeBetween( 0, 65536 );
				if ( interval == 1024 ) expect( isNull( injector.getMarker() ) ).toBeTrue();
				else expect( injector.getMarker() ).toBe( "loopInterval=" & ( interval == 0 ? "off" : interval ) );
			});

			it( title="loops are still counted by the interval, a finite loop beyond it is unaffected", body=function( currentSpec ) {
				var c = 0;
				loop from=1 to=200000 index="local.i" { c++; }
				expect( c ).toBe( 200000 );
			});
		});
	}
}
