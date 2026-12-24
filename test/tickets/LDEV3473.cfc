component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV3473" {
	function run( testResults, testBox ) {
		describe( "LDEV-3473 runtime mixins lost on serialize/deserialize", function() {
			it( title="mixin from outside survives serialize()/evaluate()", body=function() {
				function tmp() { return "mixin"; }
				var c = new LDEV3473.Task3473();
				c.mixin = tmp;
				var d = evaluate( serialize( c ) );
				expect( structKeyExists( d, "mixin" ) ? d.mixin() : "missing" ).toBe( "mixin" );
			});
			it( title="own function stored under another key survives", body=function() {
				var c = new LDEV3473.Task3473();
				c.addMine();
				var d = evaluate( serialize( c ) );
				expect( structKeyExists( d, "mine" ) ? d.mine() : "missing" ).toBe( "hello" );
			});
			it( title="regular functions, inherited functions and data still work", body=function() {
				var c = new LDEV3473.Task3473();
				c.data = { a: 1 };
				var s = serialize( c );
				var d = evaluate( s );
				expect( d.hello() & d.baseFn() & d.data.a & ( find( "evaluateJava", s ) ? " java" : "" ) ).toBe( "hellobase1" );
			});
		});
	}
}
