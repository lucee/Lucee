component extends="org.lucee.cfml.test.LuceeTestCase" labels="maven" {

	function run( testResults, testBox ) {
		describe( "LDEV-6705: one Maven repository list for all downloads", function() {

			it( "the shared list is the release repositories followed by the mixed repositories", function() {
				var expected = [];
				loop array=coreMUP().getDefaultRepositoryReleases() item="local.r" {
					if ( !arrayContains( expected, r.url ) ) arrayAppend( expected, r.url );
				}
				loop array=coreMUP().getDefaultRepositoryMixed() item="local.r" {
					if ( !arrayContains( expected, r.url ) ) arrayAppend( expected, r.url );
				}
				expect( toArray( coreMUP().getDefaultRepositoryURLs( false ) ) ).toBe( expected );
				expect( arrayLen( expected ) ).toBeGTE( 2 );
			});

			it( "snapshots use the snapshot repositories first, then the mixed repositories", function() {
				var expected = [];
				loop array=coreMUP().getDefaultRepositorySnapshots() item="local.r" {
					if ( !arrayContains( expected, r.url ) ) arrayAppend( expected, r.url );
				}
				loop array=coreMUP().getDefaultRepositoryMixed() item="local.r" {
					if ( !arrayContains( expected, r.url ) ) arrayAppend( expected, r.url );
				}
				expect( toArray( coreMUP().getDefaultRepositoryURLs( true ) ) ).toBe( expected );
			});

			it( "the loader (bundle downloads) uses the same list as the core", function() {
				var loaderMUP = createObject( "java", "lucee.loader.engine.mvn.MavenUpdateProvider" );
				expect( toArray( loaderMUP.getDefaultRepositoriesReleases() ) ).toBe( toArray( coreMUP().getDefaultRepositoryURLs( false ) ) );
				expect( toArray( loaderMUP.getDefaultRepositoriesSnapshots() ) ).toBe( toArray( coreMUP().getDefaultRepositoryURLs( true ) ) );
			});

			it( "the OSGi bundle provider (core) uses the same list", function() {
				var urls = [];
				loop array=createObject( "java", "lucee.runtime.config.s3.BundleProvider" ).getDefaultProviderDetailsMvn() item="local.u" {
					arrayAppend( urls, u.toExternalForm() );
				}
				var explicit = server.system.properties[ "lucee.mvn.bundle.detail" ] ?: ( server.system.environment[ "LUCEE_MVN_BUNDLE_DETAIL" ] ?: "" );
				if ( len( trim( explicit ) ) ) expect( arrayLen( urls ) ).toBe( 1 );
				else expect( urls ).toBe( toArray( coreMUP().getDefaultRepositoryURLs( false ) ) );
			});

			it( "POM dependency resolution uses the same list, in the same order", function() {
				// 8.0: POM uses the configured release repositories (MavenUpdateProvider.getReleaseRepositories)
				var pomUrls = [];
				loop array=toArray( coreMUP().getReleaseRepositories( getPageContext().getConfig() ) ) item="local.r" {
					arrayAppend( pomUrls, r.getUrl() );
				}
				var last = 0;
				loop array=toArray( coreMUP().getDefaultRepositoryURLs( false ) ) item="local.u" {
					var pos = arrayFind( pomUrls, u );
					expect( pos ).toBeGT( last, "[#u#] missing or out of order in #serializeJSON( pomUrls )#" );
					last = pos;
				}
			});
		});
	}

	private function coreMUP() {
		return createObject( "java", "lucee.runtime.config.maven.MavenUpdateProvider" );
	}

	private array function toArray( required any list ) {
		var arr = [];
		loop array=list item="local.e" {
			arrayAppend( arr, e );
		}
		return arr;
	}
}
