component extends="org.lucee.cfml.test.LuceeTestCase" labels="thread" {

	function run( testResults, testBox ) {
		describe( "LDEV-4398 runAsync().then() does not block the caller", function() {

			it( "then() returns before the previous future is done", function() {
				var start = getTickCount();
				var f = runAsync( function() {
					sleep( 1000 );
					return 1;
				}).then( function( v ) {
					return v + 1;
				});
				var defined = getTickCount() - start;
				expect( defined ).toBeLT( 500 );
				expect( f.get() ).toBe( 2 );
			});

			it( "chains of different futures run in parallel", function() {
				var step = function( v ) {
					sleep( 500 );
					return ( v ?: 0 ) + 1;
				};
				var start = getTickCount();
				var futures = [];
				loop times=3 {
					arrayAppend( futures, runAsync( step ).then( step ).then( step ) );
				}
				var results = [];
				for ( var f in futures ) arrayAppend( results, f.get() );
				var took = getTickCount() - start;
				expect( results ).toBe( [ 3, 3, 3 ] );
				// sequential would be 4500ms, parallel about 1500ms
				expect( took ).toBeLT( 3000 );
			});

			it( "an error in the chain reaches the error handler", function() {
				var f = runAsync( function() {
					sleep( 200 );
					throw( message="LDEV4398 boom" );
				}).then( function( v ) {
					return "not called";
				}).error( function( e ) {
					return "handled: " & e.message;
				});
				expect( f.get() ).toBe( "handled: LDEV4398 boom" );
			});

			it( "an error in the chain without handler is thrown by get()", function() {
				var f = runAsync( function() {
					throw( message="LDEV4398 boom2" );
				}).then( function( v ) {
					return "not called";
				});
				expect( function() {
					f.get();
				}).toThrow( regex="LDEV4398 boom2" );
			});

			it( "error() passes the value through when there is no error", function() {
				var f = runAsync( function() {
					return 5;
				}).error( function( e ) {
					return -1;
				}).then( function( v ) {
					return v * 2;
				});
				expect( f.get() ).toBe( 10 );
			});
		});
	}
}
