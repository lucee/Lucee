component {
	this.name = "LDEV7179-with";

	function onCFCRequest( cfc, method, args ) {
		if ( arguments.method == "wrapped" ) return { "wrapped": true };
		if ( arguments.method == "notExisting" ) return "handled";
		return invoke( createObject( "component", arguments.cfc ), arguments.method, arguments.args );
	}
}
