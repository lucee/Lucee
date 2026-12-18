component extends="org.lucee.cfml.test.LuceeTestCase" labels="config,datasource,secret" {

	function beforeAll() {
		variables.dsDef = server.getDatasource( "h2", server._getTempDir( "ldev7110" ) );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7110 an unresolvable {secret:} placeholder in one datasource", function() {

			it( "skips only that datasource (unknown secret provider)", function() {
				var loaded = load( {
					ldev7110good1: ds( "ldev7110good1", "plain1" ),
					ldev7110bad: ds( "ldev7110bad", "{secret:ldev7110nosuchprovider:some.key}" ),
					ldev7110good2: ds( "ldev7110good2", "plain2" )
				} );
				expect( loaded.containsKey( "ldev7110good1" ) ).toBeTrue();
				expect( loaded.containsKey( "ldev7110good2" ) ).toBeTrue();
				expect( loaded.containsKey( "ldev7110bad" ) ).toBeFalse();
				expect( loaded.size() ).toBe( 2 );
			});

			it( "skips only that datasource (no provider has the key)", function() {
				var loaded = load( {
					ldev7110bad: ds( "ldev7110bad", "{secret:ldev7110.missing.key}" ),
					ldev7110good: ds( "ldev7110good", "plain" )
				} );
				expect( loaded.containsKey( "ldev7110good" ) ).toBeTrue();
				expect( loaded.containsKey( "ldev7110bad" ) ).toBeFalse();
				expect( loaded.size() ).toBe( 1 );
			});

			it( "skips a datasource with an unresolvable placeholder in another setting", function() {
				var bad = ds( "ldev7110bad", "plain" );
				bad.username = "{secret:ldev7110nosuchprovider:user}";
				var loaded = load( {
					ldev7110bad: bad,
					ldev7110good: ds( "ldev7110good", "plain" )
				} );
				expect( loaded.containsKey( "ldev7110good" ) ).toBeTrue();
				expect( loaded.containsKey( "ldev7110bad" ) ).toBeFalse();
			});

			it( "still replaces the placeholders of the other datasources", function() {
				var key = "ldev7110.pw";
				var good = ds( "ldev7110good", "{system:#key#}" );
				createObject( "java", "java.lang.System" ).setProperty( key, "from-system-property" );
				try {
					var loaded = load( {
						ldev7110bad: ds( "ldev7110bad", "{secret:ldev7110nosuchprovider:key}" ),
						ldev7110good: good
					} );
					expect( loaded.containsKey( "ldev7110good" ) ).toBeTrue();
					expect( loaded.get( "ldev7110good" ).getPassword() ).toBe( "from-system-property" );
				}
				finally {
					createObject( "java", "java.lang.System" ).clearProperty( key );
				}
			});

			it( "loads all datasources when all placeholders are resolvable", function() {
				var loaded = load( {
					ldev7110good1: ds( "ldev7110good1", "plain1" ),
					ldev7110good2: ds( "ldev7110good2", "plain2" )
				} );
				expect( loaded.size() ).toBe( 2 );
			});

		});
	}

	private function ds( required string database, required string password ) {
		var data = duplicate( variables.dsDef );
		data.database = arguments.database;
		data.password = arguments.password;
		return data;
	}

	// loads the datasources the same way the server config does
	private function load( required struct dataSources ) {
		var config = createObject( "java", "lucee.runtime.config.ConfigUtil" ).getConfigServerImpl( getPageContext().getConfig() );
		return createObject( "java", "lucee.runtime.config.ConfigFactoryImpl" ).loadDataSources( config, { dataSources: arguments.dataSources } );
	}

}
