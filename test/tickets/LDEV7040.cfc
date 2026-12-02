component extends="org.lucee.cfml.test.LuceeTestCase" labels="osgi" {

	function run( testResults, testBox ) {
		describe( "LDEV-7040: package index must be rebuilt once its SoftReferences are cleared", function() {

			it( title="package lookup still resolves a bundle after the index entries were cleared", body=function( currentSpec ) {
				var util = getPageContext().getClass().getClassLoader().loadClass( "lucee.runtime.osgi.OSGiUtil" );
				var pqClass = getPageContext().getClass().getClassLoader().loadClass( "lucee.runtime.osgi.OSGiUtil$PackageQuery" );

				var build = util.getDeclaredMethod( "initPackageMapping", [] );
				build.setAccessible( true );
				build.invoke( javaCast( "null", "" ), [] );

				var field = util.getDeclaredField( "packageBundleMappingDyn" );
				field.setAccessible( true );

				var index = field.get( javaCast( "null", "" ) );
				expect( index.size() ).toBeGT( 0 );

				// pick a package exported by a bundle in the bundle directory
				var pkg = "";
				for ( var key in index.keySet().toArray() ) {
					if ( left( key, 24 ) == "org.apache.commons.codec" ) { pkg = key; break; }
				}
				if ( !len( pkg ) ) pkg = index.keySet().iterator().next();

				// simulate the garbage collector clearing every entry
				for ( var ref in index.values().toArray() ) ref.clear();

				var lookup = javaCast( "null", "" );
				for ( var m in util.getDeclaredMethods() ) {
					if ( m.getName() == "loadBundleByPackage" && arrayLen( m.getParameterTypes() ) == 5 ) { lookup = m; break; }
				}
				expect( isNull( lookup ) ).toBeFalse( "OSGiUtil.loadBundleByPackage(5 params) not found" );
				lookup.setAccessible( true );

				var pq = javaCast( "null", "" );
				for ( var c in pqClass.getDeclaredConstructors() ) {
					if ( arrayLen( c.getParameterTypes() ) == 1 && c.getParameterTypes()[ 1 ].getName() == "java.lang.String" ) { c.setAccessible( true ); pq = c.newInstance( [ pkg ] ); break; }
				}
				expect( isNull( pq ) ).toBeFalse( "PackageQuery(String) constructor not found" );
				var bc = createObject( "java", "lucee.loader.engine.CFMLEngineFactory" ).getInstance().getBundleContext();
				var bundle = lookup.invoke( javaCast( "null", "" ), [ bc, pq, createObject( "java", "java.util.HashSet" ).init(), javaCast( "boolean", false ), createObject( "java", "java.util.HashSet" ).init() ] );

				expect( isNull( bundle ) ).toBeFalse( "package [#pkg#] must still resolve to a bundle after the index entries were cleared" );

				// the index was rebuilt
				var rebuilt = field.get( javaCast( "null", "" ) );
				expect( rebuilt.size() ).toBeGT( 0 );
			} );

		} );
	}

}
