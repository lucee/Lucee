<cfscript>
	// fieldnames is form bookkeeping, not a submitted field
	if ( structKeyExists( form, "foo" ) ) writeOutput( "form.foo=" & form.foo & chr( 10 ) );
	if ( structKeyExists( url, "foo" ) ) writeOutput( "url.foo=" & url.foo & chr( 10 ) );
</cfscript>
