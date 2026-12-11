component extends="org.lucee.cfml.test.LuceeTestCase" labels="math" {
	function run( testResults , testBox ) {
		describe( title = "Testcase for LDEV-4668", body = function() {
			it( title = "Checking forwardslash/backslash for LDEV-4668", body = function( currentSpec ) {
				expect(18010737 / 1).toBe("18010737");
				expect(18010737 \ 1).toBe("18010737");
				expect(floor(18010737 / 1)).toBe("18010737");
				expect(floor(18010737 \ 1)).toBe("18010737");
			});
			it( title = "integer division keeps large integers exact", body = function( currentSpec ) {
				systemOutput( "LDEV4668 #server.lucee.version# a=#18010737 \ 1# b=#18052351 \ 1# c=#"18052351" \ 1# d=#123456789012 \ 1# e=#-18010737 \ 2# f=#7 \ 2# g=#-7 \ 2# h=#7.9 \ 2#", true );
				expect( 18052351 \ 1 ).toBe( 18052351 );
				expect( "18052351" \ 1 ).toBe( 18052351 );
				expect( 18010737 \ 2 ).toBe( 9005368 );
				expect( 123456789012 \ 1 ).toBe( 123456789012 );
				expect( 7 \ 2 ).toBe( 3 );
				expect( -7 \ 2 ).toBe( -3 );
				var x = 18010737;
				x \= 1;
				expect( x ).toBe( 18010737 );
			});
		});
	}
}
