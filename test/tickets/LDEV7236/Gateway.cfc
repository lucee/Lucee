component {

	function init( id, config, listener ) {
		server.ldev7236[ "init" ] = ( server.ldev7236.init ?: 0 ) + 1;
	}

	function start() {
		server.ldev7236[ "start" ] = ( server.ldev7236.start ?: 0 ) + 1;
	}

	function stop() {
		server.ldev7236[ "stop" ] = ( server.ldev7236.stop ?: 0 ) + 1;
	}

	function sendMessage( data ) {
		return "pong:" & ( arguments.data.action ?: "" );
	}

}
