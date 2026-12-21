component extends="org.lucee.cfml.test.LuceeTestCase" labels="extensions" {

	function run( testResults, testBox ) {
		describe( "LDEV-6589 Minimal-Extension in the manifest of the core", function() {

			it( title="the manifest of the core defines Minimal-Extension, with the former required extensions", body=function( currentSpec ) {
				var ids = [];
				var it = getInfo().getMinimalExtension().iterator();
				while ( it.hasNext() ) arrayAppend( ids, it.next().getArtifactId() );
				loop list="mysql-jdbc-extension,administrator-extension,pdf-extension,image-extension,esapi-extension,mail-extension,osgi-extension" item="local.artifact" {
					expect( ids ).toInclude( artifact );
				}
			});

			it( title="every entry of Minimal-Extension has a version", body=function( currentSpec ) {
				var it = getInfo().getMinimalExtension().iterator();
				while ( it.hasNext() ) {
					var ed = it.next();
					expect( ed.getVersion() ?: "" ).notToBeEmpty( ed.getArtifactId() );
				}
			});

			it( title="getMinimalExtension(id) finds an extension of the list by group and artifact and nothing for an unknown one", body=function( currentSpec ) {
				var ed = getInfo().getMinimalExtension( "org.lucee", "esapi-extension" );
				expect( isNull( ed ) ).toBeFalse( "esapi not found by id" );
				expect( ed.getArtifactId() ).toBe( "esapi-extension" );
				expect( isNull( getInfo().getMinimalExtension( "org.lucee", "unknown-extension" ) ) ).toBeTrue();
			});

			it( title="the manifest of the core no longer lists the former extensions in Require-Extension", body=function( currentSpec ) {
				var it = getInfo().getRequiredExtension().iterator();
				while ( it.hasNext() ) {
					expect( it.next().getArtifactId() ).toBe( "osgi-extension" );
				}
			});

		});
	}

	private any function getInfo() {
		return getPageContext().getConfig().getFactory().getEngine().getInfo();
	}
}
