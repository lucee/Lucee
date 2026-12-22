<cfcomponent extends="Layout">
	
    <cfset fields=array(
		field("Location Info","locationinfo","no",true,"If it is set to ""no"" this means there will be no location information output by this layout. If the the option is set to ""yes"", then the file name and line number of the statement at the origin of the log statement will be output.","radio","yes,no")
		,field("Properties","properties","no",true,"Sets whether MDC key-value pairs should be output.","radio","yes,no")
		
		)>
    
	<cffunction name="getClass" returntype="string" output="false">
    	<cfreturn "xml">
    </cffunction>
    
	<cffunction name="getLabel" returntype="string" output="false">
    	<cfreturn "XML">
    </cffunction>
	<cffunction name="getDescription" returntype="string" output="no">
    	<cfreturn "The output of the XML Layout is an XML file with an Events root element containing a series of log4j:event elements as defined in the log4j.dtd. The closing Events tag is only written when the log file is rolled over, so add it before parsing the current log file.">
    </cffunction>
    
</cfcomponent>