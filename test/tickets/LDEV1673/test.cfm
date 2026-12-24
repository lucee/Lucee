<cfscript>
	q = queryNew( "code,qnty", "varchar,integer" );
	queryAddRow( q );
	querySetCell( q, "code", "AAA" );
	querySetCell( q, "qnty", "1" );

	suffix = url.suffix ?: createUUID();

	// run twice so the second execution is served from the query cache
	loop from=1 to=2 index="i" {
		cfquery( dbtype="query", name="new_query", cachedwithin=createTimespan( 0, 1, 0, 0 ) ) {
			echo( "select *, '#suffix#' as tag from q" );
		}
	}
	loop from=1 to=2 index="i" {
		queryExecute( "select code, '#suffix#' as tag from q where qnty = :n", { n: { value: 1, type: "integer" } }, { dbtype: "query", cachedwithin: createTimespan( 0, 1, 0, 0 ) } );
	}
	// never cached
	queryExecute( "select qnty, '#suffix#' as tag from q", [], { dbtype: "query" } );

	admin action="getDebugData" returnVariable="debugData";
	rows = [];
	loop query=debugData.queries {
		arrayAppend( rows, { name: debugData.queries.name, cacheType: debugData.queries.cacheType ?: "", hasUsage: isStruct( debugData.queries.usage ?: "" ) } );
	}
	echo( serializeJSON( rows ) );
</cfscript>
