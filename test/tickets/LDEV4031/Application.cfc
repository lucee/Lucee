component {
	this.name = "LDEV4031";
	param name="FORM.Scene" default="";

	public void function onRequest( required string targetPage ) {
		if (FORM.Scene == 1) {
			var whatever = expandPath('anotherDirectory');
		}
		else if (FORM.Scene == 2) {
			var whatever = expandPath('/anotherDirectory');
		}
		else if (FORM.Scene == 4) {
			// replace the whole this.mappings struct after expandPath
			var whatever = expandPath('/anotherDirectory');
			this.mappings = { 'module': moduleDir() };
			include arguments.targetPage;
			return;
		}
		else if (FORM.Scene == 5) {
			// application action="update" still wins over the this.mappings read before
			var whatever = expandPath('/anotherDirectory');
			application action="update" mappings={ 'module': moduleDir() };
			include arguments.targetPage;
			return;
		}
		if (FORM.Scene != 3) this.mappings[ 'module' ] = moduleDir();
		include arguments.targetPage;
	}

	public void function onRequestStart( required string targetPage ) {
		if (FORM.Scene == 3) {
			var whatever = expandPath('/anotherDirectory');
			this.mappings[ 'module' ] = moduleDir();
		}
	}

	private string function moduleDir() {
		return getDirectoryFromPath( getCurrentTemplatePath() ) & "moduleDir";
	}
}
