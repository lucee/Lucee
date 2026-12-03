component extends="org.lucee.cfml.test.LuceeTestCase" labels="directory,file" {

	function beforeAll() {
		variables.base = getTempDirectory() & "LDEV3299-" & createUUID() & "/";
		directoryCreate( variables.base & "src/sub", true );
		fileWrite( variables.base & "src/a.txt", "a" );
		fileWrite( variables.base & "src/sub/b.txt", "b" );
		directoryCreate( variables.base & "ro/inner", true );
		fileWrite( variables.base & "ro/f.txt", "f" );
		if ( !isWindows() ) fileSetAccessMode( variables.base & "ro", "555" );
	}

	function afterAll() {
		if ( !isWindows() ) fileSetAccessMode( variables.base & "ro", "755" );
		if ( directoryExists( variables.base ) ) directoryDelete( variables.base, true );
	}

	function run( testResults, testBox ) {
		// file permissions are not enforced on Windows or for root
		var noPermissions = !permissionsEnforced();
		describe( "LDEV-3299 file operations keep the reason of a failure", function() {

			it( title="directoryCopy into a read-only directory", skip=noPermissions, body=function() {
				var e = catchError( function() {
					directoryCopy( base & "src", base & "ro/trg", true );
				});
				expect( e.type ).toBe( "application" );
				expect( e.message ).toInclude( "Failed to copy directory [" );
				expect( e.message ).toInclude( "AccessDeniedException" );
				expect( isNull( e.cause ) ).toBeFalse();
			});

			it( title="cfdirectory action=copy into a read-only directory", skip=noPermissions, body=function() {
				var e = catchError( function() {
					directory action="copy" directory=base & "src" destination=base & "ro/trg2" recurse=true;
				});
				expect( e.type ).toBe( "application" );
				expect( e.message ).toInclude( "AccessDeniedException" );
			});

			it( title="cffile action=move out of a read-only directory", skip=noPermissions, body=function() {
				var e = catchError( function() {
					file action="move" source=base & "ro/f.txt" destination=base & "moved.txt";
				});
				expect( e.type ).toBe( "application" );
				expect( e.message ).toInclude( "Failed to move file [" );
				expect( isNull( e.cause ) ).toBeFalse();
			});

			it( title="our own checks keep their message", body=function() {
				var e = catchError( function() {
					directoryCopy( base & "src", base & "doesNotExist/trg", true, "*", false );
				});
				expect( e.type ).toBe( "application" );
				expect( e.message ).toInclude( "doesn't exist" );
			});
		});
	}

	private function catchError( required function f ) {
		try {
			f();
		}
		catch ( any e ) {
			return e;
		}
		fail( "no exception was thrown" );
	}

	private boolean function permissionsEnforced() {
		if ( isWindows() ) return false;
		var dir = getTempDirectory() & "LDEV3299-probe-" & createUUID();
		directoryCreate( dir );
		fileSetAccessMode( dir, "555" );
		try {
			fileWrite( dir & "/probe.txt", "x" );
			return false;
		}
		catch ( any e ) {
			return true;
		}
		finally {
			fileSetAccessMode( dir, "755" );
			directoryDelete( dir, true );
		}
	}

	private boolean function isWindows() {
		return findNoCase( "windows", server.os.name ) > 0;
	}
}
