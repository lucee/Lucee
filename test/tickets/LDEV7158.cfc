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

			// the templates below spin on loops that cost a few ms per iteration, and assume the default server interval
			var defaultServer = injector.getInterval() == 1024;

			it( title="processingdirective loopInterruptInterval applies to the loops of the template", skip=!defaultServer, body=function( currentSpec ) {
				expect( stopsPromptly( "interval" ) ).toBeTrue();
			});

			it( title="without it the loop keeps the server interval", skip=!defaultServer, body=function( currentSpec ) {
				expect( stopsPromptly( "interval_default" ) ).toBeFalse();
			});

			it( title="processingdirective with a body applies to the loops inside of it only", skip=!defaultServer, body=function( currentSpec ) {
				expect( stopsPromptly( "interval_block" ) ).toBeTrue();
				expect( stopsPromptly( "interval_block_outside" ) ).toBeFalse();
			});

			it( title="the loopInterruptInterval attribute of a function applies to the loops of that function only", skip=!defaultServer, body=function( currentSpec ) {
				expect( stopsPromptly( "interval_function" ) ).toBeTrue();
				expect( stopsPromptly( "interval_function_plain" ) ).toBeFalse();
			});

			it( title="the loopInterruptInterval attribute of a loop applies to that loop only, not to the loops inside of it", skip=!defaultServer, body=function( currentSpec ) {
				expect( stopsPromptly( "interval_loop" ) ).toBeTrue();
				expect( stopsPromptly( "interval_loop_inner" ) ).toBeFalse();
			});

			it( title="the loopInterruptInterval attribute of a cfwhile applies to that loop", skip=!defaultServer, body=function( currentSpec ) {
				expect( stopsPromptly( "interval_cfwhile" ) ).toBeTrue();
			});

			it( title="the loopInterruptInterval attribute of a cffunction tag applies to its loops only, and does not end up in the metadata", skip=!defaultServer, body=function( currentSpec ) {
				expect( stopsPromptly( "interval_cffunction" ) ).toBeTrue();
				expect( stopsPromptly( "interval_cffunction_plain" ) ).toBeFalse();
				include template="LDEV7158/interval_cffunction_metadata.cfm";
				expect( request.ldev7158_meta ).notToHaveKey( "loopInterruptInterval" );
			});

			it( title="a function attribute applies to while loops as well", skip=!defaultServer, body=function( currentSpec ) {
				expect( stopsPromptly( "interval_while" ) ).toBeTrue();
			});

			it( title="a larger value does not weaken the server interval", skip=!defaultServer, body=function( currentSpec ) {
				expect( stopsPromptly( "interval_larger" ) ).toBeFalse();
			});

			it( title="0, negative and dynamic values are rejected at compile time", body=function( currentSpec ) {
				loop array=[ "zero", "negative", "dynamic", "function", "cffunction", "loop", "loop_zero" ] item="local.kind" {
					var tpl = "LDEV7158/interval_invalid_" & kind & ".cfm";
					expect( function() { include template=tpl; } ).toThrow( regex="loopInterruptInterval", message="[#kind#] was not rejected for the attribute" );
				}
			});

			it( title="resolving the interval of a scope can only tighten the server interval", body=function( currentSpec ) {
				expect( injector.resolveInterval( 0, 1024 ) ).toBe( 1024 );
				expect( injector.resolveInterval( 64, 1024 ) ).toBe( 64 );
				expect( injector.resolveInterval( 1, 1024 ) ).toBe( 1 );
				expect( injector.resolveInterval( 2000, 1024 ) ).toBe( 1024 );
				expect( injector.resolveInterval( 2000, 4096 ) ).toBe( 2000 );
				// a server that disabled the polling can not be overruled by a template
				expect( injector.resolveInterval( 64, 0 ) ).toBe( 0 );
			});

			it( title="loops are still counted by the interval, a finite loop beyond it is unaffected", body=function( currentSpec ) {
				var c = 0;
				loop from=1 to=200000 index="local.i" { c++; }
				expect( c ).toBe( 200000 );
			});
		});
	}

	// runs a template whose loop costs a few ms per iteration, terminates the thread and reports whether the loop
	// stopped right away (polled every iteration) or kept running (polled every 1024 iterations)
	private boolean function stopsPromptly( required string name ) {
		var cnt = "ldev7158_" & arguments.name;
		request[ cnt ] = 0;
		request.ldev7158_payload = repeatString( "x", 4000000 );
		var tn = "ldev7158_" & createUniqueId();
		var tpl = "LDEV7158/" & arguments.name & ".cfm";
		thread name=tn tpl=tpl { include template=attributes.tpl; }
		sleep( 300 );
		thread action="terminate" name=tn;
		sleep( 300 );
		var c1 = request[ cnt ];
		sleep( 300 );
		// the thread must have run at all
		expect( c1 ).toBeGT( 0 );
		return c1 == request[ cnt ];
	}
}
