component extends="org.lucee.cfml.test.LuceeTestCase" labels="extensions" {

	function run( testResults, testBox ) {
		describe( "Test suite for LDEV-6486 (Require-Extension since for mail/ftp)", function() {

			it( title="RHExtension parses since= on a GAV Require-Extension entry", body=function( currentSpec ) {
				var RHExtension = createObject( "java", "lucee.runtime.extension.RHExtension" );
				var ed = RHExtension.toExtensionDefinition( "org.lucee:mail-extension:1.1.0.10-SNAPSHOT;since=7.1.0.0" );
				expect( isNull( ed.getSince() ) ).toBeFalse( "since= was not parsed" );
				expect( ed.getSince().toString() ).toBe( "7.1.0.0" );
			});

			it( title="mail-extension is in Minimal-Extension without since= (LDEV-6589, nothing is installed on a minor update)", body=function( currentSpec ) {
				var ed = findRequired( "mail-extension" );
				expect( isNull( ed ) ).toBeFalse( "mail-extension missing from Minimal-Extension" );
				expect( isNull( ed.getSince() ) ).toBeTrue( "mail-extension has a since=" );
			});

			it( title="ftp-extension is in Minimal-Extension without since= (LDEV-6589, nothing is installed on a minor update)", body=function( currentSpec ) {
				var ed = findRequired( "ftp-extension" );
				expect( isNull( ed ) ).toBeFalse( "ftp-extension missing from Minimal-Extension" );
				expect( isNull( ed.getSince() ) ).toBeTrue( "ftp-extension has a since=" );
			});

		});
	}

	private any function findRequired( required string artifactId ) {
		var info = getPageContext().getConfig().getFactory().getEngine().getInfo();
		var it = info.getMinimalExtension().iterator();
		while ( it.hasNext() ) {
			var ed = it.next();
			if ( ( ed.getArtifactId() ?: "" ) == arguments.artifactId ) return ed;
		}
		return javaCast( "null", "" );
	}
}
