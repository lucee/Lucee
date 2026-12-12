component extends="org.lucee.cfml.test.LuceeTestCase" {

	function run( testResults, testBox ) {
		describe( "LDEV-7016: the engine is created directly by CFMLEngineFactory, without a wrapper or a core to load", function() {

			it( "CFMLEngineFactory.getInstance() returns the engine itself, not a wrapper", function() {
				var engine = createObject( "java", "lucee.loader.engine.CFMLEngineFactory" ).getInstance();
				expect( engine.getClass().getName() ).toBe( "lucee.runtime.engine.CFMLEngineImpl" );
				expect( engine.getInfo().getVersion().toString() ).toBe( server.lucee.version );
			});

			it( "the wrapper, the factory support class and the core embedding are gone", function() {
				loop list="lucee.loader.engine.CFMLEngineWrapper,lucee.loader.engine.CFMLEngineFactorySupport" item="local.name" {
					var found = true;
					try {
						loadClass( name );
					}
					catch ( any e ) {
						found = false;
					}
					expect( found ).toBeFalse( name );
				}
				var names = methodNames( loadClass( "lucee.loader.engine.CFMLEngineFactory" ) );
				loop list="createBundleFromSource,isEmbeddedMode,main" item="local.m" {
					expect( arrayFindNoCase( names, m ) ).toBe( 0, "CFMLEngineFactory.#m#" );
				}
			});

			it( "the static helpers of the former CFMLEngineFactorySupport are on CFMLEngineFactory", function() {
				var factory = createObject( "java", "lucee.loader.engine.CFMLEngineFactory" );
				var names = methodNames( loadClass( "lucee.loader.engine.CFMLEngineFactory" ) );
				loop list="toVersion,parsePlaceHolder,removeQuotes,getTempDirectory,getHomeDirectory,getClassLoaderDirectory,getSystemDirectory" item="local.m" {
					expect( arrayFindNoCase( names, m ) ).toBeGT( 0, "CFMLEngineFactory.#m#" );
				}
				expect( factory.removeQuotes( '"abc"', true ) ).toBe( "abc" );
				expect( factory.parsePlaceHolder( "{temp-directory}" ) ).toBe( factory.getTempDirectory().toString() );
			});

			it( "the engine still has its factory", function() {
				var engine = createObject( "java", "lucee.loader.engine.CFMLEngineFactory" ).getInstance();
				var factory = engine.getCFMLEngineFactory();
				expect( isNull( factory ) ).toBeFalse();
				expect( factory.getResourceRoot().isDirectory() ).toBeTrue();
				expect( factory.getBundleDirectory().isDirectory() ).toBeTrue();
			});
		});
	}

	private any function loadClass( required string name ) {
		return getPageContext().getClass().getClassLoader().loadClass( arguments.name );
	}

	private array function methodNames( required any clazz ) {
		var names = [];
		loop array=arguments.clazz.getMethods() item="local.m" {
			if ( !arrayFind( names, m.getName() ) ) arrayAppend( names, m.getName() );
		}
		return names;
	}
}
