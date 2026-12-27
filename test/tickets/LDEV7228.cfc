component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV7228" {

	function beforeAll() {
		variables.host = cgi.server_name;
		if ( val( cgi.server_port ) > 0 && cgi.server_port != 80 ) variables.host &= ":" & cgi.server_port;
		variables.urlPath = "http://" & variables.host & createURI( "LDEV7228/delay.cfm" );
		variables.outDir = getDirectoryFromPath( getCurrentTemplatePath() ) & "LDEV7228/";
		variables.taskNames = [];
	}

	function afterAll() {
		for ( var name in variables.taskNames ) {
			try {
				cfschedule( action="delete", task=name );
			}
			catch ( any e ) {}
			var out = variables.outDir & name & ".out";
			if ( fileExists( out ) ) fileDelete( out );
		}
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-7228 Classic Scheduler HTTP read timeout follows requestTimeout", body=function() {

			it( title="a response delayed 6.4s succeeds with requestTimeout=18", body=function() {
				var res = runTask( delay=6400, requestTimeout=18, waitMax=30000 );
				expect( res.calls ).toBe( 1, "endpoint calls" );
				// the scheduler only publishes when the HTTP call did not fail (the file content is not checked here)
				expect( res.published ).toBeTrue( "task should succeed, scheduler log: " & res.log );
			});

			it( title="a response delayed beyond requestTimeout times out and is not replayed", body=function() {
				var res = runTask( delay=4000, requestTimeout=2, waitMax=15000 );
				expect( res.calls ).toBe( 1, "endpoint calls" );
				expect( res.published ).toBeFalse( "task should have timed out after 2s" );
				if ( len( res.log ) ) expect( res.log ).toInclude( "ERROR", "scheduler log: " & res.log );
			});

		});
	}

	private struct function runTask( required numeric delay, required numeric requestTimeout, required numeric waitMax ) {
		var id = lCase( createUUID() );
		var name = "LDEV7228-" & id;
		arrayAppend( variables.taskNames, name );
		var counter = getTempDirectory() & "ldev7228-" & id & ".cnt";
		var out = variables.outDir & name & ".out";
		if ( fileExists( out ) ) fileDelete( out );
		var start = dateAdd( "d", 1, now() );
		cfschedule(
			action="update",
			task=name,
			url=variables.urlPath & "?id=" & id & "&delay=" & arguments.delay,
			interval="daily",
			startdate=dateFormat( start, "yyyy-mm-dd" ),
			starttime="00:00:00",
			requestTimeout=arguments.requestTimeout,
			publish=true,
			path=variables.outDir,
			file=name & ".out"
		);

		var t0 = getTickCount();
		cfschedule( action="run", task=name );

		// action=run executes the task in its own thread; wait for the published file or an error in the scheduler log
		while ( getTickCount() - t0 < arguments.waitMax ) {
			if ( fileExists( out ) ) break;
			if ( findNoCase( "ERROR", schedulerLog( name ) ) ) break;
			sleep( 200 );
		}
		// let the endpoint finish and give a possible (wrong) retry a chance to reach it
		sleep( arguments.delay + 1500 );
		var calls = fileExists( counter ) ? val( fileRead( counter ) ) : 0;
		if ( fileExists( counter ) ) fileDelete( counter );
		return { task: name, published: fileExists( out ), calls: calls, log: schedulerLog( name ) };
	}

	private string function schedulerLog( required string taskName ) {
		var result = "";
		for ( var dir in [ expandPath( "{lucee-server}/logs" ), expandPath( "{lucee-web}/logs" ) ] ) {
			var lf = dir & "/scheduler.log";
			if ( !fileExists( lf ) ) continue;
			for ( var line in listToArray( fileRead( lf ), chr( 10 ) ) ) {
				if ( find( "schedule task:" & arguments.taskName, line ) ) result &= line & chr( 10 );
			}
		}
		return result;
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & arguments.calledName;
	}
}
