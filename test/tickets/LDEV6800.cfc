component extends="org.lucee.cfml.test.LuceeTestCase" labels="directory" {

	function beforeAll() {
		variables.base = getTempDirectory() & "LDEV6800-" & createUUID() & "/";
		directoryCreate( variables.base, true );
	}

	function afterAll() {
		if ( directoryExists( variables.base ) ) directoryDelete( variables.base, true );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-6800 directoryRename across resource providers", function() {

			it( "renames a local directory to ram://", function() {
				var src = base & "src1";
				var trg = "ram:///LDEV6800-" & createUUID();
				directoryCreate( src & "/sub", true );
				fileWrite( src & "/a.txt", "a" );
				fileWrite( src & "/sub/b.txt", "b" );
				directoryRename( src, trg );
				expect( directoryExists( src ) ).toBeFalse();
				expect( fileRead( trg & "/a.txt" ) ).toBe( "a" );
				expect( fileRead( trg & "/sub/b.txt" ) ).toBe( "b" );
				directoryDelete( trg, true );
			});

			it( "renames a local directory to ram:// with cfdirectory", function() {
				var src = base & "src2";
				var trg = "ram:///LDEV6800-" & createUUID();
				directoryCreate( src, true );
				fileWrite( src & "/a.txt", "a" );
				directory action="rename" directory=src newDirectory=trg;
				expect( directoryExists( src ) ).toBeFalse();
				expect( fileRead( trg & "/a.txt" ) ).toBe( "a" );
				directoryDelete( trg, true );
			});

			it( "renames a ram:// directory to a local path", function() {
				var src = "ram:///LDEV6800-" & createUUID();
				var trg = base & "fromram";
				directoryCreate( src, true );
				fileWrite( src & "/a.txt", "a" );
				directoryRename( src, trg );
				expect( directoryExists( src ) ).toBeFalse();
				expect( fileRead( trg & "/a.txt" ) ).toBe( "a" );
			});

			it( "still renames within the local filesystem", function() {
				var src = base & "src3";
				var trg = base & "trg3";
				directoryCreate( src, true );
				fileWrite( src & "/a.txt", "a" );
				directoryRename( src, trg );
				expect( directoryExists( src ) ).toBeFalse();
				expect( fileRead( trg & "/a.txt" ) ).toBe( "a" );
			});
		});
	}
}
