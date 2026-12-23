component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV7214" {
	function run( testResults, testBox ) {
		describe( title="LDEV-7214 replace() start argument", body=function() {
			var s = "The quick brown fox jumped over the lazy cow.";
			it( title="start: scope all and one (ACF docs example)", body=function() {
				var start = len( "The quick brown" );
				expect( replace( s, "ow", "aze", "all", start ) ).toBe( "The quick brown fox jumped over the lazy caze." );
				expect( replace( s, "ow", "aze", "one", start ) ).toBe( "The quick brown fox jumped over the lazy caze." );
			});
			it( title="start is case-sensitive", body=function() {
				expect( replace( "aXaxaX", "X", "Y", "all", 3 ) ).toBe( "aXaxaY" );
			});
			it( title="start inside an occurrence skips it", body=function() {
				expect( replace( "abcabcabc", "abc", "x", "all", 2 ) ).toBe( "abcxx" );
				expect( replace( "abcabcabc", "abc", "x", "one", 4 ) ).toBe( "abcxabc" );
			});
			it( title="start 1 is the same as no start", body=function() {
				expect( replace( "abcabcabc", "abc", "x", "all", 1 ) ).toBe( replace( "abcabcabc", "abc", "x", "all" ) );
			});
			it( title="start beyond the end returns the string unchanged", body=function() {
				expect( replace( "abcabc", "abc", "x", "all", 7 ) ).toBe( "abcabc" );
				expect( replace( "abcabc", "abc", "x", "all", 20 ) ).toBe( "abcabc" );
			});
			it( title="start lower than 1 throws", body=function() {
				expect( function() { replace( "abc", "a", "x", "all", 0 ); } ).toThrow();
			});
			it( title="callback with start gets the position in and the whole string", body=function() {
				var res = replace( "aXaXaX", "X", function( found, index, input ) {
					return found & index & ( input == "aXaXaX" ? "" : "!" );
				}, "all", 3 );
				expect( res ).toBe( "aXaX3aX5" );
			});
			it( title="named argument start", body=function() {
				expect( replace( string="aXaXaX", substring="X", replacement="Y", scope="all", start=3 ) ).toBe( "aXaYaY" );
			});
			it( title="member function with start", body=function() {
				expect( "aXaXaX".replace( "X", "Y", "all", 3 ) ).toBe( "aXaYaY" );
			});
			it( title="without start the behaviour is unchanged", body=function() {
				expect( replace( "xxabcxxabcxx", "abc", "def" ) ).toBe( "xxdefxxabcxx" );
				expect( replace( "xxabcxxabcxx", "abc", "def", "all" ) ).toBe( "xxdefxxdefxx" );
				expect( replace( "I Love Lucee", { "Lucee": "Lucee!" } ) ).toBe( "I Love Lucee!" );
				expect( replace( "aXaX", "X", function( found, index ) { return index; }, "all" ) ).toBe( "a1a3" );
			});
		});
	}
}
