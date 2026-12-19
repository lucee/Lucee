component extends="org.lucee.cfml.test.LuceeTestCase" labels="metadata" {

	function run( testResults, testBox ) {
		describe( "LDEV-7149 getComponentMetadata(path, executeBody=false) does not run the component body", function() {

			beforeEach( function() {
				request.LDEV7149_bodyRuns = [];
			});

			it( title="the body is not executed and produces no output", body=function( currentSpec ) {
				savecontent variable="local.out" {
					var md = getComponentMetadata( "LDEV7149.Body", false );
				}
				expect( request.LDEV7149_bodyRuns ).toBeEmpty();
				expect( trim( out ) ).toBe( "" );
				expect( md.name ).toInclude( "LDEV7149.Body" );
			});

			it( title="the metadata still contains functions, properties, extends and implements", body=function( currentSpec ) {
				var md = getComponentMetadata( path="LDEV7149.Body", executeBody=false );
				expect( functionNames( md ) ).toBe( "doIt,getFoo,priv,setFoo,staticFn" );
				expect( md.hint ).toBe( "LDEV-7149" );
				expect( md.accessors ).toBeTrue();
				expect( md.properties ).toHaveLength( 1 );
				expect( md.properties[ 1 ].name ).toBe( "foo" );
				expect( md.properties[ 1 ].default ).toBe( "bar" );
				expect( functionNames( md.extends ) ).toBe( "baseFn" );
				expect( structKeyList( md.implements ) ).toInclude( "IFace" );
				expect( request.LDEV7149_bodyRuns ).toBeEmpty();
			});

			it( title="a body that throws does not affect the metadata", body=function( currentSpec ) {
				var md = getComponentMetadata( "LDEV7149.Throws", false );
				expect( functionNames( md ) ).toBe( "declared" );
			});

			it( title="by default the body is still executed", body=function( currentSpec ) {
				savecontent variable="local.out" {
					var md = getComponentMetadata( "LDEV7149.Body" );
				}
				expect( request.LDEV7149_bodyRuns ).toBe( [ "Base", "Body" ] );
				expect( functionNames( md ) ).toBe( "doIt,getFoo,priv,setFoo,staticFn" );
			});

			it( title="metadata read without the body is not cached for instances", body=function( currentSpec ) {
				var md = getComponentMetadata( "LDEV7149.Injected", false );
				expect( functionNames( md ) ).toBe( "declared" );

				var cfc = new LDEV7149.Injected();
				expect( arrayLen( getMetadata( cfc ).functions ) ).toBe( 2 );
				expect( arrayLen( getComponentMetadata( "LDEV7149.Injected" ).functions ) ).toBe( 2 );
			});

			it( title="components loaded with the body still work as before", body=function( currentSpec ) {
				var cfc = new LDEV7149.Body();
				expect( cfc.getFoo() ).toBe( "bar" );
				expect( LDEV7149.Body::staticFn() ).toBe( "static" );
				expect( request.LDEV7149_bodyRuns ).toBe( [ "Base", "Body" ] );
			});

		});
	}

	private string function functionNames( required struct md ) {
		var names = [];
		loop array=( md.functions ?: [] ) item="local.f" {
			names.append( f.name );
		}
		names.sort( "textnocase" );
		return names.toList();
	}

}
