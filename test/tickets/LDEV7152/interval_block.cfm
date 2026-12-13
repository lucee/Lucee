<cfscript>
	processingdirective loopInterruptInterval=1 {
		loop from=1 to=1000000 index="local.i" { request.ldev7152_interval_block++; hash( request.ldev7152_payload, "SHA-512" ); }
	}
</cfscript>
