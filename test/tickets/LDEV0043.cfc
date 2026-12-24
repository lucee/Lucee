component extends="org.lucee.cfml.test.LuceeTestCase" labels="array" {

	private string function traceRight( arr, initial ) {
		var cb = function( result, item, idx, a ) {
			return result & "[" & ( isNull( arguments.item ) ? "null" : arguments.item ) & "@" & arguments.idx & "/" & arrayLen( arguments.a ) & "]";
		};
		if ( isNull( arguments.initial ) ) return arrayReduceRight( arguments.arr, cb ) & "";
		return arrayReduceRight( arguments.arr, cb, arguments.initial );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-43 arrayReduceRight() / array.reduceRight()", function() {

			it( title="BIF concatenates from right to left (Adobe docs example)", body=function() {
				var data = [ '1', '2', '3', '4', '5', '6' ];
				expect( arrayReduceRight( data, function( previous, next ) { return previous & next; }, "" ) ).toBe( "654321" );
				var data2 = [ 3, 5, 7, 9, 11 ];
				expect( arrayReduceRight( data2, function( previous, next ) { return previous & next; }, "" ) ).toBe( "119753" );
			});

			it( title="member function reduceRight()", body=function() {
				var data = [ 3, 5, 7, 9, 11 ];
				expect( data.reduceRight( function( previous, next ) { return previous & next; }, "" ) ).toBe( "119753" );
			});

			it( title="callback receives result, item, index, array; visits indexes from len down to 1", body=function() {
				expect( traceRight( [ "a", "b", "c" ], "" ) ).toBe( "[c@3/3][b@2/3][a@1/3]" );
			});

			it( title="cfdocs example with index", body=function() {
				var myArray = [ "a", "b", "c", "d" ];
				expect( arrayReduceRight( myArray, function( prev, next, idx, arr ) { return prev & next & idx; }, "" ) ).toBe( "d4c3b2a1" );
			});

			it( title="result is the reverse-order mirror of arrayReduce()", body=function() {
				var arr = [ "x", "y", "z" ];
				var cb = function( r, v ) { return r & v; };
				expect( arrayReduceRight( arr, cb, "" ) ).toBe( arrayReduce( arrayReverse( arr ), cb, "" ) );
			});

			it( title="without initialValue behaves like arrayReduce(): first callback gets null as result", body=function() {
				var seen = [];
				var res = arrayReduceRight( [ "a", "b" ], function( r, v, i ) {
					arrayAppend( seen, ( isNull( arguments.r ) ? "null" : arguments.r ) & ":" & arguments.v );
					return arguments.v;
				} );
				expect( arrayToList( seen ) ).toBe( "null:b,b:a" );
				expect( res ).toBe( "a" );
				// compare with reduce
				var seenL = [];
				arrayReduce( [ "a", "b" ], function( r, v, i ) {
					arrayAppend( seenL, ( isNull( arguments.r ) ? "null" : arguments.r ) & ":" & arguments.v );
					return arguments.v;
				} );
				expect( arrayToList( seenL ) ).toBe( "null:a,a:b" );
			});

			it( title="empty array returns the initialValue, or null without one", body=function() {
				var calls = 0;
				expect( arrayReduceRight( [], function( r, v ) { calls++; return r; }, "init" ) ).toBe( "init" );
				expect( calls ).toBe( 0 );
				expect( isNull( arrayReduceRight( [], function( r, v ) { calls++; return r; } ) ) ).toBeTrue();
				expect( calls ).toBe( 0 );
			});

			it( title="null elements and sparse arrays are visited (same as arrayReduce, LDEV-4023)", body=function() {
				var arr = [ "first", nullValue(), "third" ];
				expect( traceRight( arr, "" ) ).toBe( "[third@3/3][null@2/3][first@1/3]" );

				var sparse = [];
				sparse[ 1 ] = "a";
				sparse[ 3 ] = "c";
				expect( arrayLen( sparse ) ).toBe( 3 );
				expect( traceRight( sparse, "" ) ).toBe( "[c@3/3][null@2/3][a@1/3]" );
			});

			it( title="named arguments and aliases", body=function() {
				var data = [ "a", "b", "c" ];
				expect( arrayReduceRight( array=data, callback=function( r, v ) { return r & v; }, initialValue="" ) ).toBe( "cba" );
			});

			it( title="does not modify the source array", body=function() {
				var data = [ "a", "b", "c" ];
				arrayReduceRight( data, function( r, v ) { return r & v; }, "" );
				expect( arrayToList( data ) ).toBe( "a,b,c" );
			});

		});
	}
}
