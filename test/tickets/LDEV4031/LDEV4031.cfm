<cfscript>
	param name="form.scene" default="";
	function tryNew( required string name ) {
		try {
			var c = createObject( "component", arguments.name );
			return c.testfunc();
		}
		catch ( any e ) {
			return "ERR";
		}
	}
	scene = form.scene;
	if ( scene == 6 ) {
		writeoutput( tryNew( "upd.Upd" ) );
	}
	else if ( scene == 7 ) {
		writeoutput( tryNew( "upd.Upd" ) & "," & tryNew( "later.Later" ) );
	}
	else if ( scene == 8 ) {
		writeoutput( tryNew( "upd.Upd" ) & "," & tryNew( "first.First" ) & "," & tryNew( "second.Second" ) );
	}
	else if ( scene == 9 ) {
		writeoutput( tryNew( "first.First" ) & "," & tryNew( "second.Second" ) );
	}
	else if ( scene == 10 || scene == 11 ) {
		writeoutput( tryNew( "later.Later" ) );
	}
	else {
		try {
			myService = new module.MyService();
			writeoutput(myservice.testfunc());
		}
		catch ( any e ) {
			writeoutput("ERR: " & e.message);
		}
	}
</cfscript>
