<cfscript>
	function tight() loopInterruptInterval=1 {
		loop from=1 to=1000000 index="local.i" { request.ldev7158_interval_function++; hash( request.ldev7158_payload, "SHA-512" ); }
	}
	tight();
</cfscript>
