component extends="org.lucee.cfml.test.LuceeTestCase" labels="java" {

	function run( testResults, testBox ) {
		variables.hasJfrEvent = false;
		if ( val( server.java.version ) >= 21 ) {
			var recorder = findDeclared( getJfrClass( "jdk.jfr.FlightRecorder" ), "getFlightRecorder" ).invoke( javacast( "null", "" ), [] );
			for ( var type in recorder.getEventTypes() ) {
				if ( type.getName() == "jdk.JavaExceptionThrow" ) variables.hasJfrEvent = true;
			}
		}

		describe( "LDEV-6356 dynamic lookup of accessible Java methods", function() {

			it( title="invokes a method declared by a public class", body=function() {
				var list = new java:java.util.ArrayList();
				list.add( "one" );
				var m = makeMethod( list.getClass(), "size", "()I" );
				expect( callMethod( m, list ) ).toBe( 1 );
			});

			it( title="distinguishes overloaded methods by their argument types", body=function() {
				var list = new java:java.util.ArrayList();
				var m = makeMethod( list.getClass(), "indexOf", "(Ljava/lang/Object;)I" );
				var mi = findDeclared( getLoader().loadClass( "lucee.transformer.dynamic.meta.Method" ), "invoke" );
				var args = new java:java.util.ArrayList();
				args.add( "two" );
				list.add( "one" );
				list.add( "two" );
				var outer = new java:java.util.ArrayList();
				outer.add( list );
				outer.add( args.toArray() );
				expect( mi.invoke( m, outer.toArray() ) ).toBe( 1 );
			});

			it( title="invokes methods of non-public classes through public interfaces or superclasses", skip=listFirst( server.lucee.version, "." ) == "6", body=function() {
				var list = new java:java.util.ArrayList();
				var iterator = list.iterator();
				var hasNext = makeMethod( iterator.getClass(), "hasNext", "()Z" );
				expect( callMethod( hasNext, iterator ) ).toBeFalse();
			});

			it( title="fails cleanly when no accessible method exists", body=function() {
				var list = new java:java.util.ArrayList();
				var m = makeMethod( list.getClass(), "ldev6356Missing", "()V" );
				var message = "";
				try {
					callMethod( m, list );
				}
				catch ( any e ) {
					message = e.message & " " & ( e.detail ?: "" ) & " " & ( e.stacktrace ?: "" );
				}
				expect( message ).toInclude( "ldev6356Missing" );
			});

			it( title="searches the type hierarchy without throwing NoSuchMethodException", skip=!variables.hasJfrEvent, body=function() {
				var list = new java:java.util.ArrayList();
				var missing = makeMethod( list.getClass(), "ldev6356Missing", "()V" );
				var recording = newRecording();
				var tmp = getTempFile( getTempDirectory(), "ldev6356" );
				var messages = [];
				try {
					recording.enable( "jdk.JavaExceptionThrow" ).withStackTrace();
					recording.start();
					try {
						callMethod( missing, list );
					}
					catch ( any e ) {
						// The missing method is expected to fail; the lookup itself must not throw NoSuchMethodException.
					}
					finally {
						recording.stop();
					}
					var file = new java:java.io.File( tmp );
					recording.dump( file.toPath() );
					var readerClass = getJfrClass( "jdk.jfr.consumer.RecordingFile" );
					var events = findDeclared( readerClass, "readAllEvents" ).invoke( javacast( "null", "" ), [ file.toPath() ] );
					for ( var event in events ) {
						if ( event.getEventType().getName() == "jdk.JavaExceptionThrow" && event.getClass( "thrownClass" ).getName() == "java.lang.NoSuchMethodException" ) {
							var msg = event.getString( "message" );
							if ( !isNull( msg ) && find( "ldev6356Missing", msg ) ) messages.append( msg );
						}
					}
				}
				finally {
					recording.close();
					fileDelete( tmp );
				}
				expect( arrayLen( messages ) ).toBe( 0, serializeJSON( messages ) );
			});

		});
	}

	private function getJfrClass( required string name ) {
		var classLoaderClass = getLoader().loadClass( "java.lang.ClassLoader" );
		var systemLoader = findDeclared( classLoaderClass, "getSystemClassLoader" ).invoke( javacast( "null", "" ), [] );
		try {
			return systemLoader.loadClass( arguments.name );
		}
		catch ( any e ) {
			return getLoader().loadClass( arguments.name );
		}
	}

	private function newRecording() {
		return getJfrClass( "jdk.jfr.Recording" ).getConstructor( [] ).newInstance( [] );
	}

	private function getLoader() {
		return getPageContext().getClass().getClassLoader();
	}

	private function findDeclared( required any clazz, required string name ) {
		for ( var method in arguments.clazz.getDeclaredMethods() ) {
			if ( method.getName() == arguments.name ) {
				method.setAccessible( true );
				return method;
			}
		}
		throw( message="method #arguments.name# not found" );
	}

	private function makeMethod( required any clazz, required string name, required string descriptor ) {
		var l = new java:java.util.ArrayList();
		l.add( arguments.clazz );
		l.add( arguments.name );
		l.add( javaCast( "int", 1 ) );
		l.add( arguments.descriptor );
		l.add( javaCast( "null", "" ) );
		l.add( javaCast( "int", 1 ) );
		var factory = getLoader().loadClass( "lucee.transformer.dynamic.meta.dynamic.FunctionMemberDynamic" );
		var method = findDeclared( factory, "createInstance" );
		return method.invoke( factory, l.toArray() );
	}

	private function callMethod( required any m, required any obj ) {
		var empty = new java:java.util.ArrayList().toArray();
		var mi = findDeclared( getLoader().loadClass( "lucee.transformer.dynamic.meta.Method" ), "invoke" );
		var l = new java:java.util.ArrayList();
		l.add( arguments.obj );
		l.add( empty );
		return mi.invoke( arguments.m, l.toArray() );
	}
}
