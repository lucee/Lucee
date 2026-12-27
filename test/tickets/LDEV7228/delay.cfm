<cfsetting showdebugoutput="false" enablecfoutputonly="true"><cfscript>
	param name="url.id" default="";
	param name="url.delay" default="0";
	id = reReplace( url.id, "[^A-Za-z0-9-]", "", "all" );
	if ( len( id ) ) {
		counter = getTempDirectory() & "ldev7228-" & id & ".cnt";
		lock name="ldev7228-#id#" timeout="10" {
			count = fileExists( counter ) ? val( fileRead( counter ) ) : 0;
			fileWrite( counter, count + 1 );
		}
	}
	if ( val( url.delay ) > 0 ) sleep( val( url.delay ) );
</cfscript><cfcontent type="text/plain; charset=utf-8" reset="true"><cfoutput>fictional job finished</cfoutput>
