<cfscript>
param name="form.returnType";
param name="form.queryType";
param name="form.db";

ds = {
	  class            : "org.hsqldb.jdbcDriver"
	, bundleName       : "org.lucee.hsqldb"
	, connectionString : "jdbc:hsqldb:mem:#form.db#"
	, username         : "sa"
	, password         : ""
};

if ( form.queryType eq "queryExecute" ) {
	queryExecute( "INSERT INTO LDEV4425 ( test ) VALUES ( 'test' )", {}, { datasource: ds, returntype: form.returnType, result: "resultVar" } );
}
else {
	cfquery( datasource=ds, returnType=form.returnType, result="resultVar" ) {
		echo( "INSERT INTO LDEV4425 ( test ) VALUES ( 'test' )" );
	};
}
writeOutput( resultVar.toJson() );
</cfscript>
