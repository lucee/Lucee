<cfwhile condition="true" loopInterruptInterval="1">
	<cfscript>
		request.ldev7152_interval_cfwhile++;
		hash( request.ldev7152_payload, "SHA-512" );
	</cfscript>
</cfwhile>
