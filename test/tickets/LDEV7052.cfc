component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function run( testResults, testBox ) {
		describe( "LDEV-7052 custom tag extensions setting", function() {

			it( "updateCustomTagSetting persists the extensions", function() {
				var admin = new org.lucee.cfml.Administrator( "server", request.ServerAdminPassword );
				var original = admin.getCustomTagSetting();
				try {
					admin.updateCustomTagSetting(
						deepSearch = original.deepSearch,
						localSearch = original.localSearch,
						customTagPathCache = original.customTagPathCache,
						extensions = "cfm"
					);
					expect( arrayToList( admin.getCustomTagSetting().extensions ) ).toBe( "cfm" );
				}
				finally {
					admin.updateCustomTagSetting(
						deepSearch = original.deepSearch,
						localSearch = original.localSearch,
						customTagPathCache = original.customTagPathCache,
						extensions = arrayToList( original.extensions )
					);
				}
			});

		});
	}
}
