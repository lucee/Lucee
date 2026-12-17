component extends="org.lucee.cfml.test.LuceeTestCase" labels="cache" {

	variables.cacheName = "ldev7098";

	// cachedWithinFlush needs a default function cache, the cachedWithin calls themselves do not
	function beforeAll() {
		var settings = getApplicationSettings();
		variables.prevFunctionCache = ( structKeyExists( settings, "cache" ) && structKeyExists( settings.cache, "function" ) ) ? settings.cache.function : "";
		var caches = {};
		caches[ variables.cacheName ] = {
			class: "lucee.runtime.cache.ram.RamCache",
			storage: false,
			default: "function",
			custom: { "timeToIdleSeconds": 0, "timeToLiveSeconds": 0 }
		};
		application action="update" caches=caches;
	}

	function afterAll() {
		try {
			cacheClear( cacheName=variables.cacheName );
		}
		catch ( any e ) {}
		if ( len( variables.prevFunctionCache ) ) {
			application action="update" caches={ "function": variables.prevFunctionCache };
		}
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7098 cachedWithin argument defaults can read other arguments", function() {

			it( "positional call, unscoped default reads another argument", function() {
				expect( listFirst( cachedDefault( "A" ), "|" ) ).toBe( "A" );
			});

			it( "named call, unscoped default reads another argument", function() {
				expect( listFirst( cachedDefault( a="B" ), "|" ) ).toBe( "B" );
			});

			it( "positional call, arguments-scoped default reads another argument", function() {
				expect( listFirst( cachedDefaultScoped( "C" ), "|" ) ).toBe( "C" );
			});

			it( "named call, arguments-scoped default reads another argument", function() {
				expect( listFirst( cachedDefaultScoped( a="D" ), "|" ) ).toBe( "D" );
			});

			it( "default does not see the arguments of the calling function", function() {
				expect( listFirst( callerWithArgs( "outer" ), "|" ) ).toBe( "inner" );
			});

			it( "the caller's arguments and local scope are restored after the call", function() {
				expect( callerScopesRestored( "outer" ) ).toBe( "outer|kept" );
			});

			it( "caching still works and the key includes the computed default", function() {
				var a = "E" & createUniqueID();
				var first = cachedDefault( a );
				expect( cachedDefault( a ) ).toBe( first );
				expect( cachedDefault( a=a ) ).toBe( first );
				// explicitly passing what the default would compute hits the same entry
				expect( cachedDefault( a, a ) ).toBe( first );
				// a different value for b is a different entry
				expect( cachedDefault( a, "other" ) ).notToBe( first );
			});

			it( "cachedWithinFlush computes the same key as the call", function() {
				var a = "F" & createUniqueID();
				var first = cachedDefault( a );
				expect( cachedWithinFlush( cachedDefault, [ a ] ) ).toBeTrue();
				expect( cachedDefault( a ) ).notToBe( first );
			});

		});
	}

	private function cachedDefault( string a, string b=a ) cachedwithin=createTimeSpan( 0, 0, 0, 10 ) {
		return b & "|" & createUUID();
	}

	private function cachedDefaultScoped( string a, string b=arguments.a ) cachedwithin=createTimeSpan( 0, 0, 0, 10 ) {
		return b & "|" & createUUID();
	}

	private function callerWithArgs( string a ) {
		return cachedDefault( "inner" );
	}

	private function callerScopesRestored( string a ) {
		var l = "kept";
		cachedDefault( "inner" & createUniqueID() );
		return arguments.a & "|" & local.l;
	}
}
