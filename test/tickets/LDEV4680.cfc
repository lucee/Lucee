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

			it( title="QoQ GROUP BY an alias of an expression", body=function() {
				var users = usersQuery();
				var u5 = queryExecute( "select upper(firstname) name, count(id) cnt from users group by name", {}, { dbtype: "query" } );
				expect( u5.recordcount ).toBe( 2 );
				expect( listSort( valueList( u5.name ), "textnocase" ) ).toBe( "HAN,JAMES" );
				expect( listSort( valueList( u5.cnt ), "numeric" ) ).toBe( "1,2" );
			});

			it( title="QoQ GROUP BY an alias of an expression with AS", body=function() {
				var users = usersQuery();
				var u6 = queryExecute( "select upper(firstname) AS name, count(id) cnt from users group by name", {}, { dbtype: "query" } );
				expect( u6.recordcount ).toBe( 2 );
				expect( listSort( valueList( u6.name ), "textnocase" ) ).toBe( "HAN,JAMES" );
			});

			it( title="QoQ GROUP BY an alias of an expression, different case", body=function() {
				var users = usersQuery();
				var u7 = queryExecute( "select upper(firstname) Name, count(id) cnt from users group by NAME", {}, { dbtype: "query" } );
				expect( u7.recordcount ).toBe( 2 );
			});

			it( title="QoQ GROUP BY an alias of a concatenation", body=function() {
				var users = usersQuery();
				var u8 = queryExecute( "select firstname || '-' || cast(id as varchar) label from users group by label", {}, { dbtype: "query" } );
				expect( u8.recordcount ).toBe( 3 );
			});

			it( title="QoQ GROUP BY an alias of an arithmetic expression", body=function() {
				var users = usersQuery();
				var u9 = queryExecute( "select id * 0 + 1 one, count(id) cnt from users group by one", {}, { dbtype: "query" } );
				expect( u9.recordcount ).toBe( 1 );
				expect( u9.cnt ).toBe( 3 );
			});

			it( title="QoQ GROUP BY an alias of an expression with HAVING and ORDER BY", body=function() {
				var users = usersQuery();
				var u10 = queryExecute( "select upper(firstname) name, count(id) cnt from users group by name having count(id) > 1 order by name", {}, { dbtype: "query" } );
				expect( u10.recordcount ).toBe( 1 );
				expect( u10.name ).toBe( "HAN" );
				var u11 = queryExecute( "select upper(firstname) name, count(id) cnt from users group by name order by name desc", {}, { dbtype: "query" } );
				expect( valueList( u11.name ) ).toBe( "JAMES,HAN" );
			});

			it( title="QoQ GROUP BY an alias of an aggregate still fails", body=function() {
				var users = usersQuery();
				expect( function() {
					queryExecute( "select count(id) cnt from users group by cnt", {}, { dbtype: "query" } );
				} ).toThrow();
			});

			it( title="QoQ GROUP BY an unknown column still fails", body=function() {
				var users = usersQuery();
				expect( function() {
					queryExecute( "select firstname from users group by doesnotexist", {}, { dbtype: "query" } );
				} ).toThrow();
				try {
					queryExecute( "select upper(firstname) name from users group by doesnotexist", {}, { dbtype: "query" } );
					fail( "expected an error" );
				}
				catch ( any e ) {
					expect( e.message ).toInclude( "doesnotexist" );
				}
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
