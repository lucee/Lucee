component extends="org.lucee.cfml.test.LuceeTestCase" labels="maven" {

	function beforeAll() {
		variables.rootDir = getDirectoryFromPath( getCurrentTemplatePath() ) & "../../";
		variables.loaderPom = xmlParse( fileRead( rootDir & "loader/pom.xml" ) );
		variables.loaderBuild = xmlParse( fileRead( rootDir & "loader/build.xml" ) );
		// the loader dependencies that are not on Maven Central and only come from the "repo" repository
		// (org.apache:oro is the OSGi-wrapped bundle, Maven Central's oro:oro has no OSGi headers)
		variables.legacy = [
			"org/apache/oro/2.0.8/oro-2.0.8",
			"fusiondebug/api/server/1.0.20/server-1.0.20",
			"jacob/jacob/1.16.1/jacob-1.16.1",
			"javasysmon/javasysmon/0.3.3/javasysmon-0.3.3",
			"org/samba/jcifs/1.3.17/jcifs-1.3.17",
			"jencrypt/jencrypt/1.4.2.04/jencrypt-1.4.2.04",
			"tagsoup/tagsoup/1.2.1.0002L/tagsoup-1.2.1.0002L"
		];
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7200 the loader resolves its legacy dependencies on a cold Maven cache", function() {

			it( "the loader pom.xml repository 'repo' serves the legacy non-Central dependencies", function() {
				var repos = xmlSearch( loaderPom, "//*[local-name()='repository'][*[local-name()='id']='repo']/*[local-name()='url']" );
				expect( arrayLen( repos ) ).toBe( 1 );
				expectServes( trim( repos[ 1 ].xmlText ) );
			});

			it( "the loader build.xml remoterepo 'repo' serves the legacy non-Central dependencies", function() {
				var repos = xmlSearch( loaderBuild, "//*[local-name()='remoterepo'][@id='repo']" );
				expect( arrayLen( repos ) ).toBe( 1 );
				expectServes( trim( repos[ 1 ].xmlAttributes.url ) );
			});

		});
	}

	private function expectServes( required string repoUrl ) {
		var base = reReplace( arguments.repoUrl, "/+$", "" ) & "/";
		for ( var path in variables.legacy ) {
			for ( var ext in [ ".pom", ".jar" ] ) {
				var u = base & path & ext;
				http url=u method="HEAD" timeout=20 result="local.res";
				expect( res.status_code ).toBe( 200, u );
			}
		}
	}
}
