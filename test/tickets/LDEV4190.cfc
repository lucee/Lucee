component extends="org.lucee.cfml.test.LuceeTestCase" labels="query" {

	function run( testResults, testBox ) {
		describe( "LDEV-4190 / LDEV-4191 query.getColumnList() without argument", function() {

			it( "query.getColumnList() returns the column names as an array (ACF)", function() {
				var q = queryNew( "ID,name,age" );
				var cols = q.getColumnList();
				expect( isArray( cols ) ).toBeTrue();
				expect( arrayLen( cols ) ).toBe( 3 );
				expect( arrayToList( cols ) ).toBe( "ID,name,age" );
			});

			it( "query.getColumnList() of a query from queryExecute (QoQ)", function() {
				var src = queryNew( "ID,name", "integer,varchar", [ [ 1, "a" ] ] );
				var q = queryExecute( "SELECT name, ID FROM src", {}, { dbtype="query" } );
				expect( arrayToList( q.getColumnList() ) ).toBe( "name,ID" );
			});

			it( "query.getColumnList( true/false ) still returns a string list", function() {
				var q = queryNew( "ID,name,age" );
				expect( q.getColumnList( true ) ).toBe( "ID,NAME,AGE" );
				expect( q.getColumnList( false ) ).toBe( "ID,name,age" );
			});

			it( "query.columnList, query.columnList() and queryColumnList() unchanged", function() {
				var q = queryNew( "ID,name,age" );
				expect( isSimpleValue( q.columnList ) ).toBeTrue();
				expect( listLen( q.columnList() ) ).toBe( 3 );
				expect( listLen( queryColumnList( q ) ) ).toBe( 3 );
			});
		});
	}

}
