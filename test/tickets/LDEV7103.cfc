component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function beforeAll() {
		variables.original = getSettings();
	}

	function afterAll() {
		updateSettings(
			slow: variables.original.inspectTemplateIntervalSlow == 3000 ? "" : variables.original.inspectTemplateIntervalSlow,
			fast: variables.original.inspectTemplateIntervalFast == 100 ? "" : variables.original.inspectTemplateIntervalFast
		);
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-7103 inspect template intervals", body=function() {

			it( title="an interval that is not a positive whole number is rejected and the saved value is kept", body=function( currentSpec ) {
				loop array=[ "abc", "0", "-5", "1.5", "2.9e3", "1000000000", "99999999999" ] item="local.invalid" {
					updateSettings( slow: 5000, fast: 200 );

					expect( function() {
						updateSettings( slow: invalid, fast: 200 );
					} ).toThrow( regex="must be an integer between 1 and 999999999" );
					expect( function() {
						updateSettings( slow: 5000, fast: invalid );
					} ).toThrow( regex="must be an integer between 1 and 999999999" );

					var settings = getSettings();
					expect( settings.inspectTemplateIntervalSlow ).toBe( 5000 );
					expect( settings.inspectTemplateIntervalFast ).toBe( 200 );
				}
			});

			it( title="a positive interval is saved", body=function( currentSpec ) {
				updateSettings( slow: 4000, fast: 150 );
				var settings = getSettings();
				expect( settings.inspectTemplateIntervalSlow ).toBe( 4000 );
				expect( settings.inspectTemplateIntervalFast ).toBe( 150 );
			});

			it( title="an empty interval or -1 resets to the default", body=function( currentSpec ) {
				loop array=[ "", "-1" ] item="local.reset" {
					updateSettings( slow: 4000, fast: 150 );
					updateSettings( slow: reset, fast: reset );
					var settings = getSettings();
					expect( settings.inspectTemplateIntervalSlow ).toBe( 3000 );
					expect( settings.inspectTemplateIntervalFast ).toBe( 100 );
				}
			});

			it( title="the error message does not repeat the submitted value", body=function( currentSpec ) {
				try {
					updateSettings( slow: "<b>abc</b>", fast: 200 );
					fail( "expected an exception" );
				}
				catch ( any e ) {
					expect( e.message ).toInclude( "must be an integer between 1 and 999999999" );
					expect( e.message ).notToInclude( "<b>" );
				}
			});

		});
	}

	private struct function getSettings() {
		admin
			action="getPerformanceSettings"
			type="server"
			password="#request.SERVERADMINPASSWORD#"
			returnVariable="local.settings";
		return settings;
	}

	private void function updateSettings( required string slow, required string fast ) {
		admin
			action="updatePerformanceSettings"
			type="server"
			password="#request.SERVERADMINPASSWORD#"
			cachedAfter=variables.original.cachedAfter
			inspectTemplate="#variables.original.inspectTemplate#"
			inspectTemplateIntervalSlow="#arguments.slow#"
			inspectTemplateIntervalFast="#arguments.fast#"
			typeChecking="#variables.original.typeChecking#";
	}

}
