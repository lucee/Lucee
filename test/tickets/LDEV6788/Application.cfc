component {
	this.name = "ldev-6788-" & hash( getCurrentTemplatePath() );
	this.sessionManagement = true;
	this.sessionType = "application";
	this.sessionTimeout = createTimeSpan( 0, 0, 30, 0 );
	this.setClientCookies = true;

	variables.h2 = server.getDatasource( "h2", server._getTempDir( "LDEV6788" ) );
	variables.h2.storage = true;
	this.datasources[ "ldev6788" ] = variables.h2;
	this.datasource = "ldev6788";
	this.sessionStorage = "ldev6788";
	this.clientManagement = true;
	this.clientStorage = "ldev6788";
}
