<cfscript>
	loop from=1 to=1000000 index="local.i" loopInterruptInterval=1 { request.ldev7152_interval_loop++; hash( request.ldev7152_payload, "SHA-512" ); }
</cfscript>
