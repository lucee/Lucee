component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function run( testResults, testBox ) {
		describe( "LDEV-7137: enabling the Concurrent Requests queue applies without a restart", function() {

			it( title="updateQueueSetting enables and disables the queue immediately", body=function( currentSpec ) {
				var adminPassword = request.SERVERADMINPASSWORD ?: "";
				var queue = getPageContext().getConfig().getThreadQueue();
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
						enable=true
						max=before.requestQueueMax
						timeout=before.requestQueueTimeout;
					expect( queue.getMode() ).toBe( queue.MODE_ENABLED );

					admin
						action="updateQueueSetting"
						type="server"
						password=adminPassword
						enable=false
						max=before.requestQueueMax
						timeout=before.requestQueueTimeout;
					expect( queue.getMode() ).toBe( queue.MODE_DISABLED );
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
