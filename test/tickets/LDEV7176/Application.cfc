component {
	this.name = "LDEV7176-" & hash( serializeJSON( url ) );
	this.javaSettings = {
		loadPaths: [ "./" ]
	};
	structAppend( this.javaSettings, url );
}
