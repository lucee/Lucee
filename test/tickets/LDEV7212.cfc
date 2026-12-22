component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV7212" {

	variables.logDir = getTempDirectory() & "ldev7212/";

	function beforeAll() {
		cleanup();
		directoryCreate( variables.logDir, true, true );
	}

	function afterAll() {
		cleanup();
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-7212 XML layout writes a parsable log file", body=function() {

			it( title="log file can be parsed once the root element is closed", body=function( currentSpec ) {
				var doc = xmlParse( writeAndRead( "ldev7212-xml", "xml.log" ) );
				var events = xmlSearch( doc, "//*[local-name()='event']" );
				expect( arrayLen( events ) ).toBe( 2 );
				expect( events[ 1 ].xmlName ).toBe( "log4j:event" );
				expect( events[ 1 ].xmlAttributes.level ).toBe( "ERROR" );
				expect( events[ 1 ].xmlChildren[ 1 ].xmlText ).toInclude( "one" );
				expect( events[ 2 ].xmlChildren[ 1 ].xmlText ).toInclude( "two" );
			} );

			it( title="log file with location info can be parsed once the root element is closed", body=function( currentSpec ) {
				var doc = xmlParse( writeAndRead( "ldev7212-xml-location", "xml-location.log" ) );
				expect( arrayLen( xmlSearch( doc, "//*[local-name()='event']" ) ) ).toBe( 2 );
				expect( arrayLen( xmlSearch( doc, "//*[local-name()='locationInfo']" ) ) ).toBe( 2 );
			} );

		} );
	}

	private string function writeAndRead( required string log, required string fileName ) {
		_InternalRequest( template: createURI( "write.cfm" ), url: { log: arguments.log } );
		var file = variables.logDir & arguments.fileName;
		expect( fileExists( file ) ).toBeTrue( "the resource appender did not write [#file#]" );
		var content = fileRead( file );
		if ( !find( "</Events>", content ) ) content &= "</Events>";
		return content;
	}

	private void function cleanup() {
		// the log files can still be held open by the appender (Windows)
		try {
			if ( directoryExists( variables.logDir ) ) directoryDelete( variables.logDir, true );
		}
		catch ( any e ) {}
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/LDEV7212/";
		return baseURI & calledName;
	}

}
