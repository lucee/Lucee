<cfscript>
	try {
		myService = new module.MyService();
		writeoutput(myservice.testfunc());
	}
	catch ( any e ) {
		writeoutput("ERR: " & e.message);
	}
</cfscript>
