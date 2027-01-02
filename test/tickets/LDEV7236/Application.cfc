component {

	// blocks every request that runs through this Application.cfc (LDEV-7236)
	function onRequestStart( required string targetPage ) {
		return false;
	}

}
