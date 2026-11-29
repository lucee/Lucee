<cfscript>
	setting requesttimeout="1000";	
	// LDEV-7033 / LDEV-7032: no longer call update.lucee.org or extension.lucee.org after a build

	systemOutput("Update Downloads Page", true);
	http url="https://download.lucee.org/?type=snapshots&reset=force" method="GET" timeout=250 result="downloadUpdate";
	
	systemOutput("Server response status code: " & downloadUpdate.statusCode, true);
</cfscript>
