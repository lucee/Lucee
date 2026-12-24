component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV4335" {
	function run( testResults, testBox ) {
		describe( "LDEV-4335 NativeException cast to ThreadDeath", function() {
			it( title="ThreadDeath wrapped in InvocationTargetException inside a UDF in cfthread", body=function() {
				thread name="ldev4335" {
					try {
						f();
						thread.result = "no error";
					}
					catch ( any e ) {
						thread.result = "caught " & e.type & ": " & e.message;
					}
				}
				thread action="join" name="ldev4335" timeout=10000;
				var t = cfthread.ldev4335;
				var r = "status=" & t.status & " result=" & ( t.result ?: "" ) & " error=" & ( structKeyExists( t, "error" ) ? t.error.type & ": " & t.error.message : "" );
				expect( r ).notToInclude( "ClassCastException" );
				expect( t.result ?: "" ).toBeEmpty();
			});
			it( title="normal exceptions are still caught", body=function() {
				var r = "";
				try { throw "boom"; } catch ( any e ) { r = e.message; }
				try { new java:java.lang.Integer( "abc" ); } catch ( any e ) { r &= "|" & e.type; }
				expect( listFirst( r, "|" ) ).toBe( "boom" );
			});
		});
	}
	private void function f() {
		var td = new java:java.lang.ThreadDeath();
		var rte = new java:java.lang.reflect.InvocationTargetException( td );
		throw rte;
	}
}
