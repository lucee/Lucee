component extends="org.lucee.cfml.test.LuceeTestCase" {

	function run( testResults, testBox ) {
		describe( "LDEV-7171 output compression: Accept-Encoding is parsed correctly", function() {

			it( "gzip is accepted", function() {
				expect( acceptsGzip( "gzip" ) ).toBeTrue();
				expect( acceptsGzip( "gzip, deflate, br" ) ).toBeTrue();
				expect( acceptsGzip( "deflate, gzip;q=0.5" ) ).toBeTrue();
			});

			it( "gzip;q=0 is refused", function() {
				expect( acceptsGzip( "gzip;q=0" ) ).toBeFalse();
				expect( acceptsGzip( "deflate, gzip; q=0.0" ) ).toBeFalse();
			});

			it( "the encoding name is case-insensitive", function() {
				expect( acceptsGzip( "GZIP" ) ).toBeTrue();
				expect( acceptsGzip( "Gzip;Q=0" ) ).toBeFalse();
			});

			it( "x-gzip is accepted as before", function() {
				expect( acceptsGzip( "x-gzip" ) ).toBeTrue();
				expect( acceptsGzip( "deflate, x-gzip" ) ).toBeTrue();
			});

			it( "no gzip is refused", function() {
				expect( acceptsGzip( "" ) ).toBeFalse();
				expect( acceptsGzip( "identity" ) ).toBeFalse();
				expect( acceptsGzip( "deflate, br" ) ).toBeFalse();
				expect( acceptsGzip( "*" ) ).toBeFalse();
			});
		});
	}

	private boolean function acceptsGzip( required string acceptEncoding ) {
		return createObject( "java", "lucee.runtime.writer.CFMLWriterImpl" ).acceptsGzip( arguments.acceptEncoding );
	}
}
