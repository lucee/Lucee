component extends="org.lucee.cfml.test.LuceeTestCase" labels="compiler" {

	function beforeAll() {
		variables.dir = getDirectoryFromPath( getCurrentTemplatePath() ) & "LDEV7208/";
		if ( !directoryExists( variables.dir ) ) directoryCreate( variables.dir );
		variables.sys = createObject( "java", "java.lang.System" );
		// compiled while the setting is off, it is loaded afterwards
		variables.known = variables.dir & "known.cfm";
		fileWrite( variables.known, 'known #createUUID()#' );
	}

	function afterAll() {
		variables.sys.clearProperty( "lucee.compiler.disable" );
		if ( directoryExists( variables.dir ) ) directoryDelete( variables.dir, true );
	}

	function run( testResults, testBox ) {
		describe( title="LDEV-7208 setting to disable the compiler (precompiled-only mode)", body=function() {

			afterEach( function() {
				variables.sys.clearProperty( "lucee.compiler.disable" );
			} );

			it( title="source is compiled when the setting is not set", body=function( currentSpec ) {
				var file = variables.dir & "default_#createUUID()#.cfm";
				fileWrite( file, 'default' );
				savecontent variable="local.result" { include template="LDEV7208/#listLast( file, '/' )#"; }
				expect( trim( result ) ).toBe( "default" );
			} );

			it( title="source is compiled when the setting is false", body=function( currentSpec ) {
				variables.sys.setProperty( "lucee.compiler.disable", "false" );
				var file = variables.dir & "false_#createUUID()#.cfm";
				fileWrite( file, 'false' );
				savecontent variable="local.result" { include template="LDEV7208/#listLast( file, '/' )#"; }
				expect( trim( result ) ).toBe( "false" );
			} );

			it( title="a template that was not compiled yet fails with a clear error", body=function( currentSpec ) {
				var file = variables.dir & "source_#createUUID()#.cfm";
				fileWrite( file, 'never compiled' );
				variables.sys.setProperty( "lucee.compiler.disable", "true" );
				var msg = "";
				try {
					include template="LDEV7208/#listLast( file, '/' )#";
				}
				catch ( any e ) {
					msg = e.message;
				}
				variables.sys.clearProperty( "lucee.compiler.disable" );
				expect( msg ).toInclude( "precompiled-only mode" );
				expect( msg ).toInclude( "lucee.compiler.disable" );
				expect( msg ).toInclude( listLast( file, "/\" ) );
			} );

			it( title="a component that was not compiled yet fails with a clear error", body=function( currentSpec ) {
				var file = variables.dir & "Cmp#replace( createUUID(), '-', '', 'all' )#.cfc";
				fileWrite( file, 'component { function test() { return 1; } }' );
				variables.sys.setProperty( "lucee.compiler.disable", "true" );
				var msg = "";
				try {
					createObject( "component", "test.tickets.LDEV7208.#listFirst( listLast( file, "/" ), "." )#" );
				}
				catch ( any e ) {
					msg = e.message;
				}
				variables.sys.clearProperty( "lucee.compiler.disable" );
				expect( msg ).toInclude( "precompiled-only mode" );
			} );

			it( title="a template that is already compiled keeps working", body=function( currentSpec ) {
				// compiled while the setting is off
				savecontent variable="local.before" { include template="LDEV7208/known.cfm"; }
				variables.sys.setProperty( "lucee.compiler.disable", "true" );
				var after = "";
				var msg = "";
				try {
					savecontent variable="after" { include template="LDEV7208/known.cfm"; }
				}
				catch ( any e ) {
					msg = e.message;
				}
				variables.sys.clearProperty( "lucee.compiler.disable" );
				expect( msg ).toBe( "" );
				expect( trim( after ) ).toBe( trim( before ) );
			} );

			it( title="the compilation works again when the setting is removed", body=function( currentSpec ) {
				var file = variables.dir & "again_#createUUID()#.cfm";
				fileWrite( file, 'again' );
				variables.sys.setProperty( "lucee.compiler.disable", "true" );
				try {
					include template="LDEV7208/#listLast( file, '/' )#";
				}
				catch ( any e ) {
				}
				variables.sys.clearProperty( "lucee.compiler.disable" );
				savecontent variable="local.result" { include template="LDEV7208/#listLast( file, '/' )#"; }
				expect( trim( result ) ).toBe( "again" );
			} );

		} );
	}

}
