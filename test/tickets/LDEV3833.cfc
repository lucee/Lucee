component extends="org.lucee.cfml.test.LuceeTestCase" labels="runAsync" {
	function run( testResults, testBox ) {
		describe( "LDEV-3833 runAsync gets the url and form scopes of the caller", function() {
			it( title="url/form values set by code are visible inside runAsync", body=function() {
				url.ldev3833u = "u";
				form.ldev3833f = "f";
				var r = runAsync( () => [ url.ldev3833u ?: "", form.ldev3833f ?: "" ] ).get();
				expect( r[ 1 ] ).toBe( "u", "url inside runAsync" );
				expect( r[ 2 ] ).toBe( "f", "form inside runAsync" );
			});
			it( title="query string values are still visible inside runAsync", body=function() {
				var qs = cgi.query_string;
				var r = runAsync( () => url.keyList() ).get();
				expect( listFindNoCase( r, "TSTAMP" ) ).toBeGT( 0, r );
			});
			it( title="then() also sees the url/form scopes", body=function() {
				url.ldev3833u = "u2";
				form.ldev3833f = "f2";
				var r = runAsync( () => 1 ).then( () => [ url.ldev3833u ?: "", form.ldev3833f ?: "" ] ).get();
				expect( r[ 1 ] ).toBe( "u2", "url inside then()" );
				expect( r[ 2 ] ).toBe( "f2", "form inside then()" );
			});
			it( title="application scope and variables are available inside runAsync", body=function() {
				variables.ldev3833v = "v";
				var name = getApplicationMetadata().name;
				var r = runAsync( () => [ getApplicationMetadata().name, variables.ldev3833v ?: "" ] ).get();
				expect( r[ 1 ] ).toBe( name );
				expect( r[ 2 ] ).toBe( "v" );
			});
		});
	}
}
