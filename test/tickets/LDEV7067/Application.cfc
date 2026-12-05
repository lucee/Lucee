component {
	this.name = "ldev-7067";

	function onRequestStart() {
		var root = getDirectoryFromPath( getCurrentTemplatePath() );
		// for "local" the skin is not a custom tag path, its tags are only found next to the calling template
		this.customTagPaths = url.call == "local" ? [ root & "shared" ] : [ root & "skins/" & url.skin, root & "shared" ];
	}
}
