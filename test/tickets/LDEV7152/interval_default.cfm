<cfscript>
	// same as interval.cfm, without the processingdirective
	loop from=1 to=1000000 index="local.i" { request.ldev7152_interval_default++; hash( request.ldev7152_payload, "SHA-512" ); }
</cfscript>
