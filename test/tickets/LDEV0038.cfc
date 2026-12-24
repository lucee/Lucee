component extends="org.lucee.cfml.test.LuceeTestCase" {

	private string function scriptForIn( required array arr ) {
		var result = "";
		for ( var e in arguments.arr ) {
			result &= "[" & ( isNull( e ) ? "null" : e ) & "]";
		}
		return result;
	}

	private string function tagLoopArray( required array arr ) {
		var result = "";
		loop array=arguments.arr index="local.i" item="local.v" {
			result &= "[" & ( isNull( v ) ? "null" : v ) & "]";
		}
		return result;
	}

	private array function sparseArray() {
		var a = [];
		a[ 1 ] = "a";
		a[ 3 ] = "c";
		return a;
	}

	private array function arrayWithNull() {
		var a = [];
		a[ 1 ] = "a";
		a[ 2 ] = nullValue();
		a[ 3 ] = "c";
		return a;
	}

	private void function checks( required string mode ) {
		it( title="#arguments.mode#: script for-in skips the gap in a sparse array", body=function() {
			expect( scriptForIn( sparseArray() ) ).toBe( "[a][c]" );
		});

		it( title="#arguments.mode#: <cfloop array> skips the gap in a sparse array", body=function() {
			expect( tagLoopArray( sparseArray() ) ).toBe( "[a][c]" );
		});

		it( title="#arguments.mode#: script for-in and <cfloop array> behave the same for a sparse array", body=function() {
			expect( scriptForIn( sparseArray() ) ).toBe( tagLoopArray( sparseArray() ) );
		});

		it( title="#arguments.mode#: explicit nullValue() entries", body=function() {
			var tag = tagLoopArray( arrayWithNull() );
			expect( tag ).toBe( "[a][c]" );
			expect( scriptForIn( arrayWithNull() ) ).toBe( tag );
		});

		it( title="#arguments.mode#: normal arrays are unchanged", body=function() {
			expect( scriptForIn( [ "a", "b", "c" ] ) ).toBe( "[a][b][c]" );
			expect( tagLoopArray( [ "a", "b", "c" ] ) ).toBe( "[a][b][c]" );
			expect( scriptForIn( [] ) ).toBe( "" );
			expect( scriptForIn( [ 1, "x", true ] ) ).toBe( "[1][x][true]" );
		});

		it( title="#arguments.mode#: leading, trailing and consecutive gaps", body=function() {
			var a = [];
			a[ 2 ] = "b";
			a[ 3 ] = "d";
			a[ 6 ] = "f";
			expect( scriptForIn( a ) ).toBe( "[b][d][f]" );
			expect( scriptForIn( a ) ).toBe( tagLoopArray( a ) );

			var b = [];
			b[ 3 ] = "x";
			b[ 4 ] = "y";
			expect( scriptForIn( b ) ).toBe( "[x][y]" );
		});

		it( title="#arguments.mode#: loop variable keeps the last visited value", body=function() {
			var a = sparseArray();
			var last = "";
			for ( var e in a ) last = e;
			expect( last ).toBe( "c" );
		});

		it( title="#arguments.mode#: body changing the next element is seen", body=function() {
			var a = [ "a", "b", "c" ];
			var result = [];
			for ( var e in a ) {
				arrayAppend( result, e );
				if ( arrayLen( result ) == 1 ) a[ 2 ] = "CHANGED";
			}
			expect( result ).toBe( [ "a", "CHANGED", "c" ] );

			var b = [ "a", "b", "c" ];
			var tagResult = [];
			loop array=b item="local.v" {
				arrayAppend( tagResult, v );
				if ( arrayLen( tagResult ) == 1 ) b[ 2 ] = "CHANGED";
			}
			expect( tagResult ).toBe( [ "a", "CHANGED", "c" ] );
		});

		it( title="#arguments.mode#: body deleting the next element is seen", body=function() {
			var a = [ "a", "b", "c" ];
			var result = [];
			for ( var e in a ) {
				arrayAppend( result, e );
				if ( arrayLen( result ) == 1 ) arrayDeleteAt( a, 2 );
			}
			expect( result ).toBe( [ "a", "c" ] );

			var b = [ "a", "b", "c" ];
			var tagResult = [];
			loop array=b item="local.v" {
				arrayAppend( tagResult, v );
				if ( arrayLen( tagResult ) == 1 ) arrayDeleteAt( b, 2 );
			}
			expect( tagResult ).toBe( [ "a", "c" ] );
		});

		it( title="#arguments.mode#: body setting the next element to null skips it", body=function() {
			var a = [ "a", "b", "c" ];
			var result = [];
			for ( var e in a ) {
				arrayAppend( result, e );
				if ( arrayLen( result ) == 1 ) a[ 2 ] = nullValue();
			}
			expect( result ).toBe( [ "a", "c" ] );
		});

		it( title="#arguments.mode#: array ending in null elements", body=function() {
			var a = [ "a", "b" ];
			a[ 3 ] = nullValue();
			a[ 4 ] = nullValue();
			expect( scriptForIn( a ) ).toBe( "[a][b]" );
			var allNull = [];
			allNull[ 2 ] = nullValue();
			expect( scriptForIn( allNull ) ).toBe( "" );
		});

		it( title="#arguments.mode#: structs with null values are still visited", body=function() {
			var s = [ "one": "one", "two": nullValue(), "three": "three" ];
			var keys = [];
			for ( var k in s ) arrayAppend( keys, k );
			arraySort( keys, "text" );
			expect( keys ).toBe( [ "one", "three", "two" ] );
		});
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-38 partial null support", body=function() {
			beforeEach( function() {
				application action="update" nullSupport=false;
			});
			checks( "partial" );
		});

		describe( title="LDEV-38 full null support", body=function() {
			beforeEach( function() {
				application action="update" nullSupport=true;
			});
			afterEach( function() {
				application action="update" nullSupport=false;
			});
			checks( "full" );
		});
	}
}
