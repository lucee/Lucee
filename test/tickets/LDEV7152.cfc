component extends="org.lucee.cfml.test.LuceeTestCase" labels="thread" {

	function run( testResults, testBox ) {
		describe( "LDEV-7152 tight loops poll the interrupt state", function() {

			// each loop spins forever, only a cooperative interrupt can end it
			var kinds = [ "while", "whilecontinue", "dowhile", "dowhilecontinue", "for", "forcontinue", "forrange", "forinstruct", "cfloopindex", "cfloopindexstep", "cflooptimes" ];

			loop array=kinds item="local.kind" {
				it( title="a #kind# loop is ended by a thread terminate", body=terminateBody( kind ) );
			}

			it( title="a plain thread interrupt does not abort loops, the code handles it itself", body=function( currentSpec ) {
				var tn = "ldev4696_" & createUniqueId();
				thread name=tn tname=tn {
					var guard = 0;
					while ( !isThreadInterrupted( attributes.tname ) && guard++ < 2000000000 ) { }
					var c = 0;
					// well above the polling interval
					loop from=1 to=50000 index="local.i" { c++; }
					thread.count = c;
				}
				sleep( 200 );
				thread action="interrupt" name=tn;
				thread action="join" name=tn timeout=10000;
				expect( cfthread[ tn ].status ).toBe( "COMPLETED" );
				expect( cfthread[ tn ].count ).toBe( 50000 );
			});

			it( title="loops in a catch block run to completion after a terminate", body=function( currentSpec ) {
				var tn = "ldev4696_" & createUniqueId();
				thread name=tn {
					try {
						while ( true ) { }
					}
					catch ( any e ) {
						var c = 0;
						loop from=1 to=50000 index="local.i" { c++; }
						thread.cleanup = c;
					}
				}
				sleep( 300 );
				thread action="terminate" name=tn;
				thread action="join" name=tn timeout=10000;
				expect( cfthread[ tn ].cleanup ).toBe( 50000 );
			});

			// terminate is catchable on purpose (unlike the request timeout, which is an Abort): the poll raises once per stop request, so
			// the loops of a catch or finally block can run to completion. When an outer catch swallows that single raise, nothing
			// raises again and the thread keeps running until its own code ends it.
			it( title="a terminate swallowed by an outer catch(any) is not raised again", body=function( currentSpec ) {
				var key = "ldev7152_nested_" & createUniqueId();
				server[ key ] = { release: false, count: 0 };
				var tn = "ldev7152_" & createUniqueId();
				thread name=tn key=key {
					thread.started = true;
					var shared = server[ attributes.key ];
					while ( !shared.release ) {
						try {
							while ( !shared.release ) { shared.count++; }
						}
						catch ( any e ) {
							thread.swallowed = true;
						}
					}
					thread.done = true;
				}
				try {
					sleep( 300 );
					thread action="terminate" name=tn;
					sleep( 500 );
					var before = server[ key ].count;
					sleep( 300 );
					expect( cfthread[ tn ].started ?: false ).toBeTrue( "the thread never started: #serializeJSON( cfthread[ tn ] )#" );
					expect( cfthread[ tn ].swallowed ?: false ).toBeTrue( "the terminate was not raised in the loop" );
					expect( server[ key ].count ).toBeGT( before, "the loops were interrupted again after the raise was swallowed" );
				}
				finally {
					// let the thread end by itself
					server[ key ].release = true;
					thread action="join" name=tn timeout=10000;
					structDelete( server, key );
				}
				expect( cfthread[ tn ].done ?: false ).toBeTrue();
			});

			// the request timeout is enforced by the controller on (child) threads, it checks every ~5 seconds. So the loops run
			// side by side in one thread each, and the specs wait once, terminate has already covered every kind.
			it( title="loops end with the request timeout", body=function( currentSpec ) {
				var names = {};
				loop array=[ "while", "dowhile", "for", "forcontinue", "cfloopindex", "cflooptimes" ] item="local.kind" {
					var tn = "ldev7152_" & kind & "_" & createUniqueId();
					names[ kind ] = tn;
					thread name=tn kind=kind {
						setting requesttimeout="1";
						thread.started = true;
						spin( attributes.kind );
					}
				}
				var start = getTickCount();
				thread action="join" name=structValueArray( names ).toList() timeout=40000;
				expect( getTickCount() - start ).toBeLT( 35000, "the request timeout did not stop the loops" );
				var failed = [];
				loop struct=names index="local.kind" item="local.tn" {
					var t = cfthread[ tn ];
					if ( !( t.started ?: false ) || t.status != "TERMINATED" || !findNoCase( "timeout", t.error.message ?: "" ) ) arrayAppend( failed, kind & ": " & serializeJSON( t ) );
				}
				expect( failed ).toBeEmpty( "not ended by the request timeout: #serializeJSON( failed )#" );
			});

			// the request timeout is an Abort (like cfabort), which the generated try/catch code rethrows before it matches any catch.
			// The loop poll throws it wrapped (PageRuntimeException), the wrapped Abort is not catchable either. Every style of catch is
			// started side by side in its own thread, which is given a short request timeout, so the specs wait for the controller once.
			it( title="the request timeout is not caught by any kind of catch, and a finally still runs", body=function( currentSpec ) {
				var modes = [ "any", "typeany", "exception", "inline", "nested", "special", "tag", "finally" ];
				var id = createUniqueId();
				server[ "ldev7152_catch" ] = server.ldev7152_catch ?: {};
				var names = {};
				try {
					loop array=modes item="local.mode" {
						var key = id & "_" & mode;
						server.ldev7152_catch[ key ] = {};
						var tname = "ldev7152_" & key;
						names[ mode ] = tname;
						thread name=tname mode=mode id=key {
							setting requesttimeout="1";
							thread.started = true;
							catchScenario( attributes.mode, server.ldev7152_catch[ attributes.id ] );
						}
					}
					thread action="join" name=structValueArray( names ).toList() timeout=40000;
					var failed = [];
					loop struct=names index="local.mode" item="local.tn" {
						var t = cfthread[ tn ];
						var m = server.ldev7152_catch[ id & "_" & mode ];
						// the thread ended with the timeout, the catch did not run and neither did the code after the try
						if ( !( t.started ?: false ) || t.status != "TERMINATED" || !findNoCase( "timeout", t.error.message ?: "" ) ) arrayAppend( failed, "#mode#: not ended by the timeout: #serializeJSON( t )#" );
						else if ( m.keyExists( "caught" ) ) arrayAppend( failed, "#mode#: the timeout was caught" );
						else if ( m.keyExists( "after" ) ) arrayAppend( failed, "#mode#: the code after the try ran" );
						else if ( mode == "finally" && ( m.finallyCount ?: 0 ) != 50000 ) arrayAppend( failed, "#mode#: the loop of the finally block did not run to completion: #serializeJSON( m )#" );
					}
					expect( failed ).toBeEmpty( serializeJSON( failed ) );
				}
				finally {
					loop array=modes item="local.mode" { structDelete( server.ldev7152_catch, id & "_" & mode ); }
				}
			});

			it( title="exceptions other than the timeout are still caught", body=function( currentSpec ) {
				var caught = "";
				try { throw( type="custom", message="x" ); }
				catch ( any e ) { caught = e.type; }
				expect( caught ).toBe( "custom" );
				caught = "";
				try { throw( type="custom", message="x" ); }
				catch ( "custom" e ) { caught = "specific"; }
				expect( caught ).toBe( "specific" );
			});

			it( title="a finite loop is not affected", body=function( currentSpec ) {
				var c = 0;
				loop from=1 to=100000 index="local.i" { c++; }
				while ( c < 200000 ) c++;
				expect( c ).toBe( 200000 );
			});
		});
	}

	// the bodies are built here, so each gets its own copy of the loop kind
	private function terminateBody( required string kind ) {
		return function( currentSpec ) {
			var tn = "ldev4696_" & createUniqueId();
			thread name=tn kind=kind {
				thread.started = true;
				spin( attributes.kind );
			}
			sleep( 300 );
			thread action="terminate" name=tn;
			var start = getTickCount();
			thread action="join" name=tn timeout=10000;
			expect( getTickCount() - start ).toBeLT( 9000, "the loop was not aborted" );
			var t = cfthread[ tn ];
			expect( t.started ?: false ).toBeTrue( "the thread never started the loop: #serializeJSON( t )#" );
			expect( t.status ).toBe( "TERMINATED" );
		};
	}

	private function spin( required string kind ) {
		var i = 0;
		switch ( arguments.kind ) {
			case "while": while ( true ) { i++; } break;
			case "whilecontinue": while ( true ) { i++; continue; } break;
			case "dowhile": do { i++; } while ( true ); break;
			case "dowhilecontinue": do { i++; continue; } while ( true ); break;
			case "for": for ( ; ; ) { i++; } break;
			case "forcontinue": for ( ; ; ) { i++; continue; } break;
			case "forrange": for ( var n = 1; n <= 2147483647; n++ ) { i++; } break;
			case "forinstruct": var s = { a: 1 }; while ( true ) { for ( var k in s ) { continue; } } break;
			case "cfloopindex": loop from=1 to=2147483647 index="local.n" { i++; } break;
			case "cfloopindexstep": loop from=1 to=2147483647 step=2 index="local.n" { i++; } break;
			case "cflooptimes": loop times=2147483647 { i++; } break;
		}
	}

	// the code of the "request timeout is not caught" spec, m records what ran after the loop was stopped
	private function catchScenario( required string mode, required struct m ) {
		switch ( arguments.mode ) {
			case "any":
				try { spin( "while" ); }
				catch ( any e ) { m.caught = true; }
				m.after = true;
				break;
			case "typeany":
				try { spin( "while" ); }
				catch ( "any" e ) { m.caught = true; }
				m.after = true;
				break;
			case "exception":
				try { spin( "while" ); }
				catch ( Exception e ) { m.caught = true; }
				m.after = true;
				break;
			case "inline":
				try { while ( true ) { } }
				catch ( any e ) { m.caught = true; }
				m.after = true;
				break;
			case "nested":
				var inner = function() { try { while ( true ) { } } catch ( any e ) { m.caught = true; } return 1; };
				inner();
				m.after = true;
				break;
			case "special":
				try { spin( "while" ); }
				catch ( "lucee.runtime.exp.RequestTimeoutException" e ) { m.caught = true; }
				m.after = true;
				break;
			case "tag":
				include template="LDEV7152/tag_catch.cfm";
				break;
			case "finally":
				try { spin( "while" ); }
				finally {
					var c = 0;
					loop from=1 to=50000 index="local.i" { c++; }
					m.finallyCount = c;
				}
				m.after = true;
				break;
		}
	}
}
