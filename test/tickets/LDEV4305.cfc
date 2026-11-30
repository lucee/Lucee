component extends = "org.lucee.cfml.test.LuceeTestCase" {
	function run( testResults , testBox ) {
		describe( title="Testcase for lsIsDate()", body=function() {
			it(title='Checking lsIsDate() function with locale "english (uk)"', body=function( currentSpec ) {
				assertEquals("true", lsIsDate("22/01/01", "english (uk)"));
				assertEquals("true", lsIsDate("31/12/1999", "english (uk)"));
				assertEquals("true", lsIsDate("31 December 1999", "english (uk)"));
				assertEquals("true", lsIsDate("25-march-2000", "english (uk)"));
				assertEquals("false", lsIsDate("12-12-2022", "english (uk)"));
			});

			it(title='ISO 8601 dates are valid in every locale (LDEV-4305)', body=function( currentSpec ) {
				for ( var loc in [ "english (uk)", "german (swiss)", "french (standard)", "english (us)" ] ) {
					expect( lsIsDate( "1999-12-31", loc ) ).toBeTrue( loc );
					expect( lsIsDate( "2022-12-31", loc ) ).toBeTrue( loc );
					expect( lsIsDate( "1999-12-31 10:30:00", loc ) ).toBeTrue( loc );
					expect( lsIsDate( "1999-12-31T10:30:00Z", loc ) ).toBeTrue( loc );
					expect( dateFormat( lsParseDateTime( "1999-12-31", loc ), "yyyy-mm-dd" ) ).toBe( "1999-12-31", loc );
				}
				expect( timeFormat( lsParseDateTime( "1999-12-31 10:30:00", "english (uk)" ), "HH:mm:ss" ) ).toBe( "10:30:00" );
			});

			it(title='invalid ISO like strings are still no date', body=function( currentSpec ) {
				expect( lsIsDate( "1999-31-12", "english (uk)" ) ).toBeFalse();
				expect( lsIsDate( "1999-02-30", "english (uk)" ) ).toBeFalse();
				expect( lsIsDate( "1999-12-31x", "english (uk)" ) ).toBeFalse();
			});

			xit(title='Checking lsIsDate() function with locale "english (uk)"', body=function( currentSpec ) {
				assertEquals("true", lsIsDate("12.12.2022", "english (uk)"));
				assertEquals("true", lsIsDate("12-12-22", "english (uk)"));
			});
		});
	}
}
