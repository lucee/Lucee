component extends="org.lucee.cfml.test.LuceeTestCase" labels="debugging,caching" {

	function run( testResults, testBox ) {
		describe( "LDEV-1673: debug query cache type is independent of debugQueryUsage", function() {

			it( "reports the cache type of cached queries when query usage debugging is disabled", function() {
				var rows = runRequest( false );
				expect( rows ).toHaveLength( 5 );
				// cfquery QoQ: first execution, cached execution
				expect( rows[ 2 ].cacheType ).toBe( "timespan" );
				// queryExecute QoQ: first execution, cached execution
				expect( rows[ 4 ].cacheType ).toBe( "timespan" );
				// uncached query
				expect( rows[ 5 ].cacheType ).toBe( "" );
			} );

			it( "reports the cache type of cached queries when query usage debugging is enabled", function() {
				var rows = runRequest( true );
				expect( rows ).toHaveLength( 5 );
				expect( rows[ 2 ].cacheType ).toBe( "timespan" );
				expect( rows[ 4 ].cacheType ).toBe( "timespan" );
				expect( rows[ 5 ].cacheType ).toBe( "" );
			} );

			it( "does not mark the execution that filled the cache as cached", function() {
				loop array=[ false, true ] item="local.usage" {
					var rows = runRequest( usage );
					expect( rows[ 1 ].cacheType ).toBe( "", "query usage debugging: #usage#" );
					expect( rows[ 3 ].cacheType ).toBe( "", "query usage debugging: #usage#" );
				}
			} );

			it( "still only collects query usage when query usage debugging is enabled", function() {
				var off = runRequest( false );
				var on = runRequest( true );
				for ( var row in off ) expect( row.hasUsage ).toBeFalse();
				for ( var row in on ) expect( row.hasUsage ).toBeTrue();
			} );

		} );
	}

	private array function runRequest( required boolean queryUsage ) {
		var result = _InternalRequest(
			template: "/test/tickets/LDEV1673/test.cfm",
			urls: { queryUsage: arguments.queryUsage, suffix: lCase( hash( createUUID() ) ) }
		);
		return deserializeJSON( trim( result.filecontent ) );
	}

}
