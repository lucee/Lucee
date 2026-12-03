component extends="org.lucee.cfml.test.LuceeTestCase" labels="config" {

	function beforeAll() {
		variables.csClass = createObject( "java", "lucee.runtime.config.ConfigServerImpl" );
		variables.cs = createObject( "java", "lucee.runtime.config.ConfigUtil" ).getConfigServerImpl( getPageContext().getConfig() );
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-6749 dotNotationUpperCase in .CFConfig.json is ignored", skip=isEnvDefined(), body=function() {

			it( "dotNotationUpperCase=false preserves the case", function() {
				expect( readPreserveCase( { "dotNotationUpperCase": false } ) ).toBeTrue();
			});

			it( "dotNotationUpperCase=true upper cases", function() {
				expect( readPreserveCase( { "dotNotationUpperCase": true } ) ).toBeFalse();
			});

			it( "dotNotationUpperCase as string", function() {
				expect( readPreserveCase( { "dotNotationUpperCase": "false" } ) ).toBeTrue();
				expect( readPreserveCase( { "dotNotationUpperCase": "true" } ) ).toBeFalse();
			});

			it( "preserveCase takes precedence over dotNotationUpperCase", function() {
				expect( readPreserveCase( { "preserveCase": false, "dotNotationUpperCase": false } ) ).toBeFalse();
				expect( readPreserveCase( { "preserveCase": true, "dotNotationUpperCase": true } ) ).toBeTrue();
			});

			it( "preserveCase alone still works", function() {
				expect( readPreserveCase( { "preserveCase": true } ) ).toBeTrue();
				expect( readPreserveCase( { "preserveCase": false } ) ).toBeFalse();
			});

			it( "default upper cases", function() {
				expect( readPreserveCase( {} ) ).toBeFalse();
			});

			it( "admin can disable preserveCase when the legacy dotNotationUpperCase=false is stored", function() {
				var root = variables.cs.raw();
				admin action="getCompilerSettings" type="server" password=server.SERVERADMINPASSWORD returnVariable="local.org";
				try {
					root[ "dotNotationUpperCase" ] = false;
					structDelete( root, "preserveCase" );
					variables.cs.resetDotNotationUpperCase();
					expect( variables.cs.preserveCase() ).toBeTrue();

					updateCompilerSettings( org, false );

					expect( variables.cs.preserveCase() ).toBeFalse();
					expect( structKeyExists( variables.cs.raw(), "dotNotationUpperCase" ) ).toBeFalse();
				}
				finally {
					updateCompilerSettings( org, !org.DotNotationUpperCase );
				}
			});

		});
	}

	private function updateCompilerSettings( required struct settings, required boolean preserveCase ) {
		admin action="updateCompilerSettings" type="server" password=server.SERVERADMINPASSWORD
			nullSupport=arguments.settings.nullSupport
			preserveCase=arguments.preserveCase
			suppressWSBeforeArg=arguments.settings.suppressWSBeforeArg
			handleUnquotedAttrValueAsString=arguments.settings.handleUnquotedAttrValueAsString
			templateCharset=arguments.settings.templateCharset
			externalizeStringGTE=arguments.settings.externalizeStringGTE
			preciseMath=arguments.settings.preciseMath;
	}

	// a system property / environment variable [lucee.preserve.case] overrules the config file
	private boolean function isEnvDefined() {
		return !isNull( createObject( "java", "lucee.runtime.config.ConfigServerImpl" ).metaPreserveCase.getEnvVarSystemPropSource() );
	}

	private boolean function readPreserveCase( required struct root ) {
		return variables.csClass.readPreserveCase( variables.cs, arguments.root );
	}
}
