component extends="org.lucee.cfml.test.LuceeTestCase" labels="string" {

	function beforeAll(){
		variables.uri = createURI( "LDEV6114" );
	}

	function run( testResults, testBox ){
		describe( "LDEV-6114 multi-byte unicode chars break cfhtmlhead insertion", function(){

			it( title="cfhtmlhead inserts correctly with İ (U+0130) in title", body=function( currentSpec ){
				local.result = _InternalRequest(
					template: "#uri#/htmlhead-multibyte-title.cfm"
				);
				local.content = trim( result.filecontent );
				expect( content ).toInclude( "<meta name='test' /></head>" );
				expect( content ).notToInclude( "<<meta" );
			});

			it( title="cfhtmlbody inserts correctly with İ (U+0130) in title", body=function( currentSpec ){
				local.result = _InternalRequest(
					template: "#uri#/htmlbody-multibyte-title.cfm"
				);
				local.content = trim( result.filecontent );
				expect( content ).toInclude( "<script src='test.js'></script></body>" );
				expect( content ).notToInclude( "<<script" );
			});

		});

		describe( "LDEV-6114 multi-byte unicode chars break string functions", function(){

			it( title="findNoCase returns correct position with İ (U+0130) before needle", body=function( currentSpec ){
				var str = "İİİ</head>";
				expect( findNoCase( "</head>", str ) ).toBe( 4 );
			});

			it( title="findNoCase with start returns correct position with İ (U+0130) before needle", body=function( currentSpec ){
				var str = "İİİ</head>xx</head>";
				expect( findNoCase( "</head>", str, 1 ) ).toBe( 4 );
				expect( findNoCase( "</head>", str, 5 ) ).toBe( 13 );
				expect( findNoCase( "</HEAD>", str, 14 ) ).toBe( 0 );
			});

			it( title="findNoCase with İ (U+0130) in the needle", body=function( currentSpec ){
				var str = "abİc";
				expect( findNoCase( "İc", str ) ).toBe( 3 );
				expect( findNoCase( "İC", str, 2 ) ).toBe( 3 );
			});

			it( title="findNoCase without multi-byte characters is unchanged", body=function( currentSpec ){
				expect( findNoCase( "B", "abcabc" ) ).toBe( 2 );
				expect( findNoCase( "B", "abcabc", 3 ) ).toBe( 5 );
				expect( findNoCase( "", "abc", 2 ) ).toBe( 2 );
				expect( findNoCase( "x", "abc" ) ).toBe( 0 );
			});

			it( title="replaceNoCase works with İ (U+0130) in string", body=function( currentSpec ){
				var str = "İİİ</head>";
				expect( replaceNoCase( str, "</head>", "REPLACED" ) ).toBe( "İİİREPLACED" );
			});

		});
	}

	private string function createURI( string calledName ){
		var baseURI = "/test/#listLast( getDirectoryFromPath( getCurrenttemplatepath() ), "\/" )#/";
		return baseURI & "" & calledName;
	}

}
