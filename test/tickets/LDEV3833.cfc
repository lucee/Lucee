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
			it( title="url values already present in the caller's url scope are still visible inside runAsync", body=function() {
				// the CLI test runner has no query string (no TSTAMP), so set a url value and check every caller url key is kept
				url.ldev3833qs = "qs";
				var callerKeys = url.keyArray();
				var r = runAsync( () => url.keyList() ).get();
				expect( listFindNoCase( r, "LDEV3833QS" ) ).toBeGT( 0, r );
				for ( var k in callerKeys ) {
					expect( listFindNoCase( r, k ) ).toBeGT( 0, "url key [#k#] missing inside runAsync: #r#" );
				}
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
