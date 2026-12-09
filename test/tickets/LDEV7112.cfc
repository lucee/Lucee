component extends="org.lucee.cfml.test.LuceeTestCase" labels="osgi" {

	function beforeAll() {
		variables.bundleDir = createObject( "java", "lucee.loader.engine.CFMLEngineFactory" ).getInstance().getCFMLEngineFactory().getBundleDirectory().getAbsolutePath();
		variables.id = lCase( replace( createUUID(), "-", "", "all" ) );
		variables.symbolicName = "ldev7112.test" & variables.id;
		variables.version = "1.0.0." & randRange( 1, 99999 );
		variables.validJar = variables.bundleDir & "/zz-ldev7112-" & variables.id & ".jar";
		variables.brokenJar = variables.bundleDir & "/ldev7112-broken-" & variables.id & ".jar";
		variables.preferredJar = variables.bundleDir & "/" & variables.symbolicName & "-" & variables.version & ".jar";
	}

	function afterAll() {
		loop list="#variables.validJar#,#variables.brokenJar#,#variables.preferredJar#" item="local.f" {
			if ( fileExists( f ) ) fileDelete( f );
		}
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7112 an unreadable jar in the bundle directory must not break the lookup of other bundles", function() {

			it( "finds a bundle stored under a non standard file name while a partially written jar is in the bundle directory", function() {
				createManifestOnlyBundle( variables.validJar, variables.symbolicName, variables.version );
				// simulates a jar that is still being written by another thread
				fileWrite( variables.brokenJar, "PK" & repeatString( "x", 100 ) );

				var OSGiUtil = createObject( "java", "lucee.runtime.osgi.OSGiUtil" );
				var bf = OSGiUtil.getBundleFile( variables.symbolicName, OSGiUtil.toVersion( variables.version ), nullValue(), nullValue(), false, nullValue() );

				expect( isNull( bf ) ).toBeFalse();
				expect( bf.getSymbolicName() ).toBe( variables.symbolicName );
				expect( bf.getVersionAsString() ).toBe( variables.version );
			});

		});
	}

	private function createManifestOnlyBundle( required string path, required string symbolicName, required string version ) {
		var manifest = createObject( "java", "java.util.jar.Manifest" ).init();
		var attrs = manifest.getMainAttributes();
		var Name = createObject( "java", "java.util.jar.Attributes$Name" );
		attrs.put( Name.MANIFEST_VERSION, "1.0" );
		attrs.putValue( "Bundle-ManifestVersion", "2" );
		attrs.putValue( "Bundle-SymbolicName", arguments.symbolicName );
		attrs.putValue( "Bundle-Version", arguments.version );
		var fos = createObject( "java", "java.io.FileOutputStream" ).init( arguments.path );
		var jos = createObject( "java", "java.util.jar.JarOutputStream" ).init( fos, manifest );
		jos.close();
	}
}
