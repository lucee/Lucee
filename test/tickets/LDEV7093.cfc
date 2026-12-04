component extends="org.lucee.cfml.test.LuceeTestCase" labels="mappings" {

	function beforeAll() {
		variables.cfg = getPageContext().getConfig();
		try {
			variables.configUtil = createObject( "java", "lucee.runtime.config.ConfigUtil" );
		}
		catch ( any e ) {
			variables.configUtil = createObject( "java", "lucee.runtime.config.ConfigWebUtil" );
		}
		variables.threadUtil = createObject( "java", "lucee.runtime.thread.ThreadUtil" );
		variables.devNull = createObject( "java", "lucee.commons.io.DevNullOutputStream" ).DEV_NULL_OUTPUT_STREAM;
		variables.customTagFile = nullValue();

		var mappings = variables.cfg.getCustomTagMappings();
		if ( !isNull( mappings ) && arrayLen( mappings ) ) {
			var physical = mappings[ 1 ].getPhysical();
			if ( !isNull( physical ) && physical.isDirectory() ) {
				variables.customTagName = "LDEV7093_#createUniqueId()#";
				variables.customTagFile = physical.getRealResource( variables.customTagName & ".cfm" );
				fileWrite( variables.customTagFile.getAbsolutePath(), "I-am-a-custom-tag" );
			}
		}
	}

	function afterAll() {
		if ( !isNull( variables.customTagFile ) && variables.customTagFile.exists() ) {
			variables.customTagFile.delete();
		}
	}

	function run( testResults, testBox ) {
		describe( "LDEV-7093 internal mappings are not resolved for web requests", function() {

			it( title="a web request for /mapping-tag/Dump.cfc is not resolved", body=function() {
				expect( webRequestResolved( "/mapping-tag/Dump.cfc", true ) ).toBeFalse();
			});

			it( title="a web request for /lucee-server/admin/info/Info.cfc is not resolved", body=function() {
				expect( webRequestResolved( "/lucee-server/admin/info/Info.cfc", true ) ).toBeFalse();
			});

			it( title="a web request for /mapping-customtag/{tag} is not resolved", skip=isNull( variables.customTagFile ), body=function() {
				expect( webRequestResolved( "/mapping-customtag/#variables.customTagName#.cfm", true ) ).toBeFalse();
			});

			it( title="internal loading of /mapping-tag/Dump.cfc still works", body=function() {
				expect( webRequestResolved( "/mapping-tag/Dump.cfc", false ) ).toBeTrue();
			});

			it( title="core CFML tags still load", body=function() {
				savecontent variable="local.out" {
					dump( 1 );
				}
				expect( len( trim( out ) ) ).toBeGT( 0 );
			});

			it( title="custom tags still load", skip=isNull( variables.customTagFile ), body=function() {
				savecontent variable="local.out" {
					cfmodule( template=variables.customTagFile.getAbsolutePath() );
				}
				expect( trim( out ) ).toBe( "I-am-a-custom-tag" );
			});

			it( title="onServerStart can still find a template under /lucee-server", body=function() {
				var ps = variables.configUtil.getPageSourceExisting(
					getPageContext(), variables.cfg, nullValue(), "/lucee-server/admin/info/Info.cfc",
					false, true, true, false
				);
				expect( isNull( ps ) ).toBeFalse( "Info.cfc under /lucee-server was not found with onlyTopLevel=false" );
				expect( ps.exists() ).toBeTrue();
			});

			it( title="the /lucee-server mapping is not web accessible, /lucee still is", body=function() {
				expect( mapping( "/lucee-server" ).isTopLevel() ).toBeFalse();
				expect( mapping( "/lucee" ).isTopLevel() ).toBeTrue();
				expect( variables.cfg.getDefaultTagMapping().isTopLevel() ).toBeFalse();
				expect( variables.cfg.getDefaultFunctionMapping().isTopLevel() ).toBeFalse();
			});

			it( title="a web request for the administrator under /lucee still resolves", body=function() {
				var adminPath = adminIndexPath();
				expect( len( adminPath ) ).toBeGT( 0, "administrator index was not found under /lucee or /admin" );
				expect( webRequestResolved( adminPath, true ) ).toBeTrue();
			});

		});
	}

	// same flag Request.exe uses for HTTP (onlyTopLevel=true) or an internal include (false)
	private boolean function webRequestResolved( required string path, required boolean onlyTopLevel ) {
		var _pc = variables.threadUtil.createPageContext(
			variables.cfg, variables.devNull, "localhost", arguments.path, "",
			javacast( "null", "" ), javacast( "null", "" ), javacast( "null", "" ),
			javacast( "null", "" ), javacast( "null", "" ),
			false, javacast( "long", 20000 )
		);
		try {
			_pc.executeCFML( arguments.path, true, arguments.onlyTopLevel );
			return true;
		}
		catch ( missinginclude e ) {
			return false;
		}
		catch ( any e ) {
			// the template was found and ran, even if it then threw
			return true;
		}
		finally {
			variables.cfg.getFactory().releaseLuceePageContext( _pc, true );
		}
	}

	private function mapping( required string virtual ) {
		var mappings = variables.cfg.getConfigServerImpl().getMappings();
		for ( var m in mappings ) {
			if ( m.getVirtual() == arguments.virtual ) return m;
		}
		// web config mappings, e.g. a web context /lucee
		for ( var m in variables.cfg.getMappings() ) {
			if ( m.getVirtual() == arguments.virtual ) return m;
		}
		throw "mapping [#arguments.virtual#] not found";
	}

	private string function adminIndexPath() {
		var env = server.system.environment.LUCEE_TEST_ADMIN_PATH ?: "";
		var candidates = [];
		if ( len( env ) ) arrayAppend( candidates, env );
		arrayAppend( candidates, "/lucee/admin/", true );
		arrayAppend( candidates, "/admin/", true );
		for ( var root in candidates ) {
			if ( right( root, 1 ) != "/" ) root &= "/";
			if ( !isNull( getPageContext().getRelativePageSourceExisting( root & "index.cfm" ) ) ) return root & "index.cfm";
		}
		return "";
	}

}
