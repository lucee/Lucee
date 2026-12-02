/**
 * Minimal local AI endpoint answering every request with a fixed status, Content-Type and body.
 * It needs no API key and no external service, and it exists to serve an error response that is NOT
 * "application/json": that is the only way to reach the error-body branch the built-in engines took
 * only for JSON (LDEV-7064).
 */
component {

	variables.port = 0;
	variables.running = false;
	variables.serverSocket = "";
	variables.status = 400;
	variables.statusText = "Bad Request";
	variables.contentType = "text/plain";
	variables.body = "";
	variables.omitContentType = false;
	/** changes what the running mock answers with, the socket and its port are untouched */
	public void function setResponse( numeric status=400, string statusText="Bad Request", string contentType="text/plain", string body="", boolean omitContentType=false ) {
		variables.status = arguments.status;
		variables.statusText = arguments.statusText;
		variables.contentType = arguments.contentType;
		variables.body = arguments.body;
		variables.omitContentType = arguments.omitContentType;
	}

	public numeric function start() {
		variables.serverSocket = createObject( "java", "java.net.ServerSocket" ).init( 0, 50, createObject( "java", "java.net.InetAddress" ).getByName( "127.0.0.1" ) );
		variables.port = variables.serverSocket.getLocalPort();
		variables.running = true;

		var mock = this;
		var ss = variables.serverSocket;
		thread name="ldev7064mock#variables.port#" action="run" mock=mock ss=ss {
			while ( attributes.mock.isRunning() ) {
				try {
					var socket = attributes.ss.accept();
				}
				catch ( any e ) {
					break;
				}
				thread action="run" mock=attributes.mock socket=socket {
					attributes.mock.handle( attributes.socket );
				}
			}
		};
		return variables.port;
	}


	public boolean function isRunning() {
		return variables.running;
	}

	public void function stop() {
		variables.running = false;
		if ( isObject( variables.serverSocket ) ) variables.serverSocket.close();
	}

	public numeric function getPort() {
		return variables.port;
	}

	public void function handle( required socket ) {
		var is = arguments.socket.getInputStream();
		var os = arguments.socket.getOutputStream();
		var nl = chr( 13 ) & chr( 10 );
		try {
			readRequest( is );

			var head = "HTTP/1.1 " & variables.status & " " & variables.statusText & nl;
			if ( !variables.omitContentType ) head &= "Content-Type: " & variables.contentType & nl;
			head &= "Content-Length: " & len( variables.body ) & nl;
			head &= "Connection: close" & nl & nl;

			os.write( head.getBytes( "UTF-8" ) );
			os.write( variables.body.getBytes( "UTF-8" ) );
			os.flush();
		}
		catch ( any e ) {
			// the client closed the connection
		}
		finally {
			try {
				arguments.socket.close();
			}
			catch ( any e ) {
			}
		}
	}

	private void function readRequest( required is ) {
		var reader = createObject( "java", "java.io.BufferedReader" ).init( createObject( "java", "java.io.InputStreamReader" ).init( arguments.is, "ISO-8859-1" ) );
		var requestLine = reader.readLine();
		var contentLength = 0;
		var line = reader.readLine();
		while ( !isNull( line ) && len( line ) ) {
			if ( lCase( listFirst( line, ":" ) ) == "content-length" ) contentLength = val( listRest( line, ":" ) );
			line = reader.readLine();
		}
		// the body is not needed, but it has to be consumed
		loop from=1 to=contentLength index="local.i" {
			reader.read();
		}
	}

}
