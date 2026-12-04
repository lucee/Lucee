component extends="org.lucee.cfml.test.LuceeTestCase" labels="feed" {

	function beforeAll() {
		variables.root = getTempDirectory() & "LDEV7081-" & createUUID() & "/";
		variables.www = root & "www/";
		variables.localDir = root & "local/";
		variables.out = root & "out/";
		variables.feeds = root & "feeds/";
		directoryCreate( www, true );
		directoryCreate( localDir, true );
		directoryCreate( feeds, true );

		// served over http
		fileWrite( www & "episode.txt", "http-enclosure-content" );
		fileWrite( www & "with space.txt", "http-enclosure-with-space" );

		// local files, must not be reachable through an enclosure
		variables.localFile = localDir & "local-note.txt";
		fileWrite( localFile, "local-file-content" );
		variables.zipFile = localDir & "archive.zip";
		zip action="zip" file=zipFile {
			zipparam source=localFile entrypath="inner.txt";
		}

		var OutputLevel = createObject( "java", "com.sun.net.httpserver.SimpleFileServer$OutputLevel" );
		var addr = createObject( "java", "java.net.InetSocketAddress" ).init( createObject( "java", "java.net.InetAddress" ).getLoopbackAddress(), 0 );
		variables.httpServer = createObject( "java", "com.sun.net.httpserver.SimpleFileServer" )
			.createFileServer( addr, createObject( "java", "java.io.File" ).init( www ).toPath(), OutputLevel.NONE );
		httpServer.start();
		variables.baseUrl = "http://127.0.0.1:" & httpServer.getAddress().getPort() & "/";
	}

	function afterAll() {
		if ( !isNull( variables.httpServer ) ) httpServer.stop( 0 );
		if ( directoryExists( variables.root ) ) directoryDelete( variables.root, true );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7081 cffeed enclosureDir only downloads http and https enclosures", function() {

			beforeEach( function() {
				if ( directoryExists( variables.out ) ) directoryDelete( variables.out, true );
				directoryCreate( variables.out );
			});

			it( "an http enclosure is downloaded into enclosureDir", function() {
				readFeed( [ baseUrl & "episode.txt" ] );
				expect( dirNames() ).toBe( "episode.txt" );
				expect( fileRead( out & "episode.txt" ) ).toBe( "http-enclosure-content" );
			});

			it( "the file name is the decoded last segment of the URL path, the query string is not part of it", function() {
				readFeed( [ baseUrl & "with%20space.txt?x=1" ] );
				expect( dirNames() ).toBe( "with space.txt" );
				expect( fileRead( out & "with space.txt" ) ).toBe( "http-enclosure-with-space" );
			});

			it( "a failing download is an error, unless ignoreEnclosureError is set", function() {
				expect( function() {
					readFeed( [ baseUrl & "missing.txt" ] );
				}).toThrow();
				readFeed( [ baseUrl & "missing.txt" ], true );
				expect( dirNames() ).toBe( "" );
			});

			it( "a local path is not copied", function() {
				readFeed( [ localFile, "../local/local-note.txt", "local-note.txt" ] );
				expect( dirNames() ).toBe( "" );
			});

			it( "a file: URL is not copied", function() {
				readFeed( [ createObject( "java", "java.io.File" ).init( localFile ).toURI().toString() ] );
				expect( dirNames() ).toBe( "" );
			});

			it( "a zip:// resource is not copied", function() {
				readFeed( [ "zip://" & zipFile & "!/inner.txt", "zip://" & zipFile ] );
				expect( dirNames() ).toBe( "" );
				// the archive itself is not opened either
				expect( directoryList( localDir, false, "name" ).sort( "text" ) ).toBe( [ "archive.zip", "local-note.txt" ] );
			});

			it( "only the http enclosures of a feed with mixed enclosures are downloaded", function() {
				readFeed( [ localFile, baseUrl & "episode.txt", "zip://" & zipFile & "!/inner.txt" ] );
				expect( dirNames() ).toBe( "episode.txt" );
			});

			it( "a URL without a usable file name is skipped", function() {
				readFeed( [ baseUrl, baseUrl & "..", baseUrl & "sub/%2e%2e", baseUrl & "sub/." ] );
				expect( dirNames() ).toBe( "" );
			});

			it( "the file is written inside enclosureDir, whatever the encoded name says", function() {
				readFeed( [ baseUrl & "%2e%2e%2f%2e%2e%2fescape.txt", baseUrl & "..%5Cescape.txt" ], true );
				expect( fileExists( root & "escape.txt" ) ).toBeFalse();
				expect( fileExists( root & "www/escape.txt" ) ).toBeFalse();
				expect( directoryList( out, true, "path" ).len() ).toBeLTE( 2 );
				expect( directoryList( root, false, "name" ).sort( "text" ) ).toBe( [ "feeds", "local", "out", "www" ] );
			});

			it( "enclosureDir is not needed to read a feed", function() {
				var feedFile = writeFeed( [ baseUrl & "episode.txt" ] );
				feed action="read" source=feedFile query="local.q";
				expect( local.q.recordCount ).toBe( 1 );
				expect( dirNames() ).toBe( "" );
			});
		});
	}

	private string function dirNames() {
		return arrayToList( directoryList( variables.out, true, "name" ).sort( "text" ) );
	}

	private function readFeed( required array enclosures, boolean ignoreErrors=false ) {
		var feedFile = writeFeed( arguments.enclosures );
		var dir = variables.out;
		if ( arguments.ignoreErrors ) {
			feed action="read" source=feedFile query="local.q" enclosureDir=dir ignoreEnclosureError=true;
		}
		else {
			feed action="read" source=feedFile query="local.q" enclosureDir=dir;
		}
		return local.q;
	}

	private string function writeFeed( required array enclosures ) {
		var items = "";
		loop array=arguments.enclosures item="local.enclosure" index="local.i" {
			items &= '<item><title>item #i#</title><link>https://lucee.org/#i#</link><description>d</description>'
				& '<enclosure url="#xmlFormat( enclosure )#" length="1" type="text/plain"/></item>' & chr( 10 );
		}
		var feedFile = variables.feeds & "feed-" & createUUID() & ".xml";
		fileWrite( feedFile, '<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0"><channel><title>feed</title><link>https://lucee.org</link><description>d</description>
#items#</channel></rss>' );
		return feedFile;
	}
}
