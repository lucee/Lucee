component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV3537" {
	function run( testResults, testBox ) {
		describe( "LDEV-3537 cfhttp keeps multiple slashes in the URL path", function() {
			it( title="request path with double slashes reaches the server unchanged", body=function() {
				var ss = new java:java.net.ServerSocket( 0, 10, new java:java.net.InetSocketAddress( "127.0.0.1", 0 ).getAddress() );
				var port = ss.getLocalPort();
				thread name="ldev3537" ss=ss {
					var seen = [];
					try {
						for ( var i = 1; i <= 5; i++ ) {
							attributes.ss.setSoTimeout( 10000 );
							var s = attributes.ss.accept();
							var inp = s.getInputStream();
							var line = "";
							var c = 0;
							while ( true ) {
								c = inp.read();
								if ( c == -1 || c == 10 ) break;
								if ( c != 13 ) line &= chr( c );
							}
							arrayAppend( seen, listGetAt( line, 2, " " ) );
							// drain headers
							var blank = false;
							while ( !blank ) {
								var l2 = "";
								while ( true ) { c = inp.read(); if ( c == -1 || c == 10 ) break; if ( c != 13 ) l2 &= chr( c ); }
								if ( l2 == "" || c == -1 ) blank = true;
							}
							s.getOutputStream().write( charsetDecode( "HTTP/1.1 200 OK##chr(13)##chr(10)##Connection: close##chr(13)##chr(10)##Content-Length: 2##chr(13)##chr(10)####chr(13)##chr(10)##ok", "utf-8" ) );
							s.close();
						}
					}
					catch ( any e ) { arrayAppend( seen, "ERR " & e.message ); }
					thread.seen = seen;
				}
				try {
					cfhttp( url="http://127.0.0.1:#port#/this/is//a//valid/url", timeout=10, result="local.r1" );
					cfhttp( url="http://127.0.0.1:#port#/a/b/?x=1//2", timeout=10, result="local.r2" );
					cfhttp( url="http://127.0.0.1:#port#/single/slash/", timeout=10, result="local.r3" );
					cfhttp( url="http://127.0.0.1:#port#/a b//c d?q=x y", timeout=10, result="local.r4" );
					cfhttp( url="http://127.0.0.1:#port#///triple", timeout=10, result="local.r5" );
				}
				finally {
					thread action="join" name="ldev3537" timeout=15000;
					ss.close();
				}
				expect( cfthread.ldev3537.seen ?: [ "no result", cfthread.ldev3537.status ] ).toBe( [ "/this/is//a//valid/url", "/a/b/?x=1//2", "/single/slash/", "/a%20b//c%20d?q=x%20y", "///triple" ] );
			});
		});
	}
}
