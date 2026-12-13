<cfscript>
	// the attribute only applies to the loop it is set on, the inner loop keeps the default interval
	loop times=1000000 loopInterruptInterval=1 {
		loop from=1 to=1000000 index="local.i" { request.ldev7152_interval_loop_inner++; hash( request.ldev7152_payload, "SHA-512" ); }
	}
</cfscript>
