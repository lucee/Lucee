/**
 * java.lang.reflect.InvocationHandler that delegates everything to the original request,
 * but reports the content length as unknown (-1), like a servlet container does for a chunked request,
 * an HTTP/2 request without a Content-Length header or a body decompressed in front of Lucee
 */
component {

	public function init( required any req ) {
		variables.req = arguments.req;
		return this;
	}

	public any function invoke( any proxy, any method, any args ) {
		var name = arguments.method.getName();
		if ( name == "getContentLength" ) return javaCast( "int", -1 );
		if ( name == "getContentLengthLong" ) return javaCast( "long", -1 );
		return arguments.method.invoke( variables.req, isNull( arguments.args ) ? [] : arguments.args );
	}
}
