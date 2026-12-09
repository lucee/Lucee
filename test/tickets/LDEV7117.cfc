component extends="org.lucee.cfml.test.LuceeTestCase" labels="form,file" {

	function run( testResults, testBox ) {
		describe( "LDEV-7117 multipart upload temp files use Lucee's temp directory", function() {

			// the servlet container (Tomcat, Undertow, ...) sets jakarta.servlet.context.tempdir to its own work directory,
			// which is not Lucee's temp directory, the upload_*.tmp files must not end up there
			it( title="the upload factory repository is Lucee's temp directory", body=function( currentSpec ) {
				var repository = getUploadRepository();
				expect( canonical( repository ) ).toBe( canonical( getTempDirectory() ) );
			});
		});
	}

	// FormImpl.getDiskFileItemFactory( PageContext ) is private and static, it is what initializeMultiPart() uses
	// to choose the directory for the upload_*.tmp files, which are created for every upload above the
	// in-memory threshold
	private string function getUploadRepository() {
		var formClass = new java:lucee.runtime.type.scope.FormImpl().getClass();
		for ( var method in formClass.getDeclaredMethods() ) {
			if ( method.getName() == "getDiskFileItemFactory" ) {
				method.setAccessible( true );
				return method.invoke( nullValue(), [ getPageContext() ] ).getRepository().toString();
			}
		}
		throw( message="FormImpl.getDiskFileItemFactory not found" );
	}

	private string function canonical( required string path ) {
		return new java:java.io.File( arguments.path ).getCanonicalPath();
	}

}
