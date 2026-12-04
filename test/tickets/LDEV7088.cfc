component extends="org.lucee.cfml.test.LuceeTestCase" labels="xml" {

	function beforeAll() {
		variables.root = getTempDirectory() & "LDEV7088-" & createUUID() & "/";
		directoryCreate( root, true );
		variables.xmlFile = root & "doc.xml";
		fileWrite( xmlFile, "<root><a>from-file</a></root>" );
		variables.xslFile = root & "style.xsl";
		fileWrite( xslFile, '<?xml version="1.0"?><xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"><xsl:output method="text"/><xsl:template match="/"><xsl:value-of select="/root/a"/></xsl:template></xsl:stylesheet>' );
		variables.xsdFile = root & "schema.xsd";
		fileWrite( xsdFile, '<?xml version="1.0"?><xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema"><xs:element name="root"><xs:complexType><xs:sequence><xs:element name="a" type="xs:string"/></xs:sequence></xs:complexType></xs:element></xs:schema>' );
		variables.xmlText = "<root><a>from-text</a></root>";
		variables.uri = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/LDEV7088/";
	}

	function afterAll() {
		if ( directoryExists( variables.root ) ) directoryDelete( variables.root, true );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7088 only xmlParse() treats a string as a path", function() {

			it( "xmlParse() still reads a path", function() {
				var doc = xmlParse( xmlFile );
				expect( doc.root.a.xmlText ).toBe( "from-file" );
			});

			it( "xmlParse() still accepts xml text", function() {
				expect( xmlParse( xmlText ).root.a.xmlText ).toBe( "from-text" );
			});

			it( "isValid( xml ) is false for a path and true for xml text", function() {
				expect( isValid( "xml", xmlFile ) ).toBeFalse();
				expect( isValid( "xml", xmlText ) ).toBeTrue();
			});

			it( "an xml typed argument does not accept a path", function() {
				var udf = function( required xml x ) { return "called"; };
				expect( udf( xmlText ) ).toBe( "called" );
				expect( function() { udf( xmlFile ); } ).toThrow();
			});

			it( "an xml typed return value does not accept a path", function() {
				var typed = new LDEV7088.Typed();
				expect( typed.ok( xmlText ) ).toBe( xmlText );
				expect( function() { typed.ok( xmlFile ); } ).toThrow();
			});

			it( "cfparam type=xml does not accept a path", function() {
				expect( function() {
					param name="local.p" type="xml" default="#xmlFile#";
				}).toThrow();
			});

			it( "xmlSearch() does not read a file for a string", function() {
				expect( function() { xmlSearch( xmlFile, "//a" ); } ).toThrow();
				expect( xmlSearch( xmlParse( xmlFile ), "//a" )[ 1 ].xmlText ).toBe( "from-file" );
				expect( xmlSearch( xmlText, "//a" )[ 1 ].xmlText ).toBe( "from-text" );
			});

			it( "xmlTransform() does not read the xml from a path, the stylesheet can still be a path", function() {
				expect( function() { xmlTransform( xmlFile, fileRead( xslFile ) ); } ).toThrow();
				expect( xmlTransform( xmlText, xslFile ) ).toBe( "from-text" );
				expect( xmlTransform( xmlParse( xmlFile ), xslFile ) ).toBe( "from-file" );
			});

			it( "xmlValidate() does not read the xml from a path, the schema can still be a path", function() {
				var ok = xmlValidate( xmlText, xsdFile );
				expect( ok.status ).toBeTrue();
				expect( function() { xmlValidate( xmlFile, xsdFile ); } ).toThrow();
				expect( xmlValidate( xmlParse( xmlFile ), xsdFile ).status ).toBeTrue();
			});

			it( "xmlChildPos(), xmlElemNew() and xmlGetNodeType() do not take a path", function() {
				expect( function() { xmlChildPos( xmlFile, "a", 1 ); } ).toThrow();
				expect( function() { xmlElemNew( xmlFile, "b" ); } ).toThrow();
				expect( function() { xmlGetNodeType( xmlFile ); } ).toThrow();
			});

			it( "a remote function with an xml argument does not accept a path", function() {
				var good = _InternalRequest( template: uri & "Remote.cfc", urls: { method: "echo", x: xmlText } ).filecontent;
				expect( good ).toInclude( "called" );
				expect( function() {
					_InternalRequest( template: uri & "Remote.cfc", urls: { method: "echo", x: xmlFile } );
				}).toThrow();
			});

		});
	}

}
