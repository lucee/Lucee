<cfscript>
	try {
		createAISession( "ldev7178flake" );
		echo( "ok" );
	} catch ( any e ) {
		echo( "ERR: " & e.stacktrace );
	}
</cfscript>