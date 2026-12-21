<cfscript>
	echo( serializeJSON( {
		"form": form.u ?: "",
		"url": url.u ?: "",
		"formKeyInUrl": url.f ?: "",
		"urlKeyInForm": form.q ?: ""
	} ) );
</cfscript>
