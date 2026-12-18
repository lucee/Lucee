component extends="org.lucee.cfml.test.LuceeTestCase" labels="serialize" {
	function run( testResults , testBox ) {
		describe( "LDEV-3997 serialize a component holding a non-serializable Java object", function() {
			it( title = "serialize() fails, the message names the offending variable path", body=function( currentSpec ) {
				var msg = "";
				try {
					serialize( new LDEV3997.test() );
					msg = "success";
				}
				catch( any e ) {
					msg = e.message & " | " & e.detail;
				}
				systemOutput( "LDEV3997 #server.lucee.version# #msg#", true );
				expect( msg ).notToBe( "success" );
				expect( findNoCase( "at [variables.instance.out]", msg ) ).toBeGT( 0 );
			});
			it( title = "serialize() of a struct holding a non-serializable Java object", body=function( currentSpec ) {
				var msg = "";
				try {
					serialize( { a: { thread: new java:java.lang.Thread() } } );
					msg = "success";
				}
				catch( any e ) {
					msg = e.message & " | " & e.detail;
				}
				systemOutput( "LDEV3997 struct #server.lucee.version# #msg#", true );
				expect( msg ).notToBe( "success" );
				expect( msg ).toInclude( "[a.thread]" );
			});
			it( title = "serialize() of an array in a struct names the index", body=function( currentSpec ) {
				var msg = "";
				try {
					serialize( { list: [ 1, new java:java.lang.Thread() ] } );
					msg = "success";
				}
				catch( any e ) {
					msg = e.message;
				}
				expect( msg ).toInclude( "[list[2]]" );
			});
			it( title = "serializable values still round trip", body=function( currentSpec ) {
				var data = { a: [ 1, "two", { b: true } ], q: queryNew( "x", "varchar", [ [ "y" ] ] ) };
				var back = evaluate( serialize( data ) );
				expect( back.a[ 3 ].b ).toBeTrue();
				expect( back.q.x ).toBe( "y" );
			});
		});
	}
}
