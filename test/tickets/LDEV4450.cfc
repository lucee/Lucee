component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV4450" {

	function run( testResults, testBox ) {
		describe( "LDEV-4450 java.io.tmpdir pointing to a directory that does not exist", function() {

			it( title="loader creates the missing temp directory and returns it", body=function() {
				var r = probe( false );
				expect( r.created ).toBeTrue( "missing java.io.tmpdir was not created; child output: " & r.output );
				expect( r.output ).toInclude( "exists=true" );
				expect( r.output ).toInclude( "returned=" & r.missing );
			});

			it( title="an existing java.io.tmpdir is still used as is", body=function() {
				var r = probe( true );
				expect( r.output ).toInclude( "exists=true" );
				expect( r.output ).toInclude( "returned=" & r.missing );
			});
		});
	}

	// starts a fresh JVM with the Lucee jar, so the loader resolves the temp directory from scratch
	private struct function probe( required boolean existing ) {
		var jar = createObject( "java", "lucee.loader.engine.CFMLEngineFactory" ).getClass().getProtectionDomain().getCodeSource().getLocation().toURI().getPath();
		var base = getTempDirectory() & "LDEV4450-" & createUUID();
		var missing = base & "/does-not-exist";
		directoryCreate( base );
		if ( arguments.existing ) directoryCreate( missing );
		var src = base & "/LDEV4450Probe.java";
		fileWrite( src, 'public class LDEV4450Probe {
	public static void main( String[] args ) throws Exception {
		java.io.File f = lucee.loader.engine.CFMLEngineFactory.getTempDirectory();
		System.out.println( "returned=" + f.getCanonicalPath() + " exists=" + f.isDirectory() );
	}
}
' );
		var javaBin = createObject( "java", "java.lang.System" ).getProperty( "java.home" ) & "/bin/java";
		var pb = new java:java.lang.ProcessBuilder( [ javaBin, "-Djava.io.tmpdir=" & missing, "-cp", jar, src ] );
		pb.redirectErrorStream( true );
		var p = pb.start();
		var output = trim( new java:java.lang.String( p.getInputStream().readAllBytes(), "UTF-8" ) );
		p.waitFor();
		var created = directoryExists( missing );
		var canonical = new java:java.io.File( missing ).getCanonicalPath();
		directoryDelete( base, true );
		return { output: output, created: created, missing: canonical };
	}
}
