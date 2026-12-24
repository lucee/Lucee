component {

	// LDEV-7170 review test: opens a new physical connection on a datasource from another thread.

	public function init( required any config, required any ds, required any start ) {
		variables.config = arguments.config;
		variables.ds = arguments.ds;
		variables.start = arguments.start;
		return this;
	}

	public function run() {
		variables.start.await();
		var started = getTickCount();
		try {
			var conn = variables.ds.getConnection( variables.config, javacast( "null", "" ), javacast( "null", "" ) );
			try {
				var st = conn.createStatement();
				var rs = st.executeQuery( "SELECT 1" );
				rs.next();
				variables.result = "ok:" & rs.getInt( 1 );
				rs.close();
				st.close();
			}
			finally {
				conn.close();
			}
		}
		catch ( any e ) {
			variables.result = "error:" & e.type & ":" & e.message;
		}
		variables.elapsed = getTickCount() - started;
	}

	public string function getResult() {
		return variables.result ?: "";
	}

	public numeric function getElapsed() {
		return variables.elapsed ?: -1;
	}

}
