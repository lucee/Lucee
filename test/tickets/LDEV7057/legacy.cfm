<cfscript>
	susi = { one: "A" };
	peter = "one";
	if ( structGet( "susi[peter]" ) != "A" ) {
		echo( "FAIL-structGet" );
		abort;
	}
	if ( !isDefined( "susi[peter]" ) ) {
		echo( "FAIL-isDefined" );
		abort;
	}
	param name="susi[peter]" default="nope";
	if ( susi.one != "A" ) {
		echo( "FAIL-param" );
		abort;
	}
	echo( "SUCCESS" );
</cfscript>
