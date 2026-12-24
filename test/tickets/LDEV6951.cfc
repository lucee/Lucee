import java.lang.System;
import java.util.Hashtable;
import lucee.loader.util.VersionImpl;
import lucee.runtime.engine.InfoImpl;

component extends="org.lucee.cfml.test.LuceeTestCase" labels="extensions" {

	function run( testResults, testBox ) {
		describe( "LDEV-6951 manifest default for lucee.extensions.config.only", function() {

			it( title="defaults to true when Require-Extension and Extensions-Config-Only are absent", body=function( currentSpec ) {
				withConfigOnly( nullValue(), function() {
					var info = makeInfo( {} );
					expect( info.getExtensionsConfigOnlyDefault() ).toBeTrue();
					expect( info.isExtensionsConfigOnly() ).toBeTrue();
				});
			});

			it( title="defaults to false when Require-Extension is set in the manifest (custom lucee.jar)", body=function( currentSpec ) {
				withConfigOnly( nullValue(), function() {
					var info = makeInfo( { "Require-Extension": "org.lucee:s3-extension:2.2.0.12:lite" } );
					expect( info.getExtensionsConfigOnlyDefault() ).toBeFalse();
					expect( info.isExtensionsConfigOnly() ).toBeFalse();
				});
			});

			it( title="honours explicit Extensions-Config-Only manifest header in both directions", body=function( currentSpec ) {
				withConfigOnly( nullValue(), function() {
					var infoFalse = makeInfo( { "Extensions-Config-Only": "false" } );
					expect( infoFalse.getExtensionsConfigOnlyDefault() ).toBeFalse();
					expect( infoFalse.isExtensionsConfigOnly() ).toBeFalse();

					var infoTrue = makeInfo( {
						"Require-Extension": "org.lucee:s3-extension:2.2.0.12:lite",
						"Extensions-Config-Only": "true"
					} );
					expect( infoTrue.getExtensionsConfigOnlyDefault() ).toBeTrue();
					expect( infoTrue.isExtensionsConfigOnly() ).toBeTrue();
				});
			});

			it( title="explicit lucee.extensions.config.only system property overrides the manifest default", body=function( currentSpec ) {
				var standardInfo = makeInfo( {} );
				var customInfo = makeInfo( { "Require-Extension": "org.lucee:s3-extension:2.2.0.12:lite" } );

				withConfigOnly( "true", function() {
					expect( standardInfo.isExtensionsConfigOnly() ).toBeTrue();
					expect( customInfo.isExtensionsConfigOnly() ).toBeTrue();
				});

				withConfigOnly( "false", function() {
					expect( standardInfo.isExtensionsConfigOnly() ).toBeFalse();
					expect( customInfo.isExtensionsConfigOnly() ).toBeFalse();
				});
			});

		});
	}

	private any function makeInfo( struct extraHeaders ) {
		var headers = new Hashtable();
		headers.put( "Minor-Name", "Aibo" );
		headers.put( "Built-Date", "2026/12/24 00:00:00 UTC" );
		for ( var k in extraHeaders ) {
			headers.put( k, extraHeaders[ k ] );
		}
		var version = VersionImpl::parseVersion( "9.0.0.1", VersionImpl::emptyVersion );
		return new InfoImpl( version, headers );
	}

	private void function withConfigOnly( any value, function fn ) {
		var key = "lucee.extensions.config.only";
		var prev = System::getProperty( key );
		try {
			if ( isNull( value ) ) System::clearProperty( key );
			else System::setProperty( key, value );
			fn();
		}
		finally {
			if ( isNull( prev ) ) System::clearProperty( key );
			else System::setProperty( key, prev );
		}
	}

}
