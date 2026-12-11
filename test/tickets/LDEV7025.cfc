component extends="org.lucee.cfml.test.LuceeTestCase" labels="mail,osgi" {

	function run( testResults, testBox ) {
		describe( "LDEV-7025: bundled commons-email-all uses jakarta.mail 1.6.8", function() {

			it( title="org.lucee.commons-email-all is at least 1.6.1", body=function( currentSpec ) {
				var version = loadedBundleVersion( "org.lucee.commons-email-all" );
				expect( isPatchedBundle( version ) ).toBeTrue( "org.lucee.commons-email-all [#version#] is older than 1.6.1" );
			});

			it( title="the bundle embeds jakarta.mail 1.6.8", body=function( currentSpec ) {
				var bundle = loadedBundle( "org.lucee.commons-email-all" );
				expect( embeddedMailVersion( bundle ) ).toBe( "1.6.8" );
			});

		});
	}

	private any function loadedBundle( required string name ) {
		new java:org.apache.commons.mail.SimpleEmail();
		var bundle = new java:lucee.runtime.osgi.OSGiUtil().getBundleLoaded( arguments.name, nullValue(), nullValue() );
		expect( isNull( bundle ) ).toBeFalse( "bundle [#arguments.name#] is not loaded" );
		return bundle;
	}

	private string function loadedBundleVersion( required string name ) {
		return loadedBundle( arguments.name ).getVersion().toString();
	}

	private string function embeddedMailVersion( required any bundle ) {
		var res = arguments.bundle.getResource( "META-INF/maven/com.sun.mail/jakarta.mail/pom.properties" );
		expect( isNull( res ) ).toBeFalse( "embedded jakarta.mail pom.properties is missing" );
		var props = new java:java.util.Properties();
		var stream = res.openStream();
		try {
			props.load( stream );
		}
		finally {
			stream.close();
		}
		return props.getProperty( "version" );
	}

	private boolean function isPatchedBundle( required string version ) {
		var parts = listToArray( arguments.version, "." );
		var major = parts[ 1 ] + 0;
		var minor = arrayLen( parts ) >= 2 ? parts[ 2 ] + 0 : 0;
		var patch = arrayLen( parts ) >= 3 ? parts[ 3 ] + 0 : 0;
		if ( major != 1 ) return major > 1;
		if ( minor != 6 ) return minor > 6;
		return patch >= 1;
	}

}
