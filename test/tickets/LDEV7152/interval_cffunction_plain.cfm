<cffunction name="tight" loopInterruptInterval="1">
	<cfset x = 1>
</cffunction>
<cffunction name="plain">
	<cfscript>
		loop from=1 to=1000000 index="local.i" { request.ldev7152_interval_cffunction_plain++; hash( request.ldev7152_payload, "SHA-512" ); }
	</cfscript>
</cffunction>
<cfset plain()>
