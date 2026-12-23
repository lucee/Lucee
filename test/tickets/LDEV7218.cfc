component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV7218" {

	function run( testResults, testBox ) {
		describe( "LDEV-7218: list functions with an empty delimiter and includeEmptyFields=true", function() {

			it( "listToArray returns string elements", function() {
				var arr = listToArray( "abc", "", true );
				expect( arr ).toBe( [ "", "a", "b", "c", "" ] );
				expect( isInstanceOf( arr[ 2 ], "java.lang.String" ) ).toBeTrue();
			});

			it( "listFindNoCase finds the value", function() {
				expect( listFindNoCase( "abc", "b", "", true ) ).toBe( 3 );
				expect( listFindNoCase( "abc", "B", "", true ) ).toBe( 3 );
				expect( listFindNoCase( "abc", "", "", true ) ).toBe( 1 );
				expect( listFindNoCase( "abc", "x", "", true ) ).toBe( 0 );
				expect( "abc".listFindNoCase( "C", "", true ) ).toBe( 4 );
			});

			it( "listFind finds the value", function() {
				expect( listFind( "abc", "b", "", true ) ).toBe( 3 );
				expect( listFind( "abc", "B", "", true ) ).toBe( 0 );
				expect( "abc".listFind( "c", "", true ) ).toBe( 4 );
			});

			it( "behaviour without includeEmptyFields is unchanged", function() {
				expect( listToArray( "abc", "" ) ).toBe( [ "a", "b", "c" ] );
				expect( listFindNoCase( "abc", "b", "" ) ).toBe( 0 );
				expect( listFindNoCase( "abc", "ABC", "" ) ).toBe( 1 );
				expect( listFind( "abc", "b", "" ) ).toBe( 0 );
				expect( listFindNoCase( "a,,b", "B", ",", true ) ).toBe( 3 );
				expect( listFind( "a,,b", "b", ",", true ) ).toBe( 3 );
			});
		});
	}
}
