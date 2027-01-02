component extends="org.lucee.cfml.test.LuceeTestCase" labels="gateway" {

	function beforeAll() {
		if ( !structKeyExists( request, "WebAdminPassword" ) ) request.WebAdminPassword = "password";
		variables.pw = request.WebAdminPassword;
		variables.id = "ldev7236_" & replace( lCase( createUUID() ), "-", "", "all" );
		server.ldev7236 = {};
	}

	function afterAll() {
		try {
			admin action="gateway" type="web" password="#variables.pw#" id="#variables.id#" gatewayAction="stop";
		}
		catch ( any e ) {
			// not running
		}
		try {
			admin action="removeGatewayEntry" type="web" password="#variables.pw#" id="#variables.id#";
		}
		catch ( any e ) {
			// not registered
		}
		structDelete( server, "ldev7236" );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7236 event gateway calls do not run through an Application.cfc that blocks requests", function() {

			it( title="gateway CFC beside a blocking Application.cfc is initialised, started and receives messages", body=function( currentSpec ) {
				var cfcPath = "test.tickets.LDEV7236.Gateway";
				admin action="updateGatewayEntry" type="web" password="#variables.pw#" id="#variables.id#"
					cfcPath="#cfcPath#" listenerCfcPath="#cfcPath#" startupMode="manual" custom={};

				admin action="gateway" type="web" password="#variables.pw#" id="#variables.id#" gatewayAction="start";
				// starting a gateway runs in a separate thread
				loop times=50 {
					if ( ( server.ldev7236.start ?: 0 ) > 0 ) break;
					sleep( 100 );
				}

				expect( server.ldev7236.init ?: 0 ).toBeGT( 0, "init() of the gateway CFC was not called" );
				expect( server.ldev7236.start ?: 0 ).toBeGT( 0, "start() of the gateway CFC was not called" );

				var answer = sendGatewayMessage( variables.id, { action: "state" } );
				expect( answer ).toBe( "pong:state" );
			});

		});
	}

}
