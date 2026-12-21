component {
	this.name = "ldev3726_" & ( url.mode ?: "default" );
	this.sessionManagement = true;
	this.setClientCookies = true;
	if ( structKeyExists( url, "mode" ) && url.mode != "default" ) {
		this.sessionCookie = { timeout: url.mode };
	}
}
