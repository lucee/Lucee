component extends="org.lucee.cfml.test.LuceeTestCase" labels="replaceNoCase" {
	function run( testResults, testBox ) {
		describe( title="LDEV-4454 replaceNoCase() start argument", body=function() {
			var s = "The quick brown fox jumped over the lazy cow.";
			it( title="start: scope all and one (ACF docs example)", body=function() {
				var start = len( "The quick brown" );
				expect( replaceNoCase( s, "ow", "aze", "all", start ) ).toBe( "The quick brown fox jumped over the lazy caze." );
				expect( replaceNoCase( s, "OW", "aze", "one", start ) ).toBe( "The quick brown fox jumped over the lazy caze." );
			});
			it( title="start inside an occurrence skips it", body=function() {
				expect( replaceNoCase( "abcABCabc", "abc", "x", "all", 2 ) ).toBe( "abcxx" );
				expect( replaceNoCase( "abcABCabc", "abc", "x", "one", 4 ) ).toBe( "abcxabc" );
			});
			it( title="start 1 is the same as no start", body=function() {
				expect( replaceNoCase( "abcABCabc", "abc", "x", "all", 1 ) ).toBe( replaceNoCase( "abcABCabc", "abc", "x", "all" ) );
			});
			it( title="start beyond the end returns the string unchanged", body=function() {
				expect( replaceNoCase( "abcABC", "abc", "x", "all", 7 ) ).toBe( "abcABC" );
				expect( replaceNoCase( "abcABC", "abc", "x", "all", 20 ) ).toBe( "abcABC" );
			});
			it( title="named argument start", body=function() {
				expect( replaceNoCase( string="aXaXaX", substring="x", replacement="y", scope="all", start=3 ) ).toBe( "aXaYaY" );
			});
			it( title="member function with start", body=function() {
				expect( "aXaXaX".replaceNoCase( "x", "y", "all", 3 ) ).toBe( "aXaYaY" );
			});
			it( title="without start the behaviour is unchanged", body=function() {
				expect( replaceNoCase( "xxabcxxabcxx", "abc", "def" ) ).toBe( "xxdefxxabcxx" );
				expect( replaceNoCase( "xxabcxxabcxx", "abc", "def", "all" ) ).toBe( "xxdefxxdefxx" );
				expect( replaceNoCase( "I Love Lucee", { "Lucee": "Lucee!" } ) ).toBe( "I Love Lucee!" );
			});
		});
	}
}
