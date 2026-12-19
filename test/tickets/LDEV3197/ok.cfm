<cfscript>
x = "b";
y = "b";
switch ( x ) {
	case "a":
		res = "a";
		break;
	case y:
		res = "dynamic";
		break;
	case "b":
		res = "b";
		break;
}
echo( res );
</cfscript><cfswitch expression="#x#"><cfcase value="a"></cfcase><cfcase value="b|c" delimiters="|"><cfoutput>-tag</cfoutput></cfcase><cfcase value="d"></cfcase></cfswitch>
