<cfscript>
	if ( structKeyExists( form, "foo" ) ) writeOutput( "form.foo=" & form.foo & chr( 10 ) );
	if ( structKeyExists( url, "foo" ) ) writeOutput( "url.foo=" & url.foo & chr( 10 ) );
	writeOutput( "formMaxParameters=" & getApplicationSettings().formMaxParameters & chr( 10 ) );
</cfscript>
