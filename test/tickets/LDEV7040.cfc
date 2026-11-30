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

				var lookup = util.getDeclaredMethod( "loadBundleByPackage", [
					getPageContext().getClass().getClassLoader().loadClass( "org.osgi.framework.BundleContext" )
					, pqClass
					, getPageContext().getClass().getClassLoader().loadClass( "java.util.Set" )
					, createObject( "java", "java.lang.Boolean" ).TYPE
					, getPageContext().getClass().getClassLoader().loadClass( "java.util.Set" )
				] );
				lookup.setAccessible( true );

				var pq = pqClass.getConstructor( [ getPageContext().getClass().getClassLoader().loadClass( "java.lang.String" ) ] ).newInstance( [ pkg ] );
				var bc = createObject( "java", "lucee.loader.engine.CFMLEngineFactory" ).getInstance().getBundleContext();
				var bundle = lookup.invoke( javaCast( "null", "" ), [ bc, pq, createObject( "java", "java.util.HashSet" ).init(), false, createObject( "java", "java.util.HashSet" ).init() ] );

				expect( isNull( bundle ) ).toBeFalse( "package [#pkg#] must still resolve to a bundle after the index entries were cleared" );

				// the index was rebuilt
				var rebuilt = field.get( javaCast( "null", "" ) );
				expect( rebuilt.size() ).toBeGT( 0 );
			} );

		} );
	}

}
