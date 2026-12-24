<cfscript>
	// same as interval.cfm, without the processingdirective
	loop from=1 to=1000000 index="local.i" { request.ldev7158_interval_default++; hash( request.ldev7158_payload, "SHA-512" ); }
</cfscript>
