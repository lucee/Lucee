component extends="org.lucee.cfml.test.LuceeTestCase" labels="log" {

	variables.ticket = listFirst( getFileFromPath( getCurrentTemplatePath() ), "." );
	variables.logDir = getTempDirectory() & variables.ticket & "/";

	function beforeAll() {
		directoryCreate( variables.logDir, true, true );
	}

	function afterAll() {
		try {
			if ( directoryExists( variables.logDir ) ) directoryDelete( variables.logDir, true );
		}
		catch ( e ) {
			// the resource appender keeps the log file open until its stream timeout
		}
	}

	function run( testResults, testBox ) {
		describe( title="#variables.ticket# XML layout with a missing or invalid properties argument", body=function() {

			it( title="properties argument missing", body=function( currentSpec ) {
				checkLog( "" );
			} );

			it( title="properties argument invalid", body=function( currentSpec ) {
				checkLog( "abc" );
			} );

			it( title="properties argument no", body=function( currentSpec ) {
				checkLog( "no" );
			} );

		} );
	}

	private function checkLog( required string props ) {
		var token = createGUID();
		var result = _InternalRequest( template: createURI( "index.cfm" ), url: { props: arguments.props, token: token } );
		expect( trim( result.filecontent ) ).toBe( "hello" );
		var file = variables.logDir & ( len( arguments.props ) ? arguments.props : "missing" ) & ".log";
		expect( fileExists( file ) ).toBeTrue( "the xml layout log did not write [#file#]" );
		expect( fileRead( file ) ).toInclude( "testing #token#" );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/#variables.ticket#/";
		return baseURI & calledName;
	}

}
