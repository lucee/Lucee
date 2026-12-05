<cfscript>
	param name="url.action" default="info";
	param name="url.marker" default="";
	param name="url.type" default="session";
	param name="url.target" default="";
	param name="url.offset" default="0";

	table = url.type == "client" ? "cf_client_data" : "cf_session_data";
	storageScope = url.type == "client" ? client : session;

	result = {};
	where = { id: session.cfid, app: application.applicationName };

	switch ( url.action ) {
		// changes the scope, it gets stored at the end of the request
		case "set":
			storageScope.marker = url.marker;
			break;
		// the unique index created by older versions
		case "legacyIndex":
			queryExecute( "DROP INDEX ix_#table#" );
			queryExecute( "CREATE UNIQUE INDEX ix_#table# ON #table# (cfid, name, expires)" );
			break;
		case "duplicate":
			row = queryExecute( "SELECT expires, data FROM #table# WHERE cfid = :id AND name = :app", where );
			try {
				queryExecute(
					"INSERT INTO #table# (expires, data, cfid, name) VALUES (:expires, :data, :id, :app)",
					{ expires: row.expires[ 1 ] + 60000, data: row.data[ 1 ], id: where.id, app: where.app }
				);
				result.inserted = true;
			}
			catch ( database e ) {
				result.inserted = false;
			}
			break;
		// adds the stored data as a row of a session that is not in memory, like after a restart
		case "copyTo":
			queryExecute(
				"INSERT INTO #table# (expires, data, cfid, name) SELECT CAST(expires AS BIGINT) + :offset, data, :target, name FROM #table# WHERE cfid = :id AND name = :app",
				{ offset: { value: url.offset, type: "bigint" }, target: url.target, id: where.id, app: where.app }
			);
			break;
	}

	rows = queryExecute( "SELECT data FROM #table# WHERE cfid = :id AND name = :app", where );
	result.marker = storageScope.marker ?: "";
	result.rows = rows.recordCount;
	// the data column holds the base64 encoded, serialized scope
	result.stored = rows.recordCount ? toString( toBinary( rows.data[ 1 ] ), "iso-8859-1" ) : "";
	result.stored = reMatch( "marker-[0-9a-z]+-end", result.stored );

	content type="application/json";
	writeOutput( serializeJSON( result ) );
</cfscript>
