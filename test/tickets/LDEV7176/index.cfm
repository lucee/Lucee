<cfscript>
	javaSettings = getApplicationSettings().javaSettings;
	echo( serializeJSON( {
		"loadCFMLClassPath": javaSettings.loadCFMLClassPath,
		"reloadOnChange": javaSettings.reloadOnChange,
		"watchInterval": javaSettings.watchInterval,
		"loadPaths": javaSettings.loadPaths ?: "missing",
		"folder": getDirectoryFromPath( getCurrentTemplatePath() )
	} ) );
</cfscript>
