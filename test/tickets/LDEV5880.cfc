component extends="org.lucee.cfml.test.LuceeTestCase" labels="math" {

	function run( testResults, testBox ) {
		describe( "LDEV-5880 precise math without a page context", function() {

			it( title="precise math is off by default without a page context or thread config", body=function() {
				var pc = getPageContext();
				var tlpc = new java:lucee.runtime.engine.ThreadLocalPageContext();
				var tlc = new java:lucee.runtime.engine.ThreadLocalConfig();
				var th = new java:java.lang.Thread();
				var current = th.currentThread();
				var previousLoader = current.getContextClassLoader();
				var actual;

				try {
					tlc.release();
					tlpc.release();
					actual = tlpc.preciseMath( javacast( "null", "" ) );
				}
				finally {
					tlpc.release();
					current.setContextClassLoader( previousLoader );
					tlpc.register( pc );
				}

				expect( actual ).toBeFalse();
			});

			it( title="uses the registered thread config without a page context", body=function() {
				var pc = getPageContext();
				var config = pc.getConfig();
				var expected = config.getPreciseMath();
				var tlpc = new java:lucee.runtime.engine.ThreadLocalPageContext();
				var tlc = new java:lucee.runtime.engine.ThreadLocalConfig();
				var actual;
				try {
					tlpc.release();
					tlc.register( config );
					actual = tlpc.preciseMath( javacast( "null", "" ) );
				}
				finally {
					tlc.release();
					tlpc.register( pc );
				}
				expect( actual ).toBe( expected );
			});

			it( title="uses the current page context when a page context exists", body=function() {
				var pc = getPageContext();
				var expected = pc.getApplicationContext().getPreciseMath();
				var tlpc = new java:lucee.runtime.engine.ThreadLocalPageContext();
				expect( tlpc.preciseMath( pc ) ).toBe( expected );
				expect( tlpc.preciseMath( javacast( "null", "" ) ) ).toBe( expected );
			});
		});
	}
}
