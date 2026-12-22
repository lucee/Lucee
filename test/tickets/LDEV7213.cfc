component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV7213" {

	variables.logDir = getTempDirectory() & "ldev7213/";

	function beforeAll() {
		cleanup();
		directoryCreate( variables.logDir, true, true );
	}

	function afterAll() {
		cleanup();
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-7213 JSON layout writes the thread name", body=function() {

			it( title="thread contains the thread name, threadId and threadPriority contain the id and priority", body=function( currentSpec ) {
				_InternalRequest( template: createURI( "write.cfm" ) );
				var file = variables.logDir & "json.log";
				expect( fileExists( file ) ).toBeTrue( "the resource appender did not write [#file#]" );

				var entries = [];
				for ( var line in listToArray( fileRead( file ), chr( 10 ) ) ) {
					if ( len( trim( line ) ) ) arrayAppend( entries, deserializeJSON( line ) );
				}
				expect( arrayLen( entries ) ).toBe( 1 );
				var entry = entries[ 1 ];
				expect( entry.message ).toBe( "hello json" );
				expect( isSimpleValue( entry.thread ) ).toBeTrue( serializeJSON( entry ) );
				expect( len( entry.thread ) ).toBeGT( 0 );
				expect( isNumeric( entry.threadId ) ).toBeTrue( serializeJSON( entry ) );
				expect( entry.threadPriority ).toBeBetween( 1, 10 );
			} );

		} );
	}

	private void function cleanup() {
		// the log file can still be held open by the appender (Windows)
		try {
			if ( directoryExists( variables.logDir ) ) directoryDelete( variables.logDir, true );
		}
		catch ( any e ) {}
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/LDEV7213/";
		return baseURI & calledName;
	}

}
