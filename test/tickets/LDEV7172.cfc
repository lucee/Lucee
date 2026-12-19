component extends="org.lucee.cfml.test.LuceeTestCase" {

	// LDEV-7172: env placeholders (${VAR}, ${VAR:default}, {env:VAR}, {system:VAR}) are substituted
	// before {secret:provider:key} placeholders are resolved

	function beforeAll() {
		variables.providerName = "ldev7172p";
		variables.dir = getTempDirectory() & "LDEV7172-" & createUUID() & "/";
		directoryCreate( dir, true );
		variables.sys = createObject( "java", "java.lang.System" );
		variables.config = createObject( "java", "lucee.runtime.config.ConfigUtil" ).getConfigServerImpl( getPageContext().getConfig() );
		variables.configUtil = createObject( "java", "lucee.runtime.config.ConfigUtil" );

		variables.secretsFile = dir & "secrets.json";
		fileWrite( secretsFile, serializeJSON( {
			"staging/app-db/ro.field": "value-from-staging",
			"fallback/app-db/ro.field": "value-from-fallback",
			"plain.key": "plain-secret-value",
			"literal.key": "literal ${LDEV7172_LITERAL} and {secret:ldev7172p:plain.key} and {env:LDEV7172_LITERAL}",
			"env.key": "value-from-env-key"
		} ) );

		variables.providers = config.getSecretProviders();
		if ( isNull( providers ) ) variables.providers = createObject( "java", "java.util.HashMap" ).init();
		variables.hadProvider = providers.containsKey( providerName );
		variables.oldProvider = providers.get( providerName );

		var props = createObject( "java", "lucee.runtime.type.StructImpl" ).init();
		props.put( "type", "json" );
		props.put( "file", secretsFile );
		props.put( "caseSensitive", true );
		var provider = createObject( "java", "lucee.runtime.security.FileSecretProvider" ).init();
		provider.init( config, props, providerName );
		providers.put( providerName, provider );

		variables.savedProps = {};
		setProp( "LDEV7172_SECRET_NAME", "staging/app-db/ro" );
		setProp( "LDEV7172_LITERAL", "replaced" );
		removeProp( "LDEV7172_UNSET" );
	}

	function afterAll() {
		if ( hadProvider ) providers.put( providerName, oldProvider );
		else providers.remove( providerName );
		for ( var k in savedProps ) {
			if ( isNull( savedProps[ k ] ) ) sys.clearProperty( k );
			else sys.setProperty( k, savedProps[ k ] );
		}
		if ( directoryExists( dir ) ) directoryDelete( dir, true );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7172 env placeholders inside secret placeholders", function() {

			it( "resolves {secret:p:${VAR}.field} with the substituted secret name", function() {
				expect( resolve( "{secret:ldev7172p:${LDEV7172_SECRET_NAME}.field}" ) ).toBe( "value-from-staging" );
			});

			it( "resolves an env placeholder in the middle of a surrounding string", function() {
				expect( resolve( "pre-{secret:ldev7172p:${LDEV7172_SECRET_NAME}.field}-post" ) ).toBe( "pre-value-from-staging-post" );
			});

			it( "resolves {secret:p:${VAR:fallback}.field} with the default when VAR is not set", function() {
				expect( resolve( "{secret:ldev7172p:${LDEV7172_UNSET:fallback/app-db/ro}.field}" ) ).toBe( "value-from-fallback" );
			});

			it( "resolves {system:VAR} inside a secret key", function() {
				sys.setProperty( "LDEV7172_SYS_NAME", "env" );
				try {
					expect( resolve( "{secret:ldev7172p:{system:LDEV7172_SYS_NAME}.key}" ) ).toBe( "value-from-env-key" );
				}
				finally {
					sys.clearProperty( "LDEV7172_SYS_NAME" );
				}
			});

			it( "returns a secret value containing ${X} or {secret:...} literally", function() {
				expect( resolve( "{secret:ldev7172p:literal.key}" ) ).toBe( "literal ${LDEV7172_LITERAL} and {secret:ldev7172p:plain.key} and {env:LDEV7172_LITERAL}" );
				expect( resolve( "{secret:ldev7172p:${LDEV7172_SECRET_NAME}.field} {secret:ldev7172p:literal.key}" ) )
					.toBe( "value-from-staging literal ${LDEV7172_LITERAL} and {secret:ldev7172p:plain.key} and {env:LDEV7172_LITERAL}" );
			});

			it( "does not change configs without env placeholders", function() {
				expect( resolve( "{secret:ldev7172p:plain.key}" ) ).toBe( "plain-secret-value" );
				expect( resolve( "a ${LDEV7172_SECRET_NAME} b" ) ).toBe( "a staging/app-db/ro b" );
				expect( resolve( "x ${LDEV7172_UNSET:def} y" ) ).toBe( "x def y" );
				expect( resolve( "{system:LDEV7172_LITERAL}" ) ).toBe( "replaced" );
				expect( resolve( "no placeholders" ) ).toBe( "no placeholders" );
				expect( resolve( "${LDEV7172_UNSET}" ) ).toBe( "${LDEV7172_UNSET}" );
			});

		});
	}

	private string function resolve( required string value ) {
		return toString( configUtil.replaceConfigPlaceHolder( config, arguments.value ) );
	}

	private void function setProp( required string name, required string value ) {
		savedProps[ name ] = sys.getProperty( name );
		sys.setProperty( name, value );
	}

	private void function removeProp( required string name ) {
		savedProps[ name ] = sys.getProperty( name );
		sys.clearProperty( name );
	}
}
