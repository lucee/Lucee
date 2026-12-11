component extends="org.lucee.cfml.test.LuceeTestCase" {

	function run( testResults, testBox ) {
		describe( "LDEV-7015: no .lco and no core update, the core is part of the Lucee jar", function() {

			it( "a .lco in the deploy folder is not loaded, it is moved to failed-to-deploy", function() {
				var cs = createObject( "java", "lucee.runtime.config.ConfigUtil" ).getConfigServerImpl( getPageContext().getConfig() );
				var deployDir = cs.getDeployDirectory().getAbsolutePath() & "/";
				var name = "ldev7015-" & createUUID() & ".lco";
				var failed = deployDir & "failed-to-deploy/" & name;
				fileWrite( deployDir & name, "not a core" );
				try {
					createObject( "java", "lucee.runtime.config.DeployHandler" ).deploy( cs, cs.getLog( "deploy" ), false );
					expect( fileExists( deployDir & name ) ).toBeFalse();
					expect( fileExists( failed ) ).toBeTrue();
				}
				finally {
					if ( fileExists( deployDir & name ) ) fileDelete( deployDir & name );
					if ( fileExists( failed ) ) fileDelete( failed );
				}
			});

			it( "the loader has no core update and no patch directory anymore", function() {
				var names = methodNames( loadClass( "lucee.loader.engine.CFMLEngineFactory" ) );
				loop list="update,removeUpdate,removeLatestUpdate,getInstalledPatches,getPatchDirectory,extractCoreIfLoader,getUpdateLocation" item="local.m" {
					expect( arrayFindNoCase( names, m ) ).toBe( 0, "CFMLEngineFactory.#m#" );
				}
				// still there
				expect( arrayFindNoCase( names, "restart" ) ).toBeGT( 0 );
				expect( arrayFindNoCase( names, "getBundleDirectory" ) ).toBeGT( 0 );
			});

			it( "the update providers do not download a core or a loader anymore", function() {
				var loaderMUP = methodNames( loadClass( "lucee.loader.engine.mvn.MavenUpdateProvider" ) );
				expect( arrayFindNoCase( loaderMUP, "getCore" ) ).toBe( 0 );
				// the repository list is still used by the bundle download
				expect( arrayFindNoCase( loaderMUP, "getDefaultRepositoriesReleases" ) ).toBeGT( 0 );

				var coreMUP = methodNames( loadClass( "lucee.runtime.config.maven.MavenUpdateProvider" ) );
				expect( arrayFindNoCase( coreMUP, "getCore" ) ).toBe( 0 );
				expect( arrayFindNoCase( coreMUP, "getLoader" ) ).toBe( 0 );
				// the 'newer version available' hint (LDEV-7027) stays
				expect( arrayFindNoCase( coreMUP, "updateFor" ) ).toBeGT( 0 );

				var s3 = methodNames( loadClass( "lucee.runtime.config.s3.S3UpdateProvider" ) );
				expect( arrayFindNoCase( s3, "getCore" ) ).toBe( 0 );
			});

			it( "the admin actions to update the core are gone", function() {
				loop list="runUpdate,removeUpdate,changeVersionTo,mvnChangeVersionTo,listPatches" item="local.action" {
					var failed = false;
					try {
						admin action=action type="server" password=request.SERVERADMINPASSWORD returnVariable="local.rtn";
					}
					catch ( any e ) {
						failed = true;
					}
					expect( failed ).toBeTrue( "admin action [#action#]" );
				}
			});

			it( "the admin still reports the update settings", function() {
				admin action="getUpdate" type="server" password=request.SERVERADMINPASSWORD returnVariable="local.upd";
				expect( upd ).toBeStruct();
				expect( upd ).toHaveKey( "location" );
			});

			it( "lucee.version / LUCEE_VERSION is no longer documented", function() {
				loop array=getSystemPropOrEnvVar() item="local.setting" {
					expect( setting.sysprop ).notToBe( "lucee.version" );
				}
			});
		});
	}

	private any function loadClass( required string name ) {
		return getPageContext().getClass().getClassLoader().loadClass( arguments.name );
	}

	private array function methodNames( required any clazz ) {
		var names = [];
		loop array=arguments.clazz.getMethods() item="local.m" {
			if ( !arrayFind( names, m.getName() ) ) arrayAppend( names, m.getName() );
		}
		return names;
	}
}
