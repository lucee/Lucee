component {
	param name="url.withQuery" default="false";
	this.name = "LDEV7108-" & ( url.withQuery ? "query" : "noquery" );
	this.security.variableUsage = "error";
	if ( url.withQuery ) this.query.psq = false;
}