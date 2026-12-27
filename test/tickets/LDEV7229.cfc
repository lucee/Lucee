component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV7229" {

	function beforeAll() {
		variables.host = cgi.server_name;
		if ( val( cgi.server_port ) > 0 && cgi.server_port != 80 ) variables.host &= ":" & cgi.server_port;
		variables.urlPath = "http://" & variables.host & createURI( "LDEV7229/response.cfm" );
		variables.outDir = getDirectoryFromPath( getCurrentTemplatePath() ) & "LDEV7229/";
		variables.taskNames = [];
		variables.files = [];
	}

	function afterAll() {
		for ( var name in variables.taskNames ) {
			try {
				cfschedule( action="delete", task=name );
			}
			catch ( any e ) {}
		}
		for ( var f in variables.files ) {
			if ( fileExists( f ) ) fileDelete( f );
		}
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-7229 Classic Scheduler publish writes the response body", body=function() {

			it( title="publishes the full body of a response with Content-Length", body=function() {
				checkPublished( mode="fixed", resolveURL=false );
			});

			it( title="publishes the full body of a chunked response", body=function() {
				checkPublished( mode="chunked", resolveURL=false );
			});

			it( title="publishes the full body with resolveURL=true", body=function() {
				checkPublished( mode="fixed", resolveURL=true );
			});

		});
	}

	private void function checkPublished( required string mode, required boolean resolveURL ) {
		var id = lCase( createUUID() );
		var name = "LDEV7229-" & id;
		arrayAppend( variables.taskNames, name );
		var fileName = name & ".out";
		var out = variables.outDir & fileName;
		arrayAppend( variables.files, out );
		if ( fileExists( out ) ) fileDelete( out );
		var start = dateAdd( "d", 1, now() );

		cfschedule(
			action="update",
			task=name,
			url=variables.urlPath & "?mode=" & arguments.mode,
			interval="daily",
			startdate=dateFormat( start, "yyyy-mm-dd" ),
			starttime="00:00:00",
			requestTimeout=18,
			publish=true,
			resolveurl=arguments.resolveURL,
			path=variables.outDir,
			file=fileName
		);
		cfschedule( action="run", task=name );

		// action=run executes the task in its own thread
		var waited = 0;
		while ( !fileExists( out ) && waited < 15000 ) {
			sleep( 100 );
			waited += 100;
		}
		expect( fileExists( out ) ).toBeTrue( "published file was not created" );
		sleep( 500 ); // let the write finish
		var bytes = fileReadBinary( out );
		expect( charsetEncode( bytes, "utf-8" ) ).toBe( "fictional job finished", "published #arrayLen( bytes )# bytes" );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & arguments.calledName;
	}
}
