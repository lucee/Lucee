<cfset q = queryNew( "a", "varchar", [ [ "x" ] ] )>
<cfset v = "x">
<cftry>
	<cfquery name="r" dbtype="query">select * from q where a='#v#'</cfquery>
	<cfoutput>allowed</cfoutput>
	<cfcatch><cfoutput>#findNoCase( "Variables are not allowed", cfcatch.message ) ? "blocked" : cfcatch.message#</cfoutput></cfcatch>
</cftry>