component extends="org.lucee.cfml.test.LuceeTestCase" labels="config" {

	function run( testResults, testBox ) {
		describe( "LDEV-6550 ConfigTranslate preserves cache, monitoring and debugging settings", function() {

			[ "single", "multi" ].each( function( mode ) {
				it( title="preserves settings when converting lucee-server.xml (#mode#)", body=function() {
					var src = '<cfLuceeConfiguration version="5.2">'
						& '<debugging debug="true" database="true" templenabled="true" exception="false" dump="true" tracing="true" timer="true" max-records-logged="15"/>'
						& '<cache default-object="myObj" default-query="myQuery">'
						& '<connection name="myObj" class="org.lucee.extension.cache.eh.EHCache"/>'
						& '</cache>'
						& '<monitoring enabled="true"/>'
						& '</cfLuceeConfiguration>';
					var target = getTempFile( getTempDirectory(), "ldev6550", "json" );
					try {
						var res = configTranslate( source=src, target=target, type="server", mode=mode );
						var out = deserializeJSON( fileRead( target ) );
						var rendered = serializeJSON( out );

						expect( structKeyExists( out, "cache" ) ).toBeTrue( rendered );
						expect( out.cache.defaultObject ?: "" ).toBe( "myObj", rendered );
						expect( out.cache.defaultQuery ?: "" ).toBe( "myQuery", rendered );
						expect( out.cache.keyExists( "connection" ) ).toBeFalse( rendered );
						expect( structKeyExists( out, "caches" ) && structKeyExists( out.caches, "myObj" ) ).toBeTrue( rendered );

						expect( structKeyExists( out, "monitoring" ) ).toBeTrue( rendered );
						expect( out.monitoring.enabled ?: false ).toBeTrue( rendered );
					}
					finally {
						fileDelete( target );
					}
				});
			});

			it( title="preserves disabled monitoring", body=function() {
				var target = getTempFile( getTempDirectory(), "ldev6550", "json" );
				try {
					var res = configTranslate( source='<cfLuceeConfiguration version="5.2"><monitoring enabled="false"/></cfLuceeConfiguration>', target=target, type="server", mode="single" );
					expect( structKeyExists( res, "monitoring" ) && structKeyExists( res.monitoring, "enabled" ) ).toBeTrue( serializeJSON( res ) );
					expect( res.monitoring.enabled ).toBeFalse();
				}
				finally {
					fileDelete( target );
				}
			});

			it( title="writes debugging options where this version reads them", body=function() {
				var target = getTempFile( getTempDirectory(), "ldev6550", "json" );
				try {
					var src = '<cfLuceeConfiguration version="5.2"><debugging database="true" exception="false" templenabled="true" dump="true" tracing="true" timer="true" implicit-access="true" query-usage="true" thread="true" max-records-logged="15"/></cfLuceeConfiguration>';
					var res = configTranslate( source=src, target=target, type="server", mode="single" );
					var rendered = serializeJSON( res );
					var debug = res;
					if ( val( server.lucee.version ) >= 8 ) {
						expect( structKeyExists( res, "monitoring" ) ).toBeTrue( rendered );
						debug = res.monitoring;
					}
					[ "debuggingDatabase", "debuggingTemplate", "debuggingDump", "debuggingTracing", "debuggingTimer", "debuggingImplicitAccess", "debuggingQueryUsage", "debuggingThread" ].each( function( key ) {
						expect( structKeyExists( debug, key ) ).toBeTrue( key & ": " & rendered );
						expect( debug[ key ] ).toBeTrue( key & ": " & rendered );
					});
					expect( structKeyExists( debug, "debuggingException" ) ).toBeTrue( rendered );
					expect( debug.debuggingException ).toBeFalse();
					// The monitoring section is used by Lucee 8.0, including for configurations converted on 7.x
					expect( structKeyExists( res, "monitoring" ) ).toBeTrue( rendered );
					[ "debuggingDatabase", "debuggingTemplate", "debuggingDump", "debuggingTracing", "debuggingTimer", "debuggingImplicitAccess", "debuggingQueryUsage", "debuggingThread" ].each( function( key ) {
						expect( structKeyExists( res.monitoring, key ) ).toBeTrue( "monitoring." & key & ": " & rendered );
						expect( res.monitoring[ key ] ).toBeTrue( "monitoring." & key & ": " & rendered );
					});
					expect( structKeyExists( res.monitoring, "debuggingException" ) ).toBeTrue( rendered );
					expect( res.monitoring.debuggingException ).toBeFalse();
					expect( res.debuggingMaxRecordsLogged ).toBe( 15 );
				}
				finally {
					fileDelete( target );
				}
			});
		});
	}
}
