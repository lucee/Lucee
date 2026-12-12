<cfscript>
	import java.lang.reflect.Proxy;

	pc = getPageContext();
	wrap = pc.getHttpServletRequest();
	if ( url.unknownLength ?: false ) {
		// replace the request inside the wrapper with one that does not know the length of the body;
		// done by reflection on the private "req" field because _internalRequest offers no other way to produce an unknown length
		field = wrap.getClass().getDeclaredField( "req" );
		field.setAccessible( true );
		original = field.get( wrap );
		handler = createDynamicProxy( new UnknownLengthHandler( original ), [ "java.lang.reflect.InvocationHandler" ] );
		proxy = Proxy::newProxyInstance( field.getType().getClassLoader(), [ field.getType() ], handler );
		field.set( wrap, proxy );
	}
	try {
		content = getHTTPRequestData().content;
		result = {
			contentLength: wrap.getContentLength(),
			isBinary: isBinary( content ),
			content: isBinary( content ) ? toBase64( content ) : content
		};
	}
	finally {
		if ( !isNull( original ) ) field.set( wrap, original );
	}
	writeOutput( serializeJSON( result ) );
</cfscript>
