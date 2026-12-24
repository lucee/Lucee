<cffunction name="tight" loopInterruptInterval="1">
	<cfscript>
		loop from=1 to=1000000 index="local.i" { request.ldev7158_interval_cffunction++; hash( request.ldev7158_payload, "SHA-512" ); }
	</cfscript>
</cffunction>
<cfset tight()>
