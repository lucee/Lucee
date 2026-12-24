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
			it( title="loader Util.rethrowIfNecessary rethrows a plain and wrapped ThreadDeath as ThreadDeath", body=function() {
				var td = new java:java.lang.ThreadDeath();
				var cases = [
					td,
					new java:java.lang.reflect.InvocationTargetException( td ),
					new java:java.lang.RuntimeException( new java:java.lang.reflect.InvocationTargetException( td ) )
				];
				for ( var i = 1; i <= arrayLen( cases ); i++ ) {
					var r = utilInThread( cases[ i ], false );
					// a rethrown ThreadDeath ends the cfthread without a result
					expect( r ).notToInclude( "ClassCastException", "case " & i & ": " & r );
					expect( r ).notToInclude( "returned", "case " & i & ": " & r );
					expect( r ).notToInclude( "caught", "case " & i & ": " & r );
				}
			});
			it( title="loader Util.rethrowIfNecessary ignores normal exceptions", body=function() {
				expect( utilInThread( new java:java.lang.RuntimeException( "boom" ), false ) ).toInclude( "result=returned" );
				expect( utilInThread( new java:java.lang.reflect.InvocationTargetException( new java:java.lang.IllegalStateException( "boom" ) ), false ) ).toInclude( "result=returned" );
			});
			it( title="core ExceptionUtil.rethrowIfNecessary rethrows a wrapped ThreadDeath as ThreadDeath", body=function() {
				var td = new java:java.lang.ThreadDeath();
				expect( utilInThread( new java:java.lang.reflect.InvocationTargetException( td ), true ) ).notToInclude( "returned" );
				expect( utilInThread( new java:java.lang.RuntimeException( "boom" ), true ) ).toInclude( "result=returned" );
			});

			it( title="wrapped ThreadDeath after a request timeout is reported as a request timeout", body=function() {
				var res = _internalRequest( template: createURI( "LDEV4335/wrappedThreadDeathTimeout.cfm" ), throwonerror: false );
				var body = res.filecontent & "";
				// the error page includes the source excerpt of this test, so match the exception class name only
				expect( body ).notToInclude( "java.lang.ClassCastException" );
				expect( body ).toInclude( "has run into a timeout" );
			});
			it( title="normal exceptions are still caught", body=function() {
				var r = "";
				try { throw "boom"; } catch ( any e ) { r = e.message; }
				try { new java:java.lang.Integer( "abc" ); } catch ( any e ) { r &= "|" & e.type; }
				expect( listFirst( r, "|" ) ).toBe( "boom" );
			});
		});
	}
	// calls Util.rethrowIfNecessary( x ) (loader, or core ExceptionUtil when core=true) in a cfthread,
	// so a rethrown ThreadDeath does not kill the test thread
	private string function utilInThread( required any x, required boolean core ) {
		var name = "ldev4335u" & replace( createUUID(), "-", "", "all" );
		thread name="#name#" x="#x#" core="#core#" {
			try {
				if ( attributes.core == true ) new java:lucee.commons.lang.ExceptionUtil().rethrowIfNecessary( attributes.x );
				else new java:lucee.loader.util.Util().rethrowIfNecessary( attributes.x );
				thread.result = "returned";
			}
			catch ( any e ) {
				thread.result = "caught " & e.type & ": " & e.message;
			}
		}
		thread action="join" name="#name#" timeout=10000;
		var t = cfthread[ name ];
		if ( structKeyExists( t, "error" ) ) return "error=" & t.error.type & ": " & t.error.message;
		return "status=" & t.status & " result=" & ( t.result ?: "" );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatepath() ), "/" )#/";
		return baseURI & calledName;
	}

	private void function f() {
		var td = new java:java.lang.ThreadDeath();
		var rte = new java:java.lang.reflect.InvocationTargetException( td );
		throw rte;
	}
}
