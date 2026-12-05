component extends="org.lucee.cfml.test.LuceeTestCase" labels="syntax" {

	function switchDefault( required numeric input ) {
		switch ( arguments.input ) {
			case 1:
				return "item 1";
			case 2:
				return "item 2";
			default:
				return "its default";
		}
	}

	function switchCase( required numeric input ) {
		switch ( arguments.input ) {
			case 1:
				return "case 1";
			case 2:
			default:
				return "its default inside case 2";
			case 3:
				return "case 3";
		}
	}

	function switchDefaultFirst( required string input ) {
		switch ( arguments.input ) {
			default:
				return "default";
			case "a":
				return "a";
			case "b":
				return "b";
		}
	}

	// the default case falls through into the next case, as in ACF and ECMAScript
	function switchFallThrough( required numeric input ) {
		var out = "";
		switch ( arguments.input ) {
			case 1:
				out &= "1";
			default:
				out &= "d";
			case 2:
				out &= "2";
				break;
			case 3:
				out &= "3";
		}
		return out;
	}

	function switchDefaultBreak( required numeric input ) {
		var out = "";
		switch ( arguments.input ) {
			case 1:
				out &= "1";
				break;
			default:
				out &= "d";
				break;
			case 2:
				out &= "2";
		}
		return out;
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-3061 switch with a default case that isn't the last one", body=function() {

			it( title="checking switch with normal default", body=function( currentSpec ) {
				expect( switchDefault( 1 ) ).toBe( "item 1" );
				expect( switchDefault( 2 ) ).toBe( "item 2" );
				expect( switchDefault( -1 ) ).toBe( "its default" );
			});

			it( title="checking switch with separate default", body=function( currentSpec ) {
				expect( switchCase( 1 ) ).toBe( "case 1" );
				expect( switchCase( -1 ) ).toBe( "its default inside case 2" );
				expect( switchCase( 3 ) ).toBe( "case 3" );
				expect( switchCase( 2 ) ).toBe( "its default inside case 2" );
			});

			it( title="default as the first case", body=function( currentSpec ) {
				expect( switchDefaultFirst( "a" ) ).toBe( "a" );
				expect( switchDefaultFirst( "b" ) ).toBe( "b" );
				expect( switchDefaultFirst( "x" ) ).toBe( "default" );
			});

			it( title="fall through into and out of a default in the middle", body=function( currentSpec ) {
				expect( switchFallThrough( 1 ) ).toBe( "1d2" );
				expect( switchFallThrough( 2 ) ).toBe( "2" );
				expect( switchFallThrough( 3 ) ).toBe( "3" );
				expect( switchFallThrough( 9 ) ).toBe( "d2" );
			});

			it( title="break in a default in the middle", body=function( currentSpec ) {
				expect( switchDefaultBreak( 1 ) ).toBe( "1" );
				expect( switchDefaultBreak( 2 ) ).toBe( "2" );
				expect( switchDefaultBreak( 9 ) ).toBe( "d" );
			});
		});
	}
}
