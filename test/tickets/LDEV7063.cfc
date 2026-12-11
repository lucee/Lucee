component extends="org.lucee.cfml.test.LuceeTestCase" labels="orm" {

	function beforeAll() {
		variables.admin = new org.lucee.cfml.Administrator( "server", request.SERVERADMINPASSWORD );
		variables.original = duplicate( admin.getORMSetting() );
		variables.sqlScript = getTempFile( getTempDirectory(), "ldev7063", "sql" );
	}

	function afterAll() {
		// delete the file first, a script that does not exist is removed from the settings with the next update
		if ( fileExists( variables.sqlScript ) ) fileDelete( variables.sqlScript );
		updateORM(
			secondaryCacheEnabled: variables.original.secondaryCacheEnabled,
			logSQL: variables.original.logSQL
		);
	}

	function run( testResults, testBox ) {
		// LDEV-7063 is fixed in 7.1, older versions still write the keys "secondaryCacheEnable" and "sqlCcript"
		describe( title="LDEV-7063 ORM settings saved with the Administrator API", skip=preLDEV7063(), body=function() {

			it( "secondaryCacheEnabled is applied without a restart", function() {
				updateORM( secondaryCacheEnabled: true );
				expect( admin.getORMSetting().secondaryCacheEnabled ).toBeTrue();

				updateORM( secondaryCacheEnabled: false );
				expect( admin.getORMSetting().secondaryCacheEnabled ).toBeFalse();
			});

			it( "secondaryCacheEnabled is stored with the key used to read it", function() {
				updateORM( secondaryCacheEnabled: true );

				var orm = readORM();
				expect( orm ).toHaveKey( "secondaryCacheEnabled" );
				expect( orm.secondaryCacheEnabled ).toBeTrue();
				expect( orm ).notToHaveKey( "secondaryCacheEnable" );
			});

			it( "updating another setting is applied and keeps secondaryCacheEnabled", function() {
				updateORM( secondaryCacheEnabled: true );
				updateORM( logSQL: true );

				expect( admin.getORMSetting().logSQL ).toBeTrue();
				expect( admin.getORMSetting().secondaryCacheEnabled ).toBeTrue();
			});

			it( "sqlScript is stored with the correct key only", function() {
				updateORM( sqlScript: variables.sqlScript );

				var orm = readORM();
				expect( orm ).toHaveKey( "sqlScript" );
				expect( getFileFromPath( orm.sqlScript ) ).toBe( getFileFromPath( variables.sqlScript ) );
				expect( orm ).notToHaveKey( "sqlCcript" );
				expect( getFileFromPath( admin.getORMSetting().sqlScript ) ).toBe( getFileFromPath( variables.sqlScript ) );
			});

		});
	}

	private boolean function preLDEV7063() {
		return !server.checkVersionGTE( listFirst( server.lucee.version, "-" ), 7, 1 );
	}

	private struct function readORM() {
		return deserializeJSON( fileRead( expandPath( "{lucee-config}/.CFConfig.json" ) ) ).orm;
	}

	private void function updateORM() {
		// dbCreate has no valid value as long as the ORM settings have never been stored
		arguments.dbCreate = isEmpty( variables.original.dbCreate ) ? "none" : variables.original.dbCreate;
		variables.admin.updateORMSetting( argumentCollection: arguments );
	}
}
