<cfscript>
	// the loop is outside of the block, so it keeps the default interval
	loop from=1 to=1000000 index="local.i" { request.ldev7158_interval_block_outside++; hash( request.ldev7158_payload, "SHA-512" ); }
	processingdirective loopInterruptInterval=1 {
		x = 1;
	}
</cfscript>
