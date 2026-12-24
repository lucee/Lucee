component {
	this.name = "LDEV1673-" & hash( getCurrentTemplatePath() );
	this.monitoring.debuggingTemplate = true;
	this.monitoring.debuggingDatabase = true;
	this.monitoring.debuggingQueryUsage = structKeyExists( url, "queryUsage" ) && url.queryUsage;
}
