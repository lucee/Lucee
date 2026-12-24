component {
	this.name = "LDEV4031";
	this.mappings = {};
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
		else if (FORM.Scene == 6) {
			// review: mappings set by application action="update" stay when this.mappings is removed
			var whatever = expandPath('/anotherDirectory');
			application action="update" mappings={ '/upd': moduleDir() };
			structDelete( this, "mappings" );
			include arguments.targetPage;
			return;
		}
		else if (FORM.Scene == 7) {
			// review: after application action="update", a mapping added to this.mappings is picked up
			var whatever = expandPath('/anotherDirectory');
			application action="update" mappings={ '/upd': moduleDir() };
			this.mappings[ '/later' ] = moduleDir();
			include arguments.targetPage;
			return;
		}
		else if (FORM.Scene == 8) {
			// after application action="update", this.mappings replaced twice: entries of the first replacement do not stay
			var whatever = expandPath('/anotherDirectory');
			application action="update" mappings={ '/upd': moduleDir() };
			this.mappings = { '/first': moduleDir() };
			var a = expandPath('/first');
			this.mappings = { '/second': moduleDir() };
			include arguments.targetPage;
			return;
		}
		else if (FORM.Scene == 9) {
			// this.mappings replaced twice without application action="update"
			var whatever = expandPath('/anotherDirectory');
			this.mappings = { '/first': moduleDir() };
			var a = expandPath('/first');
			this.mappings = { '/second': moduleDir() };
			include arguments.targetPage;
			return;
		}
		else if (FORM.Scene == 10) {
			// value of an existing this.mappings entry replaced (new struct value) after the mappings were read
			this.mappings[ '/later' ] = { physical: getDirectoryFromPath( getCurrentTemplatePath() ) & "noSuchDir" };
			var whatever = expandPath('/later');
			this.mappings[ '/later' ] = { physical: moduleDir() }; // new value, compared by reference
			include arguments.targetPage;
			return;
		}
		else if (FORM.Scene == 11) {
			// mapping removed from this.mappings after the mappings were read
			this.mappings[ '/later' ] = moduleDir();
			var whatever = expandPath('/later');
			structDelete( this.mappings, "/later" );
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
