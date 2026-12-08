component extends="org.lucee.cfml.test.LuceeTestCase" labels="locale" {

	function afterAll() {
		setLocale( "en_us" );
	}

	function run( testResults, testBox ) {
		describe( "Locale in Java toString() format (value used by the admin Regional locale list)", function() {

			var cases = [
				{ id: "sr_BA_##Latn", language: "sr", country: "BA" },
				{ id: "ja_JP_JP_##u-ca-japanese", language: "ja", country: "JP" },
				{ id: "th_TH_TH_##u-nu-thai", language: "th", country: "TH" }
			];

			loop array=cases item="local.c" {
				it( title="setLocale( '#c.id#' ) is applied", data=c, body=function( data ) {
					var dt = createDateTime( 2024, 3, 15, 10, 30, 0 );

					setLocale( "en_us" );
					var english = lsDateTimeFormat( dt, "full" );

					setLocale( data.id );
					var info = getLocaleInfo();
					expect( info.language ).toBe( data.language );
					expect( info.country ).toBe( data.country );
					expect( lsDateTimeFormat( dt, "full" ) ).notToBe( english );
				});
			}

			it( "sr_BA_##Latn keeps the Latin script", function() {
				setLocale( "sr_BA_##Latn" );
				var formatted = lsDateTimeFormat( createDateTime( 2024, 3, 15, 10, 30, 0 ), "full" );
				expect( reFind( "[" & chr( 1024 ) & "-" & chr( 1279 ) & "]", formatted ) ).toBe( 0, formatted );
			});
		});
	}
}
