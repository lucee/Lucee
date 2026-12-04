<cfscript>
	setting showdebugoutput=false;

	function dumpText( required any value ) {
		savecontent variable="local.out" {
			dump( var=arguments.value, format="text" );
		}
		return local.out;
	}

	scp = url.scope == "form" ? form : url;
	result = {
		  top       : dumpText( scp.user )
		, nested    : dumpText( scp.user.address )
		, duplicate : dumpText( duplicate( scp.user ) )
		, codeBuilt : dumpText( { name: "x" } )
	};
	echo( serializeJSON( result ) );
</cfscript>
