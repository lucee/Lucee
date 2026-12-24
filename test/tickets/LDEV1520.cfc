component extends="org.lucee.cfml.test.LuceeTestCase" labels="debugging" {

	function run( testResults, testBox ) {
		describe( "LDEV-1520: Server-Timing response headers", function() {

			it( "does not add Server-Timing headers by default", function() {
				var headers = runRequest( {} );
				expect( serverTiming( headers ) ).toBeEmpty();
			} );

			it( "adds total and query timings when debuggingServerTiming is enabled", function() {
				var st = serverTiming( runRequest( { serverTiming: true, database: true } ) );
				expect( st ).notToBeEmpty();
				var all = arrayToList( st );
				expect( all ).toInclude( "total;dur=" );
				expect( all ).toInclude( "query;dur=" );
				expect( all ).toInclude( "query1;dur=" );
				expect( all ).toInclude( "query2;dur=" );
				for ( var entry in st ) {
					expect( entry ).toMatch( "^(total|query[0-9]*);dur=[0-9]+.[0-9]{3}(;desc=""[^""]*"")?$" );
				}
			} );

			it( "adds the total timing even when database debugging is disabled", function() {
				var st = serverTiming( runRequest( { serverTiming: true, database: false } ) );
				expect( arrayToList( st ) ).toInclude( "total;dur=" );
			} );

			it( "limits the number of per-query entries but keeps total and query with many queries", function() {
				var result = _InternalRequest( template: "/test/tickets/LDEV1520/test.cfm", urls: { serverTiming: true, database: true, queries: 300 } );
				expect( result.status ).toInclude( "200" );
				var st = serverTiming( result.headers );
				var perQuery = st.filter( function( entry ) { return reFind( "^query[0-9]+;", entry ) > 0; } );
				expect( perQuery.len() ).toBeGT( 0 );
				expect( perQuery.len() ).toBeLTE( 50 );
				var size = 0;
				for ( var entry in perQuery ) size += len( entry ) + 17;
				expect( size ).toBeLTE( 4096 );
				var all = arrayToList( st );
				expect( all ).toInclude( "total;dur=" );
				expect( all ).toMatch( "(^|,)query;dur=" );
			} );

			it( "does not fail when the response was already flushed", function() {
				var result = _InternalRequest( template: "/test/tickets/LDEV1520/test.cfm", urls: { serverTiming: true, database: true, flush: true } );
				expect( result.status ).toInclude( "200" );
				expect( result.filecontent ).toInclude( "done" );
			} );

		} );
	}

	private struct function runRequest( required struct urls ) {
		var result = _InternalRequest( template: "/test/tickets/LDEV1520/test.cfm", urls: arguments.urls );
		expect( result.status ).toInclude( "200" );
		return result.headers;
	}

	private array function serverTiming( required struct headers ) {
		var result = [];
		for ( var key in headers ) {
			if ( compareNoCase( key, "Server-Timing" ) == 0 ) {
				var v = headers[ key ];
				if ( isArray( v ) ) result.append( v, true );
				else arrayAppend( result, v );
			}
		}
		return result;
	}

}
