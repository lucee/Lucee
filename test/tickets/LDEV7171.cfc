component extends="org.lucee.cfml.test.LuceeTestCase" labels="http" {
	import lucee.runtime.writer.CFMLWriterImpl;

	function run( testResults, testBox ) {
		describe( title = "LDEV-7171: output compression, Accept-Encoding parsing and Vary header", body = function() {

			it( title = "gzip is accepted when listed", body = function() {
				expect( CFMLWriterImpl::acceptsGzip( "gzip" ) ).toBeTrue();
				expect( CFMLWriterImpl::acceptsGzip( "gzip, deflate, br" ) ).toBeTrue();
				expect( CFMLWriterImpl::acceptsGzip( "deflate, gzip;q=0.5" ) ).toBeTrue();
				expect( CFMLWriterImpl::acceptsGzip( " , gzip ; q=0.8 " ) ).toBeTrue();
				expect( CFMLWriterImpl::acceptsGzip( "x-gzip" ) ).toBeTrue();
			} );

			it( title = "coding names are matched case-insensitively", body = function() {
				expect( CFMLWriterImpl::acceptsGzip( "GZIP" ) ).toBeTrue();
				expect( CFMLWriterImpl::acceptsGzip( "Gzip, Deflate" ) ).toBeTrue();
			} );

			it( title = "q=0 means not acceptable", body = function() {
				expect( CFMLWriterImpl::acceptsGzip( "gzip;q=0" ) ).toBeFalse();
				expect( CFMLWriterImpl::acceptsGzip( "gzip; q=0.000" ) ).toBeFalse();
				expect( CFMLWriterImpl::acceptsGzip( "GZIP;Q=0, deflate" ) ).toBeFalse();
				expect( CFMLWriterImpl::acceptsGzip( "gzip;q=0.001" ) ).toBeTrue();
			} );

			it( title = "wildcard handling", body = function() {
				expect( CFMLWriterImpl::acceptsGzip( "*" ) ).toBeTrue();
				expect( CFMLWriterImpl::acceptsGzip( "*;q=0" ) ).toBeFalse();
				expect( CFMLWriterImpl::acceptsGzip( "*, gzip;q=0" ) ).toBeFalse();
				expect( CFMLWriterImpl::acceptsGzip( "deflate;q=0, *" ) ).toBeTrue();
			} );

			it( title = "gzip is not accepted when not listed", body = function() {
				expect( CFMLWriterImpl::acceptsGzip( javaCast( "null", "" ) ) ).toBeFalse();
				expect( CFMLWriterImpl::acceptsGzip( "" ) ).toBeFalse();
				expect( CFMLWriterImpl::acceptsGzip( "br, deflate" ) ).toBeFalse();
				expect( CFMLWriterImpl::acceptsGzip( "gzipx" ) ).toBeFalse();
				expect( CFMLWriterImpl::acceptsGzip( "identity" ) ).toBeFalse();
			} );

			it( title = "detects if a Vary header already covers Accept-Encoding", body = function() {
				expect( CFMLWriterImpl::varyCovers( javaCast( "null", "" ) ) ).toBeFalse();
				expect( CFMLWriterImpl::varyCovers( "" ) ).toBeFalse();
				expect( CFMLWriterImpl::varyCovers( "Origin" ) ).toBeFalse();
				expect( CFMLWriterImpl::varyCovers( "Accept-Encoding-X" ) ).toBeFalse();
				expect( CFMLWriterImpl::varyCovers( "Accept-Encoding" ) ).toBeTrue();
				expect( CFMLWriterImpl::varyCovers( "Origin, accept-encoding" ) ).toBeTrue();
				expect( CFMLWriterImpl::varyCovers( "*" ) ).toBeTrue();
			} );

		} );
	}

}
