component extends="org.lucee.cfml.test.LuceeTestCase" {

	function run( testResults, testBox ) {
		describe( "LDEV-7104 Caster.toDoubleValue skips parseDouble when no digit has been read", function() {

			it( title="valid numbers still parse, including scientific notation", body=function() {
				expect( toDouble( "1e5" ) ).toBe( 100000 );
				expect( toDouble( "1E5" ) ).toBe( 100000 );
				expect( toDouble( "1e-5" ) ).toBe( 1e-5 );
				expect( toDouble( "1E+5" ) ).toBe( 100000 );
				expect( toDouble( ".5e2" ) ).toBe( 50 );
				expect( toDouble( "1.e5" ) ).toBe( 100000 );
				expect( toDouble( "+1e5" ) ).toBe( 100000 );
				expect( toDouble( "-1e2" ) ).toBe( -100 );
				expect( toDouble( "0e0" ) ).toBe( 0 );
				expect( toDouble( "00e1" ) ).toBe( 0 );
				expect( toDouble( "+.5e2" ) ).toBe( 50 );
				expect( toDouble( ".5" ) ).toBe( 0.5 );
				expect( toDouble( "+1" ) ).toBe( 1 );
				expect( toDouble( "-1" ) ).toBe( -1 );
				expect( toDouble( "  1e5  " ) ).toBe( 100000 );
			});

			it( title="strings with e/E but no leading digit fall back without becoming a number", body=function() {
				var missing = -999;
				expect( toDoubleDefault( "each", missing ) ).toBe( missing );
				expect( toDoubleDefault( "every", missing ) ).toBe( missing );
				expect( toDoubleDefault( "e", missing ) ).toBe( missing );
				expect( toDoubleDefault( "e10", missing ) ).toBe( missing );
				expect( toDoubleDefault( "E10", missing ) ).toBe( missing );
				expect( toDoubleDefault( "+e5", missing ) ).toBe( missing );
				expect( toDoubleDefault( "-e5", missing ) ).toBe( missing );
				expect( toDoubleDefault( ".e5", missing ) ).toBe( missing );
				expect( toDoubleDefault( "  each", missing ) ).toBe( missing );
				// digits were read, but the exponent is incomplete, so this still falls back
				expect( toDoubleDefault( "1e", missing ) ).toBe( missing );

				expect( function() { toDouble( "each" ); } ).toThrow();
				expect( function() { toDouble( "e10" ); } ).toThrow();
				expect( function() { lucee.runtime.op.Caster::toIntValue( "each" ); } ).toThrow();
				expect( lucee.runtime.op.Caster::toIntValue( "each", -999 ) ).toBe( -999 );
				expect( lucee.runtime.op.Caster::toIntValue( "1e5", -999 ) ).toBe( 100000 );
			});

			it( title="Infinity and NaN stay uncastable, boolean strings still convert", body=function() {
				var missing = -999;
				expect( toDoubleDefault( "Infinity", missing ) ).toBe( missing );
				expect( toDoubleDefault( "+Infinity", missing ) ).toBe( missing );
				expect( toDoubleDefault( "-Infinity", missing ) ).toBe( missing );
				expect( toDoubleDefault( "NaN", missing ) ).toBe( missing );
				expect( function() { toDouble( "Infinity" ); } ).toThrow();
				expect( function() { toDouble( "NaN" ); } ).toThrow();

				expect( toDouble( "true" ) ).toBe( 1 );
				expect( toDouble( "false" ) ).toBe( 0 );
				expect( toDouble( "yes" ) ).toBe( 1 );
				expect( toDouble( "no" ) ).toBe( 0 );
			});

			it( title="CFML isNumeric and arithmetic keep the same results", body=function() {
				expect( isNumeric( "1e5" ) ).toBeTrue();
				expect( isNumeric( ".5e2" ) ).toBeTrue();
				expect( isNumeric( "each" ) ).toBeFalse();
				expect( isNumeric( "every" ) ).toBeFalse();
				expect( isNumeric( "e10" ) ).toBeFalse();
				expect( isNumeric( "Infinity" ) ).toBeFalse();
				expect( isNumeric( "NaN" ) ).toBeFalse();
				expect( "1e5" * 1 ).toBe( 100000 );
				expect( function() { var n = "each" * 1; } ).toThrow();
			});

		});
	}

	// alsoFromDate=false, so the fallback is a thrown CasterException rather than a date parse
	private numeric function toDouble( required string value ) {
		return lucee.runtime.op.Caster::toDoubleValue( arguments.value, javacast( "boolean", false ) );
	}

	private numeric function toDoubleDefault( required string value, required numeric defaultValue ) {
		return lucee.runtime.op.Caster::toDoubleValue( arguments.value, javacast( "boolean", false ), javacast( "double", arguments.defaultValue ) );
	}

}
