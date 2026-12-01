component extends="org.lucee.cfml.test.LuceeTestCase" {

	function run( testResults, testBox ) {
		describe( "LDEV-7046: SystemUtil without sun.misc.Unsafe and jdk.internal access", function() {

			it( "getAddressSize() matches the JVM data model", function() {
				var su = createObject( "java", "lucee.commons.io.SystemUtil" );
				var model = createObject( "java", "java.lang.System" ).getProperty( "sun.arch.data.model", "" );
				var size = su.getAddressSize();
				if ( model == "64" ) expect( size ).toBe( 8 );
				else if ( model == "32" ) expect( size ).toBe( 4 );
				else expect( [ 0, 4, 8 ] ).toInclude( size );
				expect( su.getJREArch() ).toBe( size == 8 ? su.ARCH_64 : ( size == 4 ? su.ARCH_32 : su.ARCH_UNKNOW ) );
			});

			it( "getAddressSize() via the loader interface", function() {
				var size = createObject( "java", "lucee.loader.engine.CFMLEngineFactory" ).getInstance().getSystemUtil().getAddressSize();
				expect( [ 4, 8 ] ).toInclude( size );
			});

			it( "isBooted() is true", function() {
				expect( createObject( "java", "lucee.commons.io.SystemUtil" ).isBooted() ).toBeTrue();
			});

			it( "checkArray follows the serialization filter of the stream", function() {
				var su = createObject( "java", "lucee.commons.io.SystemUtil" );
				var entryArray = createObject( "java", "java.lang.Class" ).forName( "[Ljava.util.Map$Entry;" );

				var ois = newObjectInputStream();
				expect( su.getJavaObjectInputStreamAccessCheckArray( ois, entryArray, 1000 ) ).toBeTrue();

				ois = newObjectInputStream();
				ois.setObjectInputFilter( createObject( "java", "java.io.ObjectInputFilter$Config" ).createFilter( "maxarray=10" ) );
				expect( su.getJavaObjectInputStreamAccessCheckArray( ois, entryArray, 5 ) ).toBeTrue();
				expect( su.getJavaObjectInputStreamAccessCheckArray( ois, entryArray, 11 ) ).toBeFalse();

				ois = newObjectInputStream();
				ois.setObjectInputFilter( createObject( "java", "java.io.ObjectInputFilter$Config" ).createFilter( "!java.util.Map$Entry" ) );
				expect( su.getJavaObjectInputStreamAccessCheckArray( ois, entryArray, 1 ) ).toBeFalse();
			});

		});
	}

	private function newObjectInputStream() {
		var baos = createObject( "java", "java.io.ByteArrayOutputStream" ).init();
		var oos = createObject( "java", "java.io.ObjectOutputStream" ).init( baos );
		oos.flush();
		oos.close();
		var bais = createObject( "java", "java.io.ByteArrayInputStream" ).init( baos.toByteArray() );
		return createObject( "java", "java.io.ObjectInputStream" ).init( bais );
	}
}
