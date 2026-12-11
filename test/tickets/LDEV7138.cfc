component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function run( testResults, testBox ) {
		describe( "LDEV-7138: lucee.application.path.cache.timeout is read as milliseconds", function() {

			it( title="a plain number is read as milliseconds, not days", body=function( currentSpec ) {
				var adminPassword = request.SERVERADMINPASSWORD ?: "";
				var system = createObject( "java", "java.lang.System" );
				var propName = "lucee.application.path.cache.timeout";
				admin
					action="getApplicationListener"
					type="server"
					password=adminPassword
					returnVariable="local.before";
				try {
					system.setProperty( propName, "60000" );
					reloadApplicationListener( adminPassword, before );
					admin
						action="getApplicationListener"
						type="server"
						password=adminPassword
						returnVariable="local.after";
					expect( after.applicationPathTimeout.getMillis() ).toBe( 60000 );
				}
				finally {
					system.clearProperty( propName );
					reloadApplicationListener( adminPassword, before );
				}
			});

		});
	}

	private function reloadApplicationListener( required string adminPassword, required struct settings ) {
		admin
			action="updateApplicationListener"
			type="server"
			password=arguments.adminPassword
			listenerType=arguments.settings.type
			listenerMode=arguments.settings.mode
			listenerSingleton=arguments.settings.singleton
			applicationPathTimeout=arguments.settings.applicationPathTimeout;
	}

}
