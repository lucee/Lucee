component {
	this.name = "ldev7212";
	logDir = getTempDirectory() & "ldev7212/";
	this.logs = {
		"ldev7212-xml": {
			"appender": "resource",
			"appenderArguments": { "path": logDir & "xml.log" },
			"layout": "xml",
			"layoutArguments": { "properties": "no" },
			"level": "info"
		},
		"ldev7212-xml-location": {
			"appender": "resource",
			"appenderArguments": { "path": logDir & "xml-location.log" },
			"layout": "xml",
			"layoutArguments": { "properties": "no", "locationinfo": "yes" },
			"level": "info"
		}
	};
}
