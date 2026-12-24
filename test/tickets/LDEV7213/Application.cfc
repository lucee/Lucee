component {
	this.name = "ldev7213";
	this.logs = {
		"ldev7213-json": {
			"appender": "resource",
			"appenderArguments": { "path": getTempDirectory() & "ldev7213/json.log" },
			"layout": "json",
			"layoutArguments": { "compact": "yes" },
			"level": "info"
		}
	};
}
