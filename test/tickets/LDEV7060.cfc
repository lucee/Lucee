component extends="org.lucee.cfml.test.LuceeTestCase" labels="orm" {

	function beforeAll() {
		variables.admin = new org.lucee.cfml.Administrator( "server", request.ServerAdminPassword );
		variables.originalORM = duplicate( readORM() );
		variables.originalEngine = variables.admin.getORMEngine();
		variables.originalSettings = duplicate( variables.admin.getORMSetting() );
	}

	function afterAll() {
		restoreORM();
	}

	function run( testResults, testBox ) {
		// LDEV-7060 is fixed in 7.1; on 6.2 and 7.0 a reset removes the whole orm section, engine definition included
		describe( title="LDEV-7060 resetORMSetting keeps the ORM engine configuration", skip=preLDEV7060(), body=function() {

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
					// Lucee 6.2 and 7.0 remove the whole orm section on reset, engine definition included;
					// put the engine and settings back so the ORM tests that run after this one still have an engine
					restoreORM();
				}
			} );

		} );
	}

	private boolean function preLDEV7060() {
		return !server.checkVersionGTE( listFirst( server.lucee.version, "-" ), 7, 1 );
	}

	private void function restoreORM() {
		if ( !structKeyExists( variables, "originalORM" ) ) return;
		if ( serializeJSON( readORM() ) == serializeJSON( variables.originalORM ) ) return;

		// engine definition (class, bundle name and version)
		var engine = variables.originalEngine;
		if ( !isEmpty( engine.class ?: "" ) && engine.class != "lucee.runtime.orm.DummyORMEngine" ) {
			variables.admin.updateORMEngine( class: engine.class, bundleName: engine.bundleName ?: "", bundleVersion: engine.bundleVersion ?: "" );
		}

		// settings
		var settings = {};
		loop list="autogenmap,eventHandling,flushAtRequestEnd,logSQL,saveMapping,useDBForMapping,secondaryCacheEnabled,catalog,schema,dbCreate,cfcLocation,sqlScript,cacheConfig,cacheProvider,ormConfig" item="local.key" {
			if ( structKeyExists( variables.originalSettings, key ) && !isNull( variables.originalSettings[ key ] ) ) {
				settings[ key ] = isArray( variables.originalSettings[ key ] ) ? arrayToList( variables.originalSettings[ key ] ) : variables.originalSettings[ key ];
			}
		}
		if ( isEmpty( settings.dbCreate ?: "" ) ) settings.dbCreate = "none";
		variables.admin.updateORMSetting( argumentCollection: settings );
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
