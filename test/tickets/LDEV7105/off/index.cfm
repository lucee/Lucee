<cfscript>
	settings = getApplicationSettings();
	echo( serializeJSON( {
		"urlSetting": settings.sameURLFieldsAsArray,
		"formSetting": settings.sameFormFieldsAsArray,
		"urlIsArray": isArray( url.u ),
		"urlValue": url.u,
		"formIsArray": isArray( form.f ),
		"formValue": form.f
	} ) );
</cfscript>
