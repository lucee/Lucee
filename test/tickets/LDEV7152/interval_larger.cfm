<cfscript>
	// a value above the server interval does not weaken it, the loop is polled every 1024 iterations
	processingdirective loopInterruptInterval=65536 {
		loop from=1 to=1000000 index="local.i" { request.ldev7152_interval_larger++; hash( request.ldev7152_payload, "SHA-512" ); }
	}
</cfscript>
