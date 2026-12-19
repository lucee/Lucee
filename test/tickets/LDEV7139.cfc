component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function run( testResults, testBox ) {
		describe( "LDEV-7139: lucee.requesttimeout=true does not change the request timeout", function() {

			it( title="the configured request timeout is used when lucee.requesttimeout is a boolean", body=function( currentSpec ) {
				var adminPassword = request.SERVERADMINPASSWORD ?: "";
				var system = createObject( "java", "java.lang.System" );
				var propName = "lucee.requesttimeout";
				var prevProp = system.getProperty( propName );
				admin
					action="getApplicationSetting"
					type="server"
					password=adminPassword
					returnVariable="local.before";
				try {
					for ( var value in [ "true", "0" ] ) {
						system.setProperty( propName, value );
						updateApplicationSetting( adminPassword, before, createTimeSpan( 0, 0, 0, 10 ) );
						admin
							action="getApplicationSetting"
							type="server"
							password=adminPassword
							returnVariable="local.after";
						expect( after.requestTimeout.getMillis() ).toBe( 10000, "lucee.requesttimeout=#value#" );
					}
				}
				finally {
					if ( isNull( prevProp ) ) system.clearProperty( propName );
					else system.setProperty( propName, prevProp );
					updateApplicationSetting( adminPassword, before, before.requestTimeout );
				}
			});

		});
	}

	private function updateApplicationSetting( required string adminPassword, required struct settings, required requestTimeout ) {
		admin
			action="updateApplicationSetting"
			type="server"
			password=arguments.adminPassword
			scriptProtect=arguments.settings.scriptProtect
			allowURLRequestTimeout=arguments.settings.AllowURLRequestTimeout
			requestTimeout=arguments.requestTimeout;
	}

}
