component extends="org.lucee.cfml.test.LuceeTestCase" {

	function beforeAll() {
		variables.dir = getTempDirectory() & "LDEV5359-" & createUUID() & "/";
		directoryCreate( variables.dir );
		variables.settings = getApplicationSettings();
	}

	function afterAll() {
		application action="update" mappings=variables.settings.mappings;
		if ( directoryExists( variables.dir ) ) directoryDelete( variables.dir, true );
	}

	function run( testResults , testBox ) {

		describe( title='ExpandPath regressions ("*.*")' , body=function(){

			it( title='ExpandPath fails with ("*.*")', skip=isWindows(), body=function() {
				// LDEV-5841: relative paths resolve from the current template directory, not the web root
				var starDotStar = ExpandPath("*.*");
				var dir = getDirectoryFromPath( getCurrentTemplatePath() );
				expect(starDotStar).toBe(dir & "*.*");
			});

			it( title='ExpandPath ("*")', skip=isWindows(), body=function() {
				var starDotStar = ExpandPath("*");
				var dir = getDirectoryFromPath( getCurrentTemplatePath() );
				expect(starDotStar).toBe(dir & "*");
			});

		});

		describe( "LDEV-5359 path functions compute the result from the string", function() {

			it( title="expandPath with a wildcard file name", body=function( currentSpec ) {
				var p = expandPath( "*.*" );
				expect( right( p, 3 ) ).toBe( "*.*" );
			});

			it( title="an s3 path returns a string without credentials", body=function( currentSpec ) {
				var p = "s3://ldev5359-bucket/a/b/../c/file.txt";
				expect( getFileFromPath( p ) ).toBe( "file.txt" );
				expect( getDirectoryFromPath( p ) ).toBe( "s3://ldev5359-bucket/a/b/../c/" );
				expect( getCanonicalPath( p ) ).toBe( "s3://ldev5359-bucket/a/c/file.txt" );
				expect( expandPath( p ) ).toBe( "s3://ldev5359-bucket/a/c/file.txt" );
				expect( contractPath( p ) ).toBe( p );
				expect( getCanonicalPath( "s3://ldev5359-bucket/a/" ) ).toBe( "s3://ldev5359-bucket/a/" );
				expect( expandPath( "s3://ldev5359-bucket//a\b/" ) ).toBe( "s3://ldev5359-bucket/a/b/" );
			});

			it( title="an http url makes no request", body=function( currentSpec ) {
				var listener = new java:java.net.ServerSocket( 0 );
				try {
					listener.setSoTimeout( 2000 );
					var u = "http://127.0.0.1:" & listener.getLocalPort() & "/ldev5359/index.cfm";
					var name = "ldev5359_" & createUUID();
					thread name=name target=u {
						thread.result = [
							getFileFromPath( attributes.target ),
							expandPath( attributes.target ),
							getCanonicalPath( attributes.target ),
							contractPath( attributes.target )
						];
					}
					var connected = false;
					try {
						var socket = listener.accept();
						connected = true;
						socket.close();
					}
					catch ( java.net.SocketTimeoutException e ) {}
				}
				finally {
					listener.close();
				}
				thread action="join" name=name timeout=10000;
				expect( connected ).toBeFalse();
				var t = cfthread[ name ];
				expect( t.status ).toBe( "COMPLETED" );
				expect( t.result[ 1 ] ).toBe( "index.cfm" );
				expect( t.result[ 2 ] ).toBe( u );
				expect( t.result[ 3 ] ).toBe( u );
				expect( t.result[ 4 ] ).toBe( u );
			});

			it( title="a missing archive is not created", body=function( currentSpec ) {
				var archive = variables.dir & "missing.zip";
				var p = "zip://" & archive & "!/a/b.txt";
				expect( getFileFromPath( p ) ).toBe( "b.txt" );
				getCanonicalPath( p );
				expandPath( p );
				contractPath( p );
				expect( fileExists( archive ) ).toBeFalse();
			});

			it( title="ram paths are normalized", body=function( currentSpec ) {
				expect( getCanonicalPath( "ram:///aa//bb\cc.txt" ) ).toBe( "ram:///aa/bb/cc.txt" );
				expect( getCanonicalPath( "ram://aa/bb/../cc.txt" ) ).toBe( "ram:///aa/cc.txt" );
				expect( expandPath( "ram://aa/./bb/" ) ).toBe( "ram:///aa/bb/" );
			});

			it( title="contractPath matches a mapping with a scheme by string", body=function( currentSpec ) {
				var mappings = getApplicationSettings().mappings;
				mappings[ "/ldev5359ram" ] = "ram:///ldev5359ram/";
				application action="update" mappings=mappings;
				try {
					expect( contractPath( "ram:///ldev5359ram/sub/test.cfm" ) ).toBe( "/ldev5359ram/sub/test.cfm" );
					expect( contractPath( "ram:///other/test.cfm" ) ).toBe( "ram:///other/test.cfm" );
				}
				finally {
					application action="update" mappings=variables.settings.mappings;
				}
			});

			it( title="local paths are unchanged", body=function( currentSpec ) {
				var file = variables.dir & "local.txt";
				fileWrite( file, "x" );
				expect( getFileFromPath( file ) ).toBe( "local.txt" );
				expect( getFileFromPath( "C:\temp\file.txt" ) ).toBe( "file.txt" );
				expect( getCanonicalPath( file ) ).toBe( getCanonicalPath( variables.dir ) & "local.txt" );
				expect( right( getCanonicalPath( left( variables.dir, len( variables.dir ) - 1 ) ), 1 ) ).toBe( server.separator.file );
				expect( expandPath( file ) ).toBe( getCanonicalPath( file ) );
			});
		});
	}

	private function isWindows(){
		return (server.os.name contains "windows");
	}
}