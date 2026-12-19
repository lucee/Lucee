<cfscript>
	function tight() loopInterruptInterval=1 {
		x = 1;
	}
	function plain() {
		loop from=1 to=1000000 index="local.i" { request.ldev7152_interval_function_plain++; hash( request.ldev7152_payload, "SHA-512" ); }
	}
	plain();
</cfscript>
