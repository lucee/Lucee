<cfscript>
	param name="url.action" default="info";
	param name="url.marker" default="";

	result = {};
	where = { id: session.cfid, app: application.applicationName };

	switch ( url.action ) {
		// changes the session, it gets stored at the end of the request
		case "set":
			session.marker = url.marker;
			break;
		// the unique index created by older versions
		case "legacyIndex":
			queryExecute( "DROP INDEX ix_cf_session_data" );
			queryExecute( "CREATE UNIQUE INDEX ix_cf_session_data ON cf_session_data (cfid, name, expires)" );
			break;
		case "duplicate":
			row = queryExecute( "SELECT expires, data FROM cf_session_data WHERE cfid = :id AND name = :app", where );
			try {
				queryExecute(
					"INSERT INTO cf_session_data (expires, data, cfid, name) VALUES (:expires, :data, :id, :app)",
					{ expires: row.expires[ 1 ] + 60000, data: row.data[ 1 ], id: where.id, app: where.app }
				);
				result.inserted = true;
			}
			catch ( database e ) {
				result.inserted = false;
			}
			break;
		case "deleteRows":
			queryExecute( "DELETE FROM cf_session_data WHERE cfid = :id AND name = :app", where );
			break;
	}

	rows = queryExecute( "SELECT data FROM cf_session_data WHERE cfid = :id AND name = :app", where );
	result.rows = rows.recordCount;
	// the data column holds the base64 encoded, serialized session
	result.stored = rows.recordCount ? toString( toBinary( rows.data[ 1 ] ), "iso-8859-1" ) : "";
	result.stored = reMatch( "marker-[0-9a-z]+-end", result.stored );

	content type="application/json";
	writeOutput( serializeJSON( result ) );
</cfscript>
