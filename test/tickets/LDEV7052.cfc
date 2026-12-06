component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function run( testResults, testBox ) {
		describe( "LDEV-7052 custom tag extensions setting", function() {

			it( "updateCustomTagSetting persists the extensions", function() {
				var admin = new org.lucee.cfml.Administrator( "server", request.ServerAdminPassword );
				var original = admin.getCustomTagSetting();
				try {
					admin.updateCustomTagSetting(
						customTagDeepSearch = original.customTagDeepSearch,
						customTagLocalSearch = original.customTagLocalSearch,
						customTagUseCachePath = original.customTagUseCachePath,
						customTagExtensions = "cfm"
					);
					expect( arrayToList( admin.getCustomTagSetting().customTagExtensions ) ).toBe( "cfm" );
				}
				finally {
					admin.updateCustomTagSetting(
						customTagDeepSearch = original.customTagDeepSearch,
						customTagLocalSearch = original.customTagLocalSearch,
						customTagUseCachePath = original.customTagUseCachePath,
						customTagExtensions = arrayToList( original.customTagExtensions )
					);
				}
			});

		});
	}
}
