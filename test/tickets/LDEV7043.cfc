component extends="org.lucee.cfml.test.LuceeTestCase" labels="startup,maven" {

	function run( testResults, testBox ) {
		describe( "LDEV-7043 startup hook defined by Maven coordinates", function() {

			it( "a Maven based startup hook is loaded and instantiated", function() {
				var cs = createObject( "java", "lucee.runtime.config.ConfigUtil" ).getConfigServerImpl( getPageContext().getConfig() );
				var factory = createObject( "java", "lucee.runtime.config.StartupFactory" ).getInstance();
				var hook = {
					"class": "org.apache.commons.lang3.mutable.MutableInt",
					"maven": "org.apache.commons:commons-lang3:3.17.0"
				};

				var startup = factory.evaluate( cs, "ldev7043", hook, javaCast( "short", 1 ) );

				expect( isNull( startup ) ).toBeFalse();
				expect( startup.cd.getClassName() ).toBe( "org.apache.commons.lang3.mutable.MutableInt" );
				expect( startup.instance.getClass().getName() ).toBe( "org.apache.commons.lang3.mutable.MutableInt" );
			});

		});
	}

}
