component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function run( testResults, testBox ) {
		describe( "LDEV-7135: Application Path Cache timeout can be set to 0", function() {

			it( title="updateApplicationListener accepts an applicationPathTimeout of 0", body=function( currentSpec ) {
				var adminPassword = request.SERVERADMINPASSWORD ?: "";

				admin action="getApplicationListener"
					type="server"
					password=adminPassword
					returnVariable="local.before";

				try {
					admin action="updateApplicationListener"
						type="server"
						password=adminPassword
						listenerType=before.type
						listenerMode=before.mode
						listenerSingleton=before.singleton
						applicationPathTimeout=createTimeSpan( 0, 0, 0, 0 );

					admin action="getApplicationListener"
						type="server"
						password=adminPassword
						returnVariable="local.after";

					expect( after.applicationPathTimeout == 0 ).toBeTrue( "applicationPathTimeout should be 0, was [#after.applicationPathTimeout#]" );
				}
				finally {
					admin action="updateApplicationListener"
						type="server"
						password=adminPassword
						listenerType=before.type
						listenerMode=before.mode
						listenerSingleton=before.singleton
						applicationPathTimeout=before.applicationPathTimeout;
				}
			});

		});
	}

}
