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

			it( title="a precompiled template (bytecode in a .cfm) keeps working", body=function( currentSpec ) {
				var name = "pre_#replace( createUUID(), '-', '', 'all' )#.cfm";
				var file = variables.dir & name;
				fileWrite( file, 'precompiled' );
				compileToBytecode( file, true, "", false );
				expect( createObject( "java", "lucee.commons.lang.ClassUtil" ).isBytecode( fileReadBinary( file ) ) ).toBeTrue();
				variables.sys.setProperty( "lucee.compiler.disable", "true" );
				var msg = "";
				var result = "";
				try {
					savecontent variable="result" { include template="LDEV7208/#name#"; }
				}
				catch ( any e ) {
					msg = e.message;
				}
				variables.sys.clearProperty( "lucee.compiler.disable" );
				expect( msg ).toBe( "" );
				expect( trim( result ) ).toBe( "precompiled" );
			} );

			it( title="a precompiled component (bytecode in a .cfc) keeps working", body=function( currentSpec ) {
				var name = "PreCmp#replace( createUUID(), '-', '', 'all' )#";
				var file = variables.dir & name & ".cfc";
				fileWrite( file, 'component { function test() { return "precompiled"; } }' );
				compileToBytecode( file, true, "", false );
				expect( createObject( "java", "lucee.commons.lang.ClassUtil" ).isBytecode( fileReadBinary( file ) ) ).toBeTrue();
				variables.sys.setProperty( "lucee.compiler.disable", "true" );
				var msg = "";
				var result = "";
				try {
					result = createObject( "component", "test.tickets.LDEV7208.#name#" ).test();
				}
				catch ( any e ) {
					msg = e.message;
				}
				variables.sys.clearProperty( "lucee.compiler.disable" );
				expect( msg ).toBe( "" );
				expect( result ).toBe( "precompiled" );
			} );

			it( title="a template from a .lar archive keeps working", body=function( currentSpec ) {
				var virtual = "/ldev7208-archive";
				var src = variables.dir & "arcsrc/";
				var lar = variables.dir & "ldev7208.lar";
				var pw = request.WEBADMINPASSWORD;
				directoryCreate( src, true, true );
				fileWrite( src & "hello.cfm", "<cfset writeOutput( 'from-archive' )>" );
				admin action="updateMapping" type="web" password="#pw#" virtual="#virtual#" physical="#src#" archive="" primary="physical" toplevel="true" trusted="no";
				try {
					admin action="createArchive" type="web" password="#pw#" file="#lar#" virtual="#virtual#" addCFMLFiles="false" addNonCFMLFiles="false";
					directoryDelete( src, true );
					admin action="updateMapping" type="web" password="#pw#" virtual="#virtual#" physical="" archive="#lar#" primary="archive" toplevel="true" trusted="no";
					variables.sys.setProperty( "lucee.compiler.disable", "true" );
					var msg = "";
					var result = "";
					try {
						savecontent variable="result" { include template="#virtual#/hello.cfm"; }
					}
					catch ( any e ) {
						msg = e.message;
					}
					variables.sys.clearProperty( "lucee.compiler.disable" );
					expect( msg ).toBe( "" );
					expect( trim( result ) ).toBe( "from-archive" );
				}
				finally {
					variables.sys.clearProperty( "lucee.compiler.disable" );
					try { admin action="removeMapping" type="web" password="#pw#" virtual="#virtual#"; } catch ( any e ) {}
				}
			} );

			it( title="render() of a new string fails with a clear error", body=function( currentSpec ) {
				var code = "<cfset x = #randRange( 1, 100000 )# + #getTickCount()#>";
				variables.sys.setProperty( "lucee.compiler.disable", "true" );
				var msg = "";
				try {
					render( code );
				}
				catch ( any e ) {
					msg = e.message;
				}
				variables.sys.clearProperty( "lucee.compiler.disable" );
				expect( msg ).toInclude( "precompiled-only mode" );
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
