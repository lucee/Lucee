component extends="org.lucee.cfml.test.LuceeTestCase" {

	function run( testResults, testBox ) {
		describe( "LDEV-7175 write(int) on the page output writes the character, not its number", function() {

			it( "PrintWriter.print(char) inside cfsavecontent", function() {
				savecontent variable="local.out" {
					var pw = createObject( "java", "java.io.PrintWriter" ).init( getPageContext().getOut() );
					pw.print( javacast( "char", "A" ) );
					pw.print( "BC" );
				}
				expect( out ).toBe( "ABC" );
			});

			it( "write(int) inside cfsavecontent", function() {
				savecontent variable="local.out" {
					getPageContext().getOut().write( javacast( "int", 65 ) );
				}
				expect( out ).toBe( "A" );
			});

			var writers = [
				"lucee.runtime.writer.CFMLWriterImpl",
				"lucee.runtime.writer.CFMLWriterWS",
				"lucee.runtime.writer.CFMLWriterWSPref"
			];
			for ( var cls in writers ) {
				it( title="write(int) on #listLast( cls, '.' )#", data={ cls: cls }, body=function( data ) {
					var pc = getPageContext();
					var writer = createObject( "java", data.cls ).init(
						pc, pc.getHttpServletRequest(), pc.getHttpServletResponse(),
						javacast( "int", -1 ), false, false, false, false
					);
					writer.write( javacast( "int", 65 ) );
					writer.print( "BC" );
					expect( writer.getString() ).toBe( "ABC" );
				});
			}

			it( "DebugCFMLWriter: write(int) writes the character, print(int) the number", function() {
				var pc = getPageContext();
				var inner = createObject( "java", "lucee.runtime.writer.CFMLWriterImpl" ).init(
					pc, pc.getHttpServletRequest(), pc.getHttpServletResponse(),
					javacast( "int", -1 ), false, false, false, false
				);
				var writer = createObject( "java", "lucee.runtime.debug.DebugCFMLWriter" ).init( inner );
				writer.write( javacast( "int", 65 ) );
				writer.print( javacast( "int", 66 ) );
				writer.print( javacast( "char", "C" ) );
				expect( inner.getString() ).toBe( "A66C" );

				var fragments = writer.getFragments();
				expect( arrayLen( fragments ) ).toBeGT( 0, "no debug output fragments were logged" );
				var logged = "";
				for ( var fragment in fragments ) {
					logged &= fragment.getText();
				}
				expect( logged ).toBe( "A66C" );
			});
		});
	}

}
