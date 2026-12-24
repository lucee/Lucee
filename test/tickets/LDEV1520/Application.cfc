component {
	this.name = "LDEV1520-" & hash( getCurrentTemplatePath() );
	if ( structKeyExists( url, "serverTiming" ) ) this.monitoring.debuggingServerTiming = url.serverTiming;
	if ( structKeyExists( url, "database" ) ) this.monitoring.debuggingDatabase = url.database;
}
