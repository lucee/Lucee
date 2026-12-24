component {
	param name="url.props" default="";
	this.name = hash( getCurrentTemplatePath() ) & "-xml-" & url.props;
	logDir = getTempDirectory() & listLast( getDirectoryFromPath( getCurrentTemplatePath() ), "\/" ) & "/";
	layoutArgs = len( url.props ) ? { "properties": url.props } : {};
	this.logs = {
		"xmllayout": {
			"appender": "resource",
			"appenderArguments": { "path": logDir & ( len( url.props ) ? url.props : "missing" ) & ".log" },
			"layout": "xml",
			"layoutArguments": layoutArgs,
			"level": "info"
		}
	};
}
