component extends="org.lucee.cfml.test.LuceeTestCase" labels="xml" {

	function run( testResults, testBox ) {
		describe( title="LDEV-7070 xmlSearch with the same prefix bound to different namespaces", body=function() {

			it( title="same xpath on two documents binding the prefix to different namespaces", body=function( currentSpec ) {
				var xml1 = xmlParse( '<root xmlns:a="http://example.com/ldev7070/one"><a:item>one</a:item></root>' );
				var xml2 = xmlParse( '<root xmlns:a="http://example.com/ldev7070/two"><a:item>two</a:item></root>' );

				var r1 = xmlSearch( xml1, "//a:item" );
				expect( arrayLen( r1 ) ).toBe( 1 );
				expect( r1[ 1 ].xmlText ).toBe( "one" );

				var r2 = xmlSearch( xml2, "//a:item" );
				expect( arrayLen( r2 ) ).toBe( 1 );
				expect( r2[ 1 ].xmlText ).toBe( "two" );

				// and back again, the cached expression for the first binding must still work
				var r3 = xmlSearch( xml1, "//a:item" );
				expect( arrayLen( r3 ) ).toBe( 1 );
				expect( r3[ 1 ].xmlText ).toBe( "one" );
			});

			it( title="reverse order", body=function( currentSpec ) {
				var xml1 = xmlParse( '<root xmlns:b="http://example.com/ldev7070/one"><b:item>one</b:item></root>' );
				var xml2 = xmlParse( '<root xmlns:b="http://example.com/ldev7070/two"><b:item>two</b:item></root>' );

				var r2 = xmlSearch( xml2, "//b:item" );
				expect( arrayLen( r2 ) ).toBe( 1 );
				expect( r2[ 1 ].xmlText ).toBe( "two" );

				var r1 = xmlSearch( xml1, "//b:item" );
				expect( arrayLen( r1 ) ).toBe( 1 );
				expect( r1[ 1 ].xmlText ).toBe( "one" );
			});

			it( title="xpath without prefixes still works on different documents", body=function( currentSpec ) {
				var xml1 = xmlParse( '<root><item>one</item></root>' );
				var xml2 = xmlParse( '<root><item>two</item><item>three</item></root>' );
				expect( arrayLen( xmlSearch( xml1, "//item" ) ) ).toBe( 1 );
				expect( arrayLen( xmlSearch( xml2, "//item" ) ) ).toBe( 2 );
			});

		});
	}

}
