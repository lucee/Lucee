component extends="org.lucee.cfml.test.LuceeTestCase" labels="log4j,osgi" {

	function run( testResults, testBox ) {
		describe( "LDEV-6518: bundled Log4j is a patched version", function() {

			// fixed in 2.25.5 and 2.26.1 (CVE-2025-68161, CVE-2026-34477 and related), later lines are fine
			it( title="org.lucee.log4j-core is at least 2.25.5 / 2.26.1", body=function( currentSpec ) {
				var version = loadedBundleVersion( "org.lucee.log4j-core" );
				expect( isPatched( version ) ).toBeTrue( "org.lucee.log4j-core [#version#] is older than 2.25.5 / 2.26.1" );
			});

			it( title="org.lucee.log4j-api is at least 2.25.5 / 2.26.1", body=function( currentSpec ) {
				var version = loadedBundleVersion( "org.lucee.log4j-api" );
				expect( isPatched( version ) ).toBeTrue( "org.lucee.log4j-api [#version#] is older than 2.25.5 / 2.26.1" );
			});

		});
	}

	// makes sure the bundle is loaded (logging is Log4j based) and returns its version
	private string function loadedBundleVersion( required string name ) {
		writeLog( text="LDEV-6518", log="application", type="information" );
		var bundle = createObject( "java", "lucee.runtime.osgi.OSGiUtil" ).getBundleLoaded( arguments.name, nullValue(), nullValue() );
		expect( isNull( bundle ) ).toBeFalse( "bundle [#arguments.name#] is not loaded" );
		return bundle.getVersion().toString();
	}

	private boolean function isPatched( required string version ) {
		var parts = listToArray( arguments.version, "." );
		var major = parts[ 1 ] + 0;
		var minor = parts[ 2 ] + 0;
		var patch = arrayLen( parts ) >= 3 ? parts[ 3 ] + 0 : 0;
		if ( major > 2 ) return true;
		if ( major < 2 ) return false;
		if ( minor == 25 ) return patch >= 5;
		if ( minor == 26 ) return patch >= 1;
		return minor > 26;
	}

}
