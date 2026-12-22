component extends="org.lucee.cfml.test.LuceeTestCase" labels="http" {

	function run( testResults, testBox ) {
		describe( "LDEV-7202 Compression: a Content-Length set by the page must not stay on a gzip response", function() {

			it( "gzip response drops the page's uncompressed Content-Length", function() {
				var body = repeatString( "abcdefghij", 200 );
				var res = renderPage( body, "gzip" );

				expect( res.rsp.getHeader( "Content-Encoding" ) ).toBe( "gzip" );
				expect( res.rsp.getContentLength() ).toBe( -1, "Content-Length [2000] was kept on the gzip response" );
				expect( gunzip( res.bytes ) ).toBe( body );
			});

			it( "uncompressed response still gets the real Content-Length", function() {
				var body = repeatString( "abcdefghij", 200 );
				var res = renderPage( body, "" );

				expect( isNull( res.rsp.getHeader( "Content-Encoding" ) ) ).toBeTrue();
				expect( res.rsp.getContentLength() ).toBe( arrayLen( res.bytes ) );
				expect( charsetEncode( res.bytes, "utf-8" ) ).toBe( body );
			});

		});
	}

	// renders body through the page writer with compression enabled, the page sets Content-Length to the uncompressed length (as cfheader does)
	private struct function renderPage( required string body, required string acceptEncoding ) {
		var pc = getPageContext();
		var req = createObject( "java", "lucee.runtime.net.http.HttpServletRequestDummy" ).init(
			javacast( "null", "" ), "localhost", "/test.cfm", "",
			javacast( "null", "" ), javacast( "null", "" ), javacast( "null", "" ),
			javacast( "null", "" ), javacast( "null", "" ), javacast( "null", "" )
		);
		if ( len( arguments.acceptEncoding ) ) req.setHeader( "Accept-Encoding", arguments.acceptEncoding );

		var baos = createObject( "java", "java.io.ByteArrayOutputStream" ).init();
		var rsp = createObject( "java", "lucee.runtime.net.http.HttpServletResponseDummy" ).init( baos );
		rsp.setContentType( "text/html;charset=UTF-8" );
		// the servlet container stores a Content-Length header set by cfheader as the response content length
		rsp.setContentLength( javacast( "int", len( arguments.body ) ) );

		var writer = createObject( "java", "lucee.runtime.writer.CFMLWriterImpl" ).init(
			pc, req, rsp, javacast( "int", -1 ), false, false, false, true
		);
		writer.setAllowCompression( true );
		writer.print( arguments.body );
		writer.close();

		return { rsp: rsp, bytes: baos.toByteArray() };
	}

	private string function gunzip( required binary bytes ) {
		var bais = createObject( "java", "java.io.ByteArrayInputStream" ).init( arguments.bytes );
		var gz = createObject( "java", "java.util.zip.GZIPInputStream" ).init( bais );
		return charsetEncode( gz.readAllBytes(), "utf-8" );
	}

}
