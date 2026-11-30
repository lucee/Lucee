component extends="org.lucee.cfml.test.LuceeTestCase" labels="startup,maven" {

	function run( testResults, testBox ) {
		describe( "LDEV-7043 a startup hook that cannot be loaded is skipped", function() {

			it( "a startup hook with an unknown class does not throw", function() {
				var cs = createObject( "java", "lucee.runtime.config.ConfigUtil" ).getConfigServerImpl( getPageContext().getConfig() );
				var factory = createObject( "java", "lucee.runtime.config.StartupFactory" ).getInstance();
				var hook = {
					"class": "org.lucee.ldev7043.DoesNotExist",
					"maven": "org.lucee.ldev7043:does-not-exist:1.0.0"
				};

				var startup = factory.evaluate( cs, "ldev7043", hook, javaCast( "short", 1 ) );

				expect( isNull( startup ) ).toBeTrue();
			});

		});
	}

}
