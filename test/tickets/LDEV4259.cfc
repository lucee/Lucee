component extends="org.lucee.cfml.test.LuceeTestCase" labels="java" {
	function run( testResults, testBox ){
		describe(title="LDEV-4259 getMetaData( obj ) for a Java object", body=function( currentSpec ) {

			it(title="getMetaData( process ) is the class of the object", body=function( currentSpec )  {
				var proc = new java:java.lang.ProcessBuilder( [ "java", "-version" ] ).start();
				var meta = getMetaData( proc );
				systemOutput( "LDEV4259 #server.lucee.version# getClass=#proc.getClass().getName()# meta=#meta.getClass().getName()# metaName=#( isInstanceOf( meta, 'java.lang.Class' ) ? meta.getName() : 'n/a' )#", true );
				expect( meta.getName() ).toBe( proc.getClass().getName() );
				proc.waitFor();
			});

			it(title="getMetaData( process ).name", body=function( currentSpec )  {
				var proc = new java:java.lang.ProcessBuilder( [ "java", "-version" ] ).start();
				expect( getMetaData( proc ).name ).toBe( proc.getClass().getName() );
				proc.waitFor();
			});

			it(title="getMetaData( processBuilder ).name", body=function( currentSpec )  {
				var pb = new java:java.lang.ProcessBuilder( [ "java", "-version" ] );
				expect( getMetaData( pb ).name ).toBe( "java.lang.ProcessBuilder" );
			});
		});
	}
}
