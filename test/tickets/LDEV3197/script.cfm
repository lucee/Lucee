<cfscript>
b = "b";
switch ( b ) {
	case "a":
		res = "a";
		break;
	case "b":
		res = "b";
		break;
	case "B":
		res = "c";
		break;
}
echo( res );
</cfscript>
