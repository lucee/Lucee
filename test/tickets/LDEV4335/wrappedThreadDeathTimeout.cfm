<cfscript>
	// simulate the request timeout monitor having stopped this request
	getPageContext().setTimeoutStackTrace();
	td = new java:java.lang.ThreadDeath();
	// a wrapper that stays wrapped until PageContextImpl.execute() catches it
	throw new java:java.lang.RuntimeException( new java:java.lang.reflect.InvocationTargetException( td ) );
</cfscript>
