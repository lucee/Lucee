component extends="org.lucee.cfml.test.LuceeTestCase" labels="admin" {

	function run( testResults, testBox ) {
		describe( title="LDEV-7062 web context label", body=function() {

			it( title="getContexts returns the saved label", body=function( currentSpec ) {
				var pw = request.ServerAdminPassword;
				admin action="getContexts" type="server" password="#pw#" returnVariable="local.contexts";
				expect( contexts.recordCount ).toBeGT( 0, "no web context found" );

				var hash = contexts.hash[ 1 ];
				var original = contexts.label[ 1 ];
				var label = "ldev7062-" & createUniqueID();
				try {
					admin action="updateLabel" type="server" password="#pw#" hash="#hash#" label="#label#";
					admin action="getContexts" type="server" password="#pw#" returnVariable="local.updated";
					var row = listFind( valueList( updated.hash ), hash );
					expect( row ).toBeGT( 0 );
					expect( updated.label[ row ] ).toBe( label );
				}
				finally {
					admin action="updateLabel" type="server" password="#pw#" hash="#hash#" label="#original#";
				}
			} );

		} );
	}

}
