component extends="org.lucee.cfml.test.LuceeTestCase" labels="LDEV4680" {
	function run( testResults, testBox ) {
		describe( "Testcase for LDEV-4680", function() {
			it( title="QoQ GROUP BY a column alias", body=function() {
				var users = usersQuery();
				var u1 = queryExecute( "select firstname name from users group by name", {}, { dbtype: "query" } );
				expect( u1.recordcount ).toBe( 2 );
				expect( listSort( valueList( u1.name ), "textnocase" ) ).toBe( "Han,James" );
			});

			it( title="QoQ GROUP BY the column name", body=function() {
				var users = usersQuery();
				var u2 = queryExecute( "select firstname name from users group by firstname", {}, { dbtype: "query" } );
				expect( u2.recordcount ).toBe( 2 );
			});

			it( title="QoQ GROUP BY a column alias with an aggregate", body=function() {
				var users = usersQuery();
				var u3 = queryExecute( "select firstname name, count(id) cnt from users group by name", {}, { dbtype: "query" } );
				expect( u3.recordcount ).toBe( 2 );
				expect( listSort( valueList( u3.cnt ), "numeric" ) ).toBe( "1,2" );
			});

			it( title="QoQ GROUP BY alias AS", body=function() {
				var users = usersQuery();
				var u4 = queryExecute( "select firstname AS name from users group by name", {}, { dbtype: "query" } );
				expect( u4.recordcount ).toBe( 2 );
			});
		});
	}

	private query function usersQuery() {
		return queryNew( "id, firstname", "integer, varchar", [
			{ "id": 1, "firstname": "Han" },
			{ "id": 2, "firstname": "Han" },
			{ "id": 3, "firstname": "James" }
		] );
	}
}
