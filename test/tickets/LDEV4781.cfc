component extends="org.lucee.cfml.test.LuceeTestCase" labels="xml" {

	variables.NS_A = "http://example.com/a";
	variables.NS_B = "http://example.com/b";
	variables.XHTML = "http://www.w3.org/1999/xhtml";

	function run( testResults , testBox ) {
		describe( title="Test suite for LDEV-4781", body=function() {

			describe( title="valid XML: lenient=true gives the same document as the strict parse", body=function() {

				it( title="xmlSearch without namespace (cfxml lenient=true)", body = function( currentSpec ) {
					```
					<cfxml variable="local.doc" lenient=true>
						<office>
							<employee>
								<emp_name>lucee_dev</emp_name>
								<emp_no>121</emp_no>
							</employee>
						</office>
					</cfxml>
					```
					var found = xmlSearch( doc, "/office/employee" );
					expect( found ).toHaveLength( 1 );
					expect( found[ 1 ].emp_name.xmlText ).toBe( "lucee_dev" );
					// no namespace is made up for unprefixed elements
					expect( doc.xmlRoot.xmlNsURI ).toBe( "" );
				});

				it( title="xmlSearch with prefixes after xmlParse lenient=true", body = function( currentSpec ) {
					var str = '<r:root xmlns:r="#NS_A#" xmlns:x="#NS_B#"><x:item id="1">one</x:item><x:item id="2">two</x:item><r:other>o</r:other></r:root>';
					var doc = xmlParse( xmlString=str, lenient=true );
					expect( doc.xmlRoot.xmlName ).toBe( "r:root" );
					expect( doc.xmlRoot.xmlNsPrefix ).toBe( "r" );
					expect( doc.xmlRoot.xmlNsURI ).toBe( NS_A );
					expect( xmlSearch( doc, "/r:root/x:item" ) ).toHaveLength( 2 );
					expect( xmlSearch( doc, "//*[local-name()='item']" ) ).toHaveLength( 2 );
					expect( xmlSearch( doc, "/*[namespace-uri()='#NS_A#']/*[namespace-uri()='#NS_B#' and @id='2']" )[ 1 ].xmlText ).toBe( "two" );
				});

				it( title="the examples of the ticket, with and without prefix, with unicode attributes", body = function( currentSpec ) {
					var doc = xmlParse( xmlString="<test:Response xmlns:test='https://test.com' name='#chr( 252 )##chr( 8364 )#'> <test:Success> <test:user>testUser</test:user> </test:Success> </test:Response>", lenient=true );
					expect( xmlSearch( doc, "test:Response/test:Success/test:user" ) ).toHaveLength( 1 );
					expect( doc.xmlRoot.xmlAttributes.name ).toBe( chr( 252 ) & chr( 8364 ) );

					doc = xmlParse( xmlString="<Response> <Success> <user>testUser</user> </Success> </Response>", lenient=true );
					expect( xmlSearch( doc, "Response/Success/user" ) ).toHaveLength( 1 );
				});

				it( title="default namespace is kept and not replaced by the XHTML namespace", body = function( currentSpec ) {
					var str = '<root xmlns="#NS_A#"><child>c</child></root>';
					var doc = xmlParse( xmlString=str, lenient=true );
					expect( doc.xmlRoot.xmlNsURI ).toBe( NS_A );
					expect( doc.xmlRoot.xmlChildren[ 1 ].xmlNsURI ).toBe( NS_A );
					expect( xmlSearch( doc, "/*[local-name()='root' and namespace-uri()='#NS_A#']/*[local-name()='child']" ) ).toHaveLength( 1 );
				});

				it( title="valid XHTML keeps its own namespace", body = function( currentSpec ) {
					var str = '<html xmlns="#XHTML#"><body><p>x<br/>y</p></body></html>';
					var doc = xmlParse( xmlString=str, lenient=true );
					expect( doc.xmlRoot.xmlNsURI ).toBe( XHTML );
					expect( xmlSearch( doc, "//*[local-name()='p' and namespace-uri()='#XHTML#']" ) ).toHaveLength( 1 );
				});

				it( title="same result as lenient=false", body = function( currentSpec ) {
					var str = '<a:r xmlns:a="#NS_A#" k="v"><a:c>t</a:c><!-- c --><![CDATA[<d>]]></a:r>';
					expect( toString( xmlParse( xmlString=str, lenient=true ) ) ).toBe( toString( xmlParse( xmlString=str, lenient=false ) ) );
				});
			});

			describe( title="malformed XML is recovered and namespaces stay intact", body=function() {

				it( title="unescaped ampersand", body = function( currentSpec ) {
					var doc = xmlParse( xmlString='<img src="/lucee/graph.cfm?img=qq.png&type=png"/>', lenient=true );
					expect( doc.xmlRoot.xmlAttributes.src ).toBe( "/lucee/graph.cfm?img=qq.png&type=png" );

					doc = xmlParse( xmlString='<a>Tom & Jerry &amp; AT&T R&D;</a>', lenient=true );
					expect( doc.xmlRoot.xmlText ).toBe( "Tom & Jerry & AT&T R&D;" );
				});

				it( title="unclosed tags", body = function( currentSpec ) {
					var doc = xmlParse( xmlString='<root><a>one<b>two</root>', lenient=true );
					expect( doc.xmlRoot.xmlName ).toBe( "root" );
					expect( xmlSearch( doc, "/root/a/b" ) ).toHaveLength( 1 );

					doc = xmlParse( xmlString='<root><a>one</a><b>two', lenient=true );
					expect( xmlSearch( doc, "/root/b" )[ 1 ].xmlText ).toBe( "two" );
				});

				it( title="mismatched and stray end tags", body = function( currentSpec ) {
					var doc = xmlParse( xmlString='<root><a><b>x</a></b></x></root>', lenient=true );
					expect( xmlSearch( doc, "/root/a/b" ) ).toHaveLength( 1 );

					doc = xmlParse( xmlString='<root><Item>x</item></root>', lenient=true );
					expect( xmlSearch( doc, "/root/Item" ) ).toHaveLength( 1 );
				});

				it( title="missing root element", body = function( currentSpec ) {
					var doc = xmlParse( xmlString='<a>1</a><a>2</a>', lenient=true );
					expect( xmlSearch( doc, "/root/a" ) ).toHaveLength( 2 );

					doc = xmlParse( xmlString='1 < 2', lenient=true );
					expect( doc.xmlRoot.xmlName ).toBe( "root" );
					expect( doc.xmlRoot.xmlText ).toBe( "1 < 2" );
				});

				it( title="HTML entities and numeric references", body = function( currentSpec ) {
					var doc = xmlParse( xmlString='<a>x&nbsp;y &copy; &##x41;&##66; &unknown; &##0;z</a>', lenient=true );
					expect( doc.xmlRoot.xmlText ).toBe( "x#chr( 160 )#y #chr( 169 )# AB &unknown; z" );
				});

				it( title="BOM and garbage in front of the prolog", body = function( currentSpec ) {
					var doc = xmlParse( xmlString=chr( 65279 ) & '<?xml version="1.0"?><root><a>1</a></root>', lenient=true );
					expect( xmlSearch( doc, "/root/a" ) ).toHaveLength( 1 );

					doc = xmlParse( xmlString='garbage' & chr( 10 ) & '<?xml version="1.0" encoding="UTF-8"?><root><a>1</a></root>', lenient=true );
					expect( doc.xmlRoot.xmlName ).toBe( "root" );
					expect( xmlSearch( doc, "/root/a" ) ).toHaveLength( 1 );
				});

				it( title="attributes without quotes or value, duplicates", body = function( currentSpec ) {
					var doc = xmlParse( xmlString='<a x=1 y=''2'' disabled z="1" z="2"/>', lenient=true );
					var at = doc.xmlRoot.xmlAttributes;
					expect( at.x ).toBe( "1" );
					expect( at.y ).toBe( "2" );
					expect( at.disabled ).toBe( "disabled" );
					expect( at.z ).toBe( "1" );
				});

				it( title="declared namespaces are kept in malformed documents", body = function( currentSpec ) {
					var str = '<r:root xmlns:r="#NS_A#" xmlns:x="#NS_B#"><x:item id="1">Tom & Jerry<x:item id="2">two</r:root>';
					var doc = xmlParse( xmlString=str, lenient=true );
					expect( doc.xmlRoot.xmlNsURI ).toBe( NS_A );
					expect( xmlSearch( doc, "//x:item" ) ).toHaveLength( 2 );
					expect( xmlSearch( doc, "/r:root/x:item[@id='1']" )[ 1 ].xmlText ).toBe( "Tom & Jerry" );
				});

				it( title="undeclared prefix is bound to a made up namespace", body = function( currentSpec ) {
					var doc = xmlParse( xmlString='<root><x:item>1</x:item></root>', lenient=true );
					expect( xmlSearch( doc, "/root/*[local-name()='item']" ) ).toHaveLength( 1 );
					expect( doc.xmlRoot.xmlChildren[ 1 ].xmlNsPrefix ).toBe( "x" );
				});

				it( title="cfxml lenient=true with a namespace and an unescaped ampersand", body = function( currentSpec ) {
					xml variable="local.doc" lenient=true {
						echo( '<r:root xmlns:r="#NS_A#"><r:item>a & b</r:item></r:root>' );
					}
					var found = xmlSearch( doc, "/r:root/r:item" );
					expect( found ).toHaveLength( 1 );
					expect( found[ 1 ].xmlText ).toBe( "a & b" );
				});

				it( title="lenient=false still throws", body = function( currentSpec ) {
					expect( function() {
						xmlParse( xmlString='<a>Tom & Jerry</a>', lenient=false );
					}).toThrow();
					expect( function() {
						xmlParse( xmlString='<root><a></root>', lenient=false );
					}).toThrow();
				});
			});

			describe( title="HTML input", body=function() {

				it( title="a HTML document is still parsed with lenient=true", body = function( currentSpec ) {
					var str = '<!DOCTYPE html><html><head><title>t</title><meta charset="utf-8"></head><body><p>one<br>two<p>three<img src="a.png"></body></html>';
					var doc = xmlParse( xmlString=str, lenient=true );
					expect( xmlSearch( doc, "//*[local-name()='p']" ) ).toHaveLength( 2 );
					expect( xmlSearch( doc, "//*[local-name()='title']" )[ 1 ].xmlText ).toBe( "t" );
				});

				it( title="a HTML fragment with void elements", body = function( currentSpec ) {
					var doc = xmlParse( xmlString='<div>a<br>b<hr>c<input type="text" disabled></div>', lenient=true );
					expect( xmlSearch( doc, "/div/br" ) ).toHaveLength( 1 );
					expect( xmlSearch( doc, "/div/hr" ) ).toHaveLength( 1 );
					expect( xmlSearch( doc, "/div/input/@type" )[ 1 ].xmlValue ).toBe( "text" );
				});

				it( title="htmlParse is not changed", body = function( currentSpec ) {
					var doc = htmlParse( '<html><body><p>x<br>y</body></html>' );
					expect( xmlSearch( doc, "//*[local-name()='p']" ) ).toHaveLength( 1 );
				});
			});
		});
	}

}
