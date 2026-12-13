<cffunction name="tight" loopInterruptInterval="1">
	<cfscript>
		loop from=1 to=1000000 index="local.i" { request.ldev7152_interval_cffunction++; hash( request.ldev7152_payload, "SHA-512" ); }
	</cfscript>
</cffunction>
<cfset tight()>
