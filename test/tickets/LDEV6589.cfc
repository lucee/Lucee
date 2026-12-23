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

			it( title="the definition an installed extension below its minimum is replaced with can be deployed (a coordinate is enough, the id of an extension is a legacy thing)", body=function( currentSpec ) {
				var engine = getPageContext().getConfig().getFactory().getEngine();
				var CFMLEngineImpl = createObject( "java", "lucee.runtime.engine.CFMLEngineImpl" );
				var found = false;
				loop array="#getPageContext().getConfig().getRHExtensions()#" item="local.rhe" {
					if ( !rhe.hasGAV() ) continue;
					var min = getInfo().getMinimalExtension( rhe.getGroupId(), rhe.getArtifactId() );
					if ( isNull( min ) ) continue;
					var ed = CFMLEngineImpl.getRequiredExtension( getInfo(), rhe );
					expect( isNull( ed ) ).toBeFalse( rhe.getArtifactId() );
					expect( createObject( "java", "lucee.runtime.config.DeployHandler" ).isDeployable( ed ) ).toBeTrue( rhe.getArtifactId() );
					expect( ed.getArtifactId() ).toBe( rhe.getArtifactId() );
					expect( ed.getVersion() ).toBe( min.getVersion() );
					found = true;
				}
				expect( found ).toBeTrue( "no installed extension is in Minimal-Extension" );
			});

			it( title="a definition of Minimal-Extension without id is deployed (not skipped as failed)", body=function( currentSpec ) {
				var ed = getInfo().getMinimalExtension( "org.lucee", "esapi-extension" );
				expect( isNull( ed ) ).toBeFalse();
				expect( ed.getId() ?: "" ).toBeEmpty( "the entry has an id, this test is about entries without one" );
				var DeployHandler = createObject( "java", "lucee.runtime.config.DeployHandler" );
				var eds = [ ed ];
				// the version of the list is installed, nothing is changed, but the definition must not fail
				var result = DeployHandler.deployExtensions( getPageContext().getConfig(), javaCast( "lucee.runtime.extension.ExtensionDefintion[]", eds ), getPageContext().getConfig().getLog( "deploy" ), false, false );
				expect( result.get( ed ) ).toBeTrue( "the definition without id was skipped" );
			});

			it( title="the manifest of the core no longer lists the former extensions in Require-Extension", body=function( currentSpec ) {
				var it = getInfo().getRequiredExtension().iterator();
				while ( it.hasNext() ) {
					expect( it.next().getArtifactId() ).toBe( "osgi-extension" );
				}
			});

			it( title="lucee.extensions.minimal.disable ignores only Minimal-Extension", body=function( currentSpec ) {
				var required = getInfo().getRequiredExtension().size();
				withSetting( "lucee.extensions.minimal.disable", function() {
					expect( getInfo().getMinimalExtension().size() ).toBe( 0 );
					expect( isNull( getInfo().getMinimalExtension( "org.lucee", "esapi-extension" ) ) ).toBeTrue();
					expect( getInfo().getRequiredExtension().size() ).toBe( required );
					expect( getInfo().getDefinedMinimalExtension().size() ).toBeGT( 0, "needed to replace an extension that cannot be loaded" );
				});
				expect( getInfo().getMinimalExtension().size() ).toBeGT( 0 );
			});

			it( title="lucee.extensions.require.disable ignores only Require-Extension", body=function( currentSpec ) {
				var required = getInfo().getRequiredExtension().size();
				var minimal = getInfo().getMinimalExtension().size();
				expect( required ).toBeGT( 0 );
				withSetting( "lucee.extensions.require.disable", function() {
					expect( getInfo().getRequiredExtension().size() ).toBe( 0 );
					expect( getInfo().getDefinedRequiredExtension().size() ).toBe( required, "needed to install OSGi on demand" );
					expect( getInfo().getMinimalExtension().size() ).toBe( minimal );
				});
				expect( getInfo().getRequiredExtension().size() ).toBe( required );
			});

		});
	}

	private void function withSetting( required string name, required function callback ) {
		var System = createObject( "java", "java.lang.System" );
		System.setProperty( arguments.name, "true" );
		try {
			arguments.callback();
		}
		finally {
			System.clearProperty( arguments.name );
		}
	}

	private any function getInfo() {
		return getPageContext().getConfig().getFactory().getEngine().getInfo();
	}
}
