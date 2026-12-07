component extends="org.lucee.cfml.test.LuceeTestCase" labels="maven" {

	function beforeAll() {
		variables.mavenDir = getPageContext().getConfig().getMavenDir().getAbsolutePath();
		variables.group = "ldev7066" & lCase( replace( createUUID(), "-", "", "all" ) );

		// "first" needs lib 1.0, "second" needs lib 2.0, so only lib 2.0 is used
		artifact( artifactId="first", version="1.0", dependency="lib:1.0" );
		artifact( artifactId="second", version="1.0", dependency="lib:2.0" );
		artifact( artifactId="lib", version="2.0" );
		// has no jar, so Lucee throws an error when it tries to download it
		artifact( artifactId="lib", version="1.0", jar=false );
	}

	function afterAll() {
		var dir = variables.mavenDir & "/" & variables.group;
		if ( directoryExists( dir ) ) directoryDelete( dir, true );
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7066: javaSettings.maven only downloads the jar versions that are used", function() {

			it( "does not download the lower version of a shared dependency", function() {
				expect( getJars( [ "first:1.0", "second:1.0" ] ) ).toBe( "first-1.0.jar,lib-2.0.jar,second-1.0.jar" );
			});

			it( "throws an error when the jar of a used version is not available", function() {
				expect( function() {
					getJars( [ "first:1.0" ] );
				}).toThrow();
			});

		});
	}

	// names of the jars Lucee loads for the given artifacts
	private string function getJars( required array artifacts ) {
		var maven = arguments.artifacts.map( function( a ) {
			return variables.group & ":" & a;
		});
		var settings = createObject( "java", "lucee.runtime.listener.JavaSettingsImpl" ).getInstance( createObject( "java", "lucee.runtime.engine.ThreadLocalPageContext" ).getConfigServer(), { maven: maven }, nullValue() );
		var names = [];
		loop array=settings.getAllResources().toArray() item="local.jar" {
			arrayAppend( names, jar.getName() );
		}
		return listSort( arrayToList( names ), "text" );
	}

	// creates an artifact in the local Maven directory, so the test does not need a remote repository
	private void function artifact( required string artifactId, required string version, string dependency = "", boolean jar = true ) {
		var dir = "#variables.mavenDir#/#variables.group#/#arguments.artifactId#/#arguments.version#/";
		var file = dir & arguments.artifactId & "-" & arguments.version;
		var dependencies = "";
		if ( len( arguments.dependency ) ) {
			dependencies = "<dependencies><dependency>
				<groupId>#variables.group#</groupId>
				<artifactId>#listFirst( arguments.dependency, ":" )#</artifactId>
				<version>#listLast( arguments.dependency, ":" )#</version>
			</dependency></dependencies>";
		}
		directoryCreate( dir, true );
		fileWrite( file & ".pom", "<project>
			<modelVersion>4.0.0</modelVersion>
			<groupId>#variables.group#</groupId>
			<artifactId>#arguments.artifactId#</artifactId>
			<version>#arguments.version#</version>
			#dependencies#
		</project>" );
		if ( arguments.jar ) fileWrite( file & ".jar", "test" );
	}

}
