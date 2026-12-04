/**
 * Records each inquiry part and returns them as JSON, so tests can see
 * whether a string was sent as text or as a file.
 */
component implementsJava="lucee.runtime.ai.AISessionMultipart" {

	function init( engine, systemMessage, history ) {
		variables.engine = arguments.engine;
		variables.systemMessage = arguments.systemMessage;
		variables.history = [];
		loop array=arguments.history item="local.c" {
			arrayAppend( variables.history, c );
		}
		variables.id = createUUID();
		return this;
	}

	function inquiry( message, listener ) {
		var payload = "";
		if ( isSimpleValue( arguments.message ) ) {
			payload = arguments.message;
		}
		else {
			payload = serializeJSON( describeParts( arguments.message ) );
		}
		var rsp = variables.engine.asJava( new SimpleResponse( answer = payload ), "lucee.runtime.ai.Response" );
		var req = variables.engine.asJava( new SimpleRequest( question = isSimpleValue( arguments.message ) ? arguments.message : payload ), "lucee.runtime.ai.Request" );
		arrayAppend( variables.history, variables.engine.asJava( new SimpleConversation( req = req, rsp = rsp ), "lucee.runtime.ai.Conversation" ) );
		return rsp;
	}

	private array function describeParts( parts ) {
		var out = [];
		loop array=arguments.parts item="local.p" index="local.i" {
			var item = {
				"index": p.getIndex(),
				"contenttype": p.getContentType(),
				"isText": p.isText()
			};
			if ( p.isText() ) {
				item[ "content" ] = p.getAsString();
			}
			else {
				var bin = p.getAsBinary();
				item[ "binaryLength" ] = isNull( bin ) ? 0 : arrayLen( bin );
				item[ "content" ] = isNull( bin ) ? "" : toString( bin );
			}
			arrayAppend( out, item );
		}
		return out;
	}

	function getSystemMessage() { return variables.systemMessage; }
	function getHistory() { return javaCast( "lucee.runtime.ai.Conversation[]", variables.history ); }
	function getId() { return variables.id; }
	function getEngine() { return variables.engine.asJava( variables.engine, "lucee.runtime.ai.AIEngine" ); }
	function getConversationSizeLimit() { return 50; }
	function getTemperature() { return javaCast( "null", "" ); }
	function getSocketTimeout() { return -1; }
	function getConnectTimeout() { return -1; }
	function release() {}

}
