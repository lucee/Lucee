component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV3473" {
	private function makeFactorMixin( required numeric factor ) {
		return function() { return factor; };
	}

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
			it( title="serializable closure mixin survives serialize()/evaluate()", body=function() {
				var factor = 3;
				var label = { text: "x" };
				var c = new LDEV3473.Task3473();
				c.cb = function( n ) { return ( n * factor ) & label.text; };
				var d = evaluate( serialize( c ) );
				expect( structKeyExists( d, "cb" ) ? d.cb( 2 ) : "missing" ).toBe( "6x" );
			});
			it( title="mixin closure capturing a non serializable Java object is left out, serialize() does not throw", body=function() {
				var obj = new java:java.lang.Object();
				var c = new LDEV3473.Task3473();
				c.data = { a: 1 };
				c.cb = function() { return obj.toString(); };
				var s = serialize( c );
				var d = evaluate( s );
				expect( structKeyExists( d, "cb" ) ).toBeFalse();
				expect( d.hello() & d.data.a ).toBe( "hello1" );
			});
			it( title="mixin closure capturing a stream is left out, serializable mixins next to it are kept", body=function() {
				var out = new java:java.io.ByteArrayOutputStream();
				var factor = 2;
				function tmp() { return "mixin"; }
				var c = new LDEV3473.Task3473();
				c.before = tmp;
				c.stream = function() { out.write( 1 ); };
				c.after = makeFactorMixin( factor ); // defined in its own function, so it doesn't share the local scope holding the stream
				c.tail = "end";
				var d = evaluate( serialize( c ) );
				expect( structKeyExists( d, "stream" ) ).toBeFalse();
				expect( d.before() ).toBe( "mixin" );
				expect( d.after() ).toBe( 2 );
				expect( d.tail ).toBe( "end" );
			});
			it( title="mixin closure capturing a component survives", body=function() {
				var other = new LDEV3473.Base3473();
				var c = new LDEV3473.Task3473();
				c.cb = function() { return other.baseFn(); };
				var d = evaluate( serialize( c ) );
				expect( structKeyExists( d, "cb" ) ? d.cb() : "missing" ).toBe( "base" );
			});
		});
	}
}
