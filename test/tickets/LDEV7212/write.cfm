<cfscript>
	param name="url.log";
	writeLog( text="one", log=url.log, type="error" );
	writeLog( text="two", log=url.log, type="error" );
	// the resource appender is asynchronous
	sleep( 1500 );
</cfscript>
