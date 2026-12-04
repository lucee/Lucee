<cfscript>
	out = { status: false, marker: false, message: "", title: "", items: 0 };
	try {
		switch ( form.action ) {
			case "validate-entity":
				xml = '<?xml version="1.0"?>
<!DOCTYPE note [ <!ELEMENT note ANY> <!ENTITY ent SYSTEM "#form.markerElementFile#"> ]>
<note>&ent;</note>';
				res = xmlValidate( xml );
				out.status = res.status;
				out.message = serializeJSON( res );
				break;
			case "validate-schemalocation":
				xml = '<?xml version="1.0"?>
<note xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xsi:noNamespaceSchemaLocation="#form.xsd#">hello</note>';
				res = xmlValidate( xml );
				out.status = res.status;
				out.message = serializeJSON( res );
				break;
			case "validate-validator":
				res = xmlValidate( '<?xml version="1.0"?><note>hello</note>', fileRead( form.dir & "note.xsd" ) );
				out.status = res.status;
				out.message = serializeJSON( res );
				break;
			case "feed-entity":
			case "feed-plain":
				feed action="read" source=form.dir & ( form.action == "feed-entity" ? "entity-feed.xml" : "plain-feed.xml" ) properties="fprops" query="fqry";
				out.title = fprops.title ?: "";
				out.items = fqry.recordCount;
				out.status = true;
				break;
		}
	}
	catch ( e ) {
		out.message = e.message;
	}
	out.marker = findNoCase( form.markerText, out.message & out.title ) > 0;
	echo( serializeJSON( out ) );
</cfscript>
