component extends="org.lucee.cfml.test.LuceeTestCase" labels="xml" {

	function beforeAll() {
		variables.uri = createURI( "LDEV7079" );
		variables.dir = getTempDirectory() & "ldev7079-" & createUUID() & "/";
		directoryCreate( dir );

		// referenced by the documents below; local files only
		variables.markerText = "ldev7079marker";
		variables.markerFile = dir & "marker.txt";
		fileWrite( markerFile, markerText );
		variables.markerElementFile = dir & "marker-element.txt";
		fileWrite( markerElementFile, "<#markerText#/>" );

		fileWrite( dir & "note.xsd", '<?xml version="1.0"?>
<xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
	<xs:element name="note" type="xs:string"/>
</xs:schema>' );

		fileWrite( dir & "entity-feed.xml", '<?xml version="1.0"?>
<!DOCTYPE rss [ <!ENTITY ent SYSTEM "#toURI( markerFile )#"> ]>
<rss version="2.0"><channel><title>&ent;</title><link>https://lucee.org</link><description>d</description>
<item><title>i1</title><link>https://lucee.org/1</link><description>x</description></item>
</channel></rss>' );

		fileWrite( dir & "plain-feed.xml", '<?xml version="1.0"?>
<rss version="2.0"><channel><title>plain feed</title><link>https://lucee.org</link><description>d</description>
<item><title>i1</title><link>https://lucee.org/1</link><description>x</description></item>
<item><title>i2</title><link>https://lucee.org/2</link><description>y</description></item>
</channel></rss>' );
	}

	function afterAll() {
		if ( directoryExists( variables.dir ) ) directoryDelete( variables.dir, true );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7079 xmlValidate(xml) uses the configured parser settings", function() {

			it( "a DOCTYPE with an external entity is rejected by default", function() {
				var res = call( "validate-entity", "default" );
				expect( res.marker ).toBeFalse();
				expect( res.status ).toBeFalse();
				expect( res.message ).toInclude( "DOCTYPE" );
			});

			it( "xmlFeatures allowing DOCTYPE and entities restores the old behaviour", function() {
				var res = call( "validate-entity", "open" );
				expect( res.marker ).toBeTrue();
			});

			it( "a schema named in the document is not loaded by default", function() {
				var res = call( "validate-schemalocation", "default" );
				expect( res.status ).toBeFalse();
			});

			it( "a schema named in the document is loaded when secure is false", function() {
				var res = call( "validate-schemalocation", "schemas" );
				expect( res.status ).toBeTrue( res.message );
			});

			it( "two argument xmlValidate still works", function() {
				var res = call( "validate-validator", "default" );
				expect( res.status ).toBeTrue( res.message );
			});
		});

		describe( "LDEV-7079 cffeed read uses the configured parser settings", function() {

			it( "a DOCTYPE with an external entity is rejected by default", function() {
				var res = call( "feed-entity", "default" );
				expect( res.marker ).toBeFalse();
				expect( res.message ).toInclude( "DOCTYPE" );
			});

			it( "xmlFeatures allowing DOCTYPE and entities restores the old behaviour", function() {
				var res = call( "feed-entity", "open" );
				expect( res.title ).toBe( markerText );
			});

			it( "a normal feed still works", function() {
				var res = call( "feed-plain", "default" );
				expect( res.message ).toBe( "" );
				expect( res.title ).toBe( "plain feed" );
				expect( res.items ).toBe( 2 );
			});
		});
	}

	private struct function call( required string action, required string scene ) {
		var result = _InternalRequest(
			template: "#uri#/LDEV7079.cfm",
			forms: {
				action: arguments.action,
				scene: arguments.scene,
				dir: variables.dir,
				markerText: variables.markerText,
				markerFile: toURI( variables.markerFile ),
				markerElementFile: toURI( variables.markerElementFile ),
				xsd: toURI( variables.dir & "note.xsd" )
			}
		).filecontent;
		return deserializeJSON( trim( result ) );
	}

	private string function toURI( required string path ) {
		return createObject( "java", "java.io.File" ).init( arguments.path ).toURI().toString();
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & "" & calledName;
	}
}
