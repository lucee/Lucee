component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function run( testResults, testBox ) {
		describe( "LDEV-7153: request queue max must be greater than 0", function() {

			it( title="updateQueueSetting rejects a max below 1 and keeps the stored value", body=function( currentSpec ) {
				var adminPassword = request.SERVERADMINPASSWORD ?: "";
				admin
					action="getQueueSetting"
					type="server"
					password=adminPassword
					returnVariable="local.before";
				try {
					loop array=[ 0, -1 ] item="local.invalidMax" {
						expect( function() {
							admin
								action="updateQueueSetting"
								type="server"
								password=adminPassword
								enable=false
								max=invalidMax
								timeout=before.requestQueueTimeout;
						} ).toThrow( regex="Request queue max" );

						admin
							action="getQueueSetting"
							type="server"
							password=adminPassword
							returnVariable="local.after";
						expect( after.requestQueueMax ).toBe( before.requestQueueMax );
					}
				}
				finally {
					admin
						action="updateQueueSetting"
						type="server"
						password=adminPassword
						enable=before.requestQueueEnable
						max=before.requestQueueMax
						timeout=before.requestQueueTimeout;
				}
			});

			it( title="updateQueueSetting accepts a max of 1", body=function( currentSpec ) {
				var adminPassword = request.SERVERADMINPASSWORD ?: "";
				admin
					action="getQueueSetting"
					type="server"
					password=adminPassword
					returnVariable="local.before";
				try {
					admin
						action="updateQueueSetting"
						type="server"
						password=adminPassword
						enable=false
						max=1
						timeout=before.requestQueueTimeout;
					admin
						action="getQueueSetting"
						type="server"
						password=adminPassword
						returnVariable="local.after";
					expect( after.requestQueueMax ).toBe( 1 );
				}
				finally {
					admin
						action="updateQueueSetting"
						type="server"
						password=adminPassword
						enable=before.requestQueueEnable
						max=before.requestQueueMax
						timeout=before.requestQueueTimeout;
				}
			});

		});
	}

}