<cfscript>
	q = queryNew( "id", "integer", [ [ 1 ], [ 2 ] ] );
	loop from=1 to=( url.queries ?: 2 ) index="i" {
		queryExecute( "select * from q where id >= :id", { id: 1 }, { dbtype: "query" } );
	}
	if ( structKeyExists( url, "flush" ) ) flush;
	echo( "done" );
</cfscript>
