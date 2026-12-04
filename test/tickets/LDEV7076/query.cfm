<cfscript>
	setting showdebugoutput=false;

	queryExecute( "DROP TABLE ldev7076 IF EXISTS" );
	queryExecute( "CREATE TABLE ldev7076 ( id INTEGER, code VARCHAR(50) )" );
	queryExecute( "INSERT INTO ldev7076 ( id, code ) VALUES ( 1, 'one' )" );
	queryExecute( "INSERT INTO ldev7076 ( id, code ) VALUES ( 2, 'two' )" );

	named = "SELECT id FROM ldev7076 WHERE code = :code ORDER BY id";
	positional = "SELECT id FROM ldev7076 WHERE code = ? ORDER BY id";
	scp = ( url.scope ?: "url" ) == "form" ? form : url;

	result = {};
	try {
		switch ( url.mode ) {
			case "named":
				q = queryExecute( named, { code: scp.code } );
				break;
			case "positional":
				q = queryExecute( positional, [ scp.code ] );
				break;
			case "duplicate":
				q = queryExecute( named, { code: duplicate( scp.code ) } );
				break;
			case "explicit":
				q = queryExecute( named, { code: { value: scp.code, cfsqltype: "varchar" } } );
				break;
			case "codeBuilt":
				q = queryExecute( named, { code: { value: "two", cfsqltype: "varchar" } } );
				break;
			case "codeBuiltPositional":
				q = queryExecute( positional, [ { value: "two", cfsqltype: "varchar" } ] );
				break;
			case "codeBuiltList":
				q = queryExecute( "SELECT id FROM ldev7076 WHERE code IN ( :code ) ORDER BY id", { code: { value: "one,two", list: true } } );
				break;
		}
		result.ids = valueList( q.id );
	}
	catch ( any e ) {
		result.error = e.message;
	}
	echo( serializeJSON( result ) );
</cfscript>
