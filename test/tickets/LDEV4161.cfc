component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV4161" {

	function beforeAll() {
		variables.ss = new java:java.net.ServerSocket( 0, 50, new java:java.net.InetSocketAddress( "127.0.0.1", 0 ).getAddress() );
		variables.base = "http://127.0.0.1:" & variables.ss.getLocalPort();
		thread name="ldev4161" ss=variables.ss {
			var crlf = chr( 13 ) & chr( 10 );
			try {
				while ( !attributes.ss.isClosed() ) {
					var s = attributes.ss.accept();
					try {
						var inp = s.getInputStream();
						var line = "";
						var c = 0;
						while ( true ) {
							c = inp.read();
							if ( c == -1 || c == 10 ) break;
							if ( c != 13 ) line &= chr( c );
						}
						var blank = false;
						while ( !blank ) {
							var l2 = "";
							while ( true ) { c = inp.read(); if ( c == -1 || c == 10 ) break; if ( c != 13 ) l2 &= chr( c ); }
							if ( l2 == "" || c == -1 ) blank = true;
						}
						var path = listLen( line, " " ) >= 2 ? listGetAt( line, 2, " " ) : "";
						var resp = "";
						if ( path == "/noloc" ) {
							var body = "<Error>wrong region</Error>";
							resp = "HTTP/1.1 301 Moved Permanently" & crlf & "Content-Type: application/xml" & crlf & "Content-Length: " & len( body ) & "" & crlf & "Connection: close" & crlf & "" & crlf & "" & body & "";
						}
						else if ( path == "/withloc" ) {
							resp = "HTTP/1.1 301 Moved Permanently" & crlf & "Location: /ok" & crlf & "Content-Length: 0" & crlf & "Connection: close" & crlf & "" & crlf & "";
						}
						else {
							resp = "HTTP/1.1 200 OK" & crlf & "Content-Type: text/plain" & crlf & "Content-Length: 2" & crlf & "Connection: close" & crlf & "" & crlf & "OK";
						}
						s.getOutputStream().write( charsetDecode( resp, "utf-8" ) );
						s.getOutputStream().flush();
					}
					finally {
						s.close();
					}
				}
			}
			catch ( any e ) {}
		}
	}

	function afterAll() {
		if ( !isNull( variables.ss ) ) variables.ss.close();
	}

	function run( testResults, testBox ) {
		describe( "LDEV-4161 cfhttp and a 301 response without a Location header", function() {

			[ true, false ].each( function( pooling ) {
				it( title="301 without Location returns the 301 response (pooling=#pooling#)", body=function() {
					http url="#variables.base#/noloc" result="local.r" pooling=pooling timeout=10;
						expect( r.status_code ).toBe( 301, serializeJSON( r ) );
						expect( toString( r.filecontent ) ).toInclude( "wrong region" );
				});
			});

			it( title="301 with Location is still followed", body=function() {
				http url="#variables.base#/withloc" result="local.r" timeout=10;
				expect( r.status_code ).toBe( 200, serializeJSON( r ) );
				expect( trim( toString( r.filecontent ) ) ).toBe( "OK" );
			});

			it( title="redirect=false returns the 301 response", body=function() {
				http url="#variables.base#/noloc" result="local.r" redirect=false timeout=10;
				expect( r.status_code ).toBe( 301, serializeJSON( r ) );
			});
		});
	}
}
