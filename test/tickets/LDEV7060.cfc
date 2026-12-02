component extends="org.lucee.cfml.test.LuceeTestCase" labels="orm,admin" {

	function run( testResults, testBox ) {
		describe( title="LDEV-7060 resetORMSetting keeps the ORM engine configuration", body=function() {

			it( title="reset removes the settings but keeps the engine definition", body=function( currentSpec ) {
				var pw = request.ServerAdminPassword;
				var addedEngine = false;
				var engineBefore = getEngineKeys( readORM() );

				try {
					// no engine installed (e.g. no ORM extension), define one so we can check it is kept
					if ( structIsEmpty( engineBefore ) ) {
						admin action="updateORMEngine" type="server" password="#pw#" class="lucee.runtime.orm.DummyORMEngine";
						addedEngine = true;
						engineBefore = getEngineKeys( readORM() );
					}
					expect( engineBefore ).notToBeEmpty( "no engine definition found in the config" );

					admin action="updateORMSetting" type="server" password="#pw#"
						autogenmap=true eventHandling=false flushatrequestend=true logSQL=true savemapping=false
						useDBForMapping=true secondarycacheenabled=false catalog="" schema="ldev7060" sqlscript=""
						cacheconfig="" cacheProvider="" ormConfig="" dbcreate="none" cfclocation="";
					expect( readORM() ).toHaveKey( "logSql" );

					admin action="resetORMSetting" type="server" password="#pw#";

					var orm = readORM();
					expect( getEngineKeys( orm ) ).toBe( engineBefore, serializeJSON( orm ) );
					expect( structCount( orm ) ).toBe( structCount( engineBefore ), "settings left after reset: " & serializeJSON( orm ) );

					admin action="getORMSetting" type="server" password="#pw#" returnVariable="local.settings";
					expect( local.settings.logSql ).toBeFalse();
					expect( local.settings.schema ).toBe( "" );
				}
				finally {
					if ( addedEngine ) admin action="removeORMEngine" type="server" password="#pw#";
				}
			} );

		} );
	}

	private struct function readORM() {
		var cfg = deserializeJSON( fileRead( expandPath( "{lucee-config}/.CFConfig.json" ) ) );
		return cfg.orm ?: {};
	}

	private struct function getEngineKeys( required struct orm ) {
		var engine = {};
		loop collection=arguments.orm key="local.k" value="local.v" {
			if ( left( k, 6 ) == "engine" || listFindNoCase( "class,classname,class-name,maven,component,bundleName,bundle-name,bundleVersion,bundle-version", k ) ) engine[ k ] = v;
		}
		return engine;
	}

}
