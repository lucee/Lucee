component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV7176" {

	function run( testResults, testBox ) {
		describe( "LDEV-7176 getApplicationSettings().javaSettings", function() {

			it( title="loadCFMLClassPath returns true when it is enabled", body=function( currentSpec ) {
				var javaSettings = getJavaSettings( { loadCFMLClassPath: true } );
				expect( javaSettings.loadCFMLClassPath ).toBeBoolean();
				expect( javaSettings.loadCFMLClassPath ).toBeTrue();
			});

			it( title="loadCFMLClassPath returns false when it is disabled", body=function( currentSpec ) {
				var javaSettings = getJavaSettings( { loadCFMLClassPath: false } );
				expect( javaSettings.loadCFMLClassPath ).toBeBoolean();
				expect( javaSettings.loadCFMLClassPath ).toBeFalse();
			});

			it( title="loadPaths contains the resolved path", body=function( currentSpec ) {
				var javaSettings = getJavaSettings( { loadCFMLClassPath: true } );
				var paths = listToArray( javaSettings.loadPaths ).map( function( path ) {
					return normalizePath( path );
				});
				expect( paths ).toInclude( normalizePath( javaSettings.folder ) );
			});

			it( title="reloadOnChange and watchInterval return the values from Application.cfc", body=function( currentSpec ) {
				var javaSettings = getJavaSettings( { reloadOnChange: true, watchInterval: 30 } );
				expect( javaSettings.reloadOnChange ).toBeTrue();
				expect( javaSettings.watchInterval ).toBe( 30 );
			});

			it( title="settings not defined in Application.cfc return the server values", body=function( currentSpec ) {
				var javaSettings = getJavaSettings( {} );
				var serverSettings = getApplicationSettings().javaSettings;
				expect( javaSettings.loadCFMLClassPath ).toBe( serverSettings.loadCFMLClassPath );
				expect( javaSettings.reloadOnChange ).toBe( serverSettings.reloadOnChange );
				expect( javaSettings.watchInterval ).toBe( serverSettings.watchInterval );
			});
		});
	}

	private struct function getJavaSettings( required struct settings ) {
		var result = _InternalRequest(
			template: createURI( "LDEV7176/index.cfm" ),
			url: arguments.settings
		);
		return deserializeJSON( result.filecontent );
	}

	private string function normalizePath( required string path ) {
		return listChangeDelims( arguments.path, "/", "\/" );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & arguments.calledName;
	}

}
