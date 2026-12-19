component extends="org.lucee.cfml.test.LuceeTestCase" labels="syntax" {

	function run( testResults , testBox ) {
		describe( "Test suite for LDEV-5065", function() {

			it( title='paren wrapped assignment is a positional argument ( brad=4 )', body=function( currentSpec ) {
				var res = {};
				include "LDEV5065/paren.cfm";
				expect( res.bif ).toBe( 1 );
				expect( res.brad1 ).toBe( 4 );
				expect( res.dump ).toBe( "7" );
				expect( res.brad2 ).toBe( 7 );
				expect( res.udf ).toBe( 9 );
				expect( res.brad3 ).toBe( 9 );
			});

			it( title='writeDump( var=( brad=4 ) )', body=function( currentSpec ) {
				var brad=5;
				savecontent variable="local.out" { writeDump( var=( brad=4 ), format="text" ); }
				expect( trim( out ) ).toInclude( "4" );
				expect( brad ).toBe( 4 );
			});

			it( title='writeDump( ( brad+=4 ) )', body=function( currentSpec ) {
				var brad=5;
				savecontent variable="local.out" { writeDump( ( brad+=4 ) ); }
				expect( brad ).toBe( 9 );
			});

			it( title='writeDump( var=( brad+=4 ) )', body=function( currentSpec ) {
				var brad=5;
				savecontent variable="local.out" { writeDump( var=( brad+=4 ) ); }
				expect( brad ).toBe( 9 );
			});
		});
	}

}
