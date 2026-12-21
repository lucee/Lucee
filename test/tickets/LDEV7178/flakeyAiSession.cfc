/**
 * minimal AISession for the flaky provider; inquiry is not exercised by LDEV-7178
 */
component implementsJava="lucee.runtime.ai.AISession" {

	function init( engine, name, systemMessage, history ) {
		variables.engine = arguments.engine;
		variables.name = arguments.name;
		variables.systemMessage = arguments.systemMessage ?: "";
		variables.history = arguments.history ?: [];
		variables.id = createUUID();
		return this;
	}

	function inquiry( message, listener ) {
		throw "LDEV-7178 flaky session: inquiry is not exercised";
	}

	function getSystemMessage() { return variables.systemMessage; }
	// a CFML array isn't converted to Conversation[] by the proxy
	function getHistory() { return javaCast( "lucee.runtime.ai.Conversation[]", variables.history ); }
	function getId() { return variables.id; }
	function getEngine() { return variables.engine.asJava( variables.engine, "lucee.runtime.ai.AIEngine" ); }
	function getConversationSizeLimit() { return 50; }
	function getTemperature() { return javaCast( "null", "" ); }
	function getSocketTimeout() { return -1; }
	function getConnectTimeout() { return -1; }
	function release() {}

}