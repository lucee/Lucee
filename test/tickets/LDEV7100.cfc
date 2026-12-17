component extends="org.lucee.cfml.test.LuceeTestCase" labels="array" {

	function run( testResults, testBox ) {
		describe( "LDEV-7100 array member functions next to calling a function stored at an index", function() {

			it( title="member functions on an array of structs work", body=function( currentSpec ) {
				var props = [ { name: "a" }, { name: "b" }, { name: "c" } ];
				var names = {};
				props.each( function( item ) {
					names[ item.name ] = true;
				} );
				expect( structCount( names ) ).toBe( 3 );
				expect( props.len() ).toBe( 3 );
				expect( props.map( function( item ) { return item.name; } ).toList() ).toBe( "a,b,c" );
				expect( props.filter( function( item ) { return item.name != "b"; } ).len() ).toBe( 2 );
			});

			it( title="member functions on an array of functions still call the member function", body=function( currentSpec ) {
				var fns = [ function() { return 1; }, function() { return 2; } ];
				var total = 0;
				fns.each( function( fn ) {
					total += fn();
				} );
				expect( total ).toBe( 3 );
				expect( fns.len() ).toBe( 2 );
			});

			it( title="myarray[ index ]() still calls the function stored at that index", body=function( currentSpec ) {
				var fns = [ function() { return "first"; }, function( x ) { return x * 2; } ];
				expect( fns[ 1 ]() ).toBe( "first" );
				expect( fns[ 2 ]( 21 ) ).toBe( 42 );
				var i = 2;
				expect( fns[ i ]( x=5 ) ).toBe( 10 );
			});

			it( title="calling an index that holds no function still throws", body=function( currentSpec ) {
				var arr = [ 1, 2 ];
				expect( function() {
					arr[ 1 ]();
				}).toThrow();
			});

		});
	}

}
