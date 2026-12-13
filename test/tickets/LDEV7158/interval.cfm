<cfprocessingdirective loopInterruptInterval="1">
<cfscript>
	// every iteration costs a few ms, so only a small polling interval ends the loop promptly
	loop from=1 to=1000000 index="local.i" { request.ldev7158_interval++; hash( request.ldev7158_payload, "SHA-512" ); }
</cfscript>
