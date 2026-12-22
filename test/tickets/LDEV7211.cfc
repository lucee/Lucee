import lucee.runtime.extension.RHExtension;
import java.util.ArrayList;

component extends="org.lucee.cfml.test.LuceeTestCase" labels="extension" {

	function beforeAll() {
		// a group no Maven provider is configured for: a lookup that misses the local file fails right away
		// with "no endpoint" and never waits for a Maven repository, so the tests do not depend on network timing
		variables.groupId = "org.lucee.ldev7211";
		variables.artifactId = "ldev7211-test-extension";
		variables.version = "1.0.0.0";
		variables.id = createUUID();
		variables.dir = getPageContext().getConfig().getLocalExtensionProviderDirectory();
		variables.lex = dir.getRealResource( artifactId & "-" & version & ".lex" );

		var tmp = getTempDirectory() & "ldev7211-" & createUUID() & "/";
		directoryCreate( tmp & "META-INF" );
		fileWrite( tmp & "META-INF/MANIFEST.MF", 'Manifest-Version: 1.0
version: "#version#"
id: "#id#"
groupId: "#groupId#"
artifactId: "#artifactId#"
name: "LDEV-7211 test extension"
description: "only used by the LDEV-7211 test"
release-type: "server"
' );
		zip action="zip" source=tmp file=lex.getAbsolutePath() overwrite=true;
		directoryDelete( tmp, true );
	}

	function afterAll() {
		// Lucee can rename the file in extensions/available to its storage name, remove every copy
		loop array=directoryList( dir.getAbsolutePath(), false, "path", "*ldev7211*" ) item="local.f" {
			fileDelete( f );
		}
		// resolving a definition must never deploy the extension
		var installed = extensionList().filter( ( row ) => row.id == id );
		expect( installed.recordCount ).toBe( 0, "the LDEV-7211 test extension was deployed" );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7211 a required extension given as maven coordinate resolves from extensions/available", function() {

			it( "resolves the coordinate to the local extension file, without a Maven repository", function() {
				var ed = RHExtension::toExtensionDefinition( "#groupId#:#artifactId#:#version#" );
				expect( isNull( ed ) ).toBeFalse( "the coordinate [#groupId#:#artifactId#:#version#] was not resolved" );
				expect( ed.getId() ).toBe( id );
				expect( ed.getVersion() ).toBe( version );
			});

			it( "resolves the coordinate with lite suffix and since directive, as in Require-Extension", function() {
				var malformed = new ArrayList();
				var unresolved = new ArrayList();
				var list = RHExtension::toExtensionDefinitions( "#groupId#:#artifactId#:#version#:lite;since=9.0.0.0", malformed, unresolved );
				expect( list.size() ).toBe( 1 );
				expect( list.get( 0 ).getId() ).toBe( id );
				expect( malformed.size() ).toBe( 0 );
				expect( unresolved.size() ).toBe( 0 );
			});

			it( "does not use a local extension file with another version, and does not call that malformed", function() {
				var malformed = new ArrayList();
				var unresolved = new ArrayList();
				var list = RHExtension::toExtensionDefinitions( "#groupId#:#artifactId#:1.0.0.1", malformed, unresolved );
				expect( list.size() ).toBe( 0 );
				expect( malformed.size() ).toBe( 0, "a valid coordinate that cannot be resolved is not malformed" );
				expect( unresolved.size() ).toBe( 1 );
			});

		});
	}

}
