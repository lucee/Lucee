component extends="org.lucee.cfml.test.LuceeTestCase" {

	function run( testResults, testBox ) {

		describe( "LDEV-7057: literal keys in runtime variable-name strings", function() {

			it( title="quoted strings, numbers and booleans are accepted as bracket keys", body=function() {
				var susi = { "one": "A", "1": "B", "1.5": "C", "-2": "D", "true": "E", "false": "F" };
				expect( structGet( "susi[""one""]" ) ).toBe( "A" );
				expect( structGet( "susi['one']" ) ).toBe( "A" );
				expect( structGet( "susi[1]" ) ).toBe( "B" );
				expect( structGet( "susi[ 1 ]" ) ).toBe( "B" );
				expect( structGet( "susi[1.5]" ) ).toBe( "C" );
				expect( structGet( "susi[-2]" ) ).toBe( "D" );
				expect( structGet( "susi[true]" ) ).toBe( "E" );
				expect( structGet( "susi[TRUE]" ) ).toBe( "E" );
				expect( structGet( "susi[false]" ) ).toBe( "F" );
				expect( isDefined( "susi[""one""]" ) ).toBeTrue();
				expect( isDefined( "susi[1]" ) ).toBeTrue();
				expect( isDefined( "susi[true]" ) ).toBeTrue();
				expect( empty( "susi[""missing""]" ) ).toBeTrue();
				expect( empty( "susi[""one""]" ) ).toBeFalse();
			} );

			it( title="identifiers, function calls, operators and hash expressions are rejected", body=function() {
				var susi = { one: 1 };
				var peter = "one";
				expect( function() { structGet( "susi[peter]" ); } ).toThrow();
				expect( function() { isDefined( "susi[peter]" ); } ).toThrow();
				expect( function() { empty( "susi[peter]" ); } ).toThrow();
				expect( function() { structGet( "susi[now()]" ); } ).toThrow();
				expect( function() { structGet( "susi[1+1]" ); } ).toThrow();
				expect( function() { structGet( "susi[##peter##]" ); } ).toThrow();
			} );

			it( title="param, savecontent, structSort, valueList and getVariable/setVariable accept literal keys", body=function() {
				var susi = { "one": "keep" };
				param name="susi[""one""]" default="nope";
				expect( susi[ "one" ] ).toBe( "keep" );
				param name="susi[""two""]" default="added";
				expect( susi[ "two" ] ).toBe( "added" );

				savecontent variable="susi[""out""]" {
					writeOutput( "Z" );
				}
				expect( susi[ "out" ] ).toBe( "Z" );

				setVariable( "susi[""sv""]", "SV" );
				expect( getVariable( "susi[""sv""]" ) ).toBe( "SV" );

				var data = {
					a: { sub: { "k": 2 } },
					b: { sub: { "k": 1 } }
				};
				var keys = structSort( data, "numeric", "asc", "sub[""k""]" );
				expect( keys[ 1 ] ).toBe( "b" );
				expect( keys[ 2 ] ).toBe( "a" );

				var bag = { q: queryNew( "col", "varchar", [ [ "x" ], [ "y" ] ] ) };
				expect( valueList( "bag[""q""].col" ) ).toBe( "x,y" );
				expect( quotedValueList( "bag[""q""].col" ) ).toBe( "'x','y'" );
			} );

			it( title="this.variableNameExpressions=true restores the previous behaviour", body=function() {
				var uri = createURI( "LDEV7057" );
				var result = _InternalRequest( template: "#uri#/legacy.cfm" );
				expect( result.filecontent.trim() ).toBe( "SUCCESS" );
			} );

			it( title="the default application setting is off and a literal-key loop stays cheap", body=function() {
				expect( getApplicationSettings().variableNameExpressions ).toBeFalse();
				var susi = { "1": "B" };
				var i = 0;
				var n = 5000;
				while ( i < n ) {
					isDefined( "susi[1]" );
					i++;
				}
				expect( isDefined( "susi[1]" ) ).toBeTrue();
			} );

		} );
	}

	private string function createURI( string calledName ) {
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" )#/";
		return baseURI & calledName;
	}

}
