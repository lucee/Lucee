
<cfset error.message="">
<cfset error.detail="">
<cfparam name="url.action2" default="list">

<cfadmin 
	action="securityManager"
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	returnVariable="hasAccess"
	secType="setting"
	secValue="yes">

<cfadmin 
	action="getComponent"
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	returnVariable="component">
    
    
<cfadmin 
	action="getComponentMappings"
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	returnVariable="mappings">


<cfset flushName="#stText.Buttons.flush# (#structCount(componentCacheList())#)">

<!--- 
Defaults --->
<cfparam name="url.action2" default="list">
<cfparam name="form.mainAction" default="none">
<cfparam name="form.subAction" default="none">
<cftry>
	<!--- the flush button shows a live path count, so it is identified by its name, not by its label --->
	<cfif structKeyExists(form, "flushCache")>
		<cfset componentCacheClear()>
	</cfif>
	<cfswitch expression="#form.mainAction#">
        <cfcase value="#stText.Buttons.Update#">
        
        
        	              
                
            <!--- create Archive --->
			<cfset doDownload=form.subAction EQ stText.Buttons.downloadArchive>
			<cfif doDownload or form.subAction EQ stText.Buttons.addArchive>
            	
				<cfsetting requesttimeout="3000">		
				<cfset data.virtuals=toArrayFromForm("virtual")>
				<cfset data.addCFMLFiles=toArrayFromForm("addCFMLFiles")>
				<cfset data.addNonCFMLFiles=toArrayFromForm("addNonCFMLFiles")>
				<cfset data.rows=toArrayFromForm("row")>
				
				<cfloop index="idx" from="1" to="#arrayLen(data.virtuals)#">
					<cfif arrayIndexExists(data.rows, idx) and data.virtuals[idx] NEQ "">
						<cfset data.addNonCFMLFiles[idx]=data.addNonCFMLFiles[idx]?:false>
						<cfset data.addCFMLFiles[idx]=data.addCFMLFiles[idx]?:false>
					
					<cfset ext='lar'>
					<cfset target=getTempDirectory() & Rand() & "."&ext>
					<cfset filename=data.virtuals[idx]>
					<cfset filename=mid(filename,2,len(filename))>
					<cfif len(filename)>
						<cfset filename="cfc-archive-"&filename&"."&ext>
					<cfelse>
						<cfset filename="cfc-archive-root."&ext>
					</cfif>
					<cfset filename=Replace(filename,"/","-","all")>
					
					
					<cfif not doDownload>
						<cfset data.archivePaths = toArrayFromForm( "archivePath" )>
						<cfif arrayIndexExists( data.archivePaths, idx ) and len( trim( data.archivePaths[ idx ] ) )>
							<cfset filename = trim( data.archivePaths[ idx ] )>
						</cfif>
						<cfif right( filename, len( ext ) + 1 ) NEQ "." & ext>
							<cfset filename = filename & "." & ext>
						</cfif>
						<cfset target = expandPath( "{lucee-config}/context/archives/" & filename )>
						<cfset count = 0>
						<cfwhile fileExists( target )>
							<cfset count = count + 1>
							<cfset target = expandPath( "{lucee-config}/context/archives/" & reReplaceNoCase( filename, "(\.#ext#)$", count & "\1" ) )>
						</cfwhile>
					</cfif>
					<cfadmin 
						action="createComponentArchive"
						type="#request.adminType#"
						password="#session["password"&request.adminType]#"
						
						file="#target#"
						virtual="#data.virtuals[idx]#"
						addCFMLFiles="#data.addCFMLFiles[idx]#"
						addNonCFMLFiles="#data.addNonCFMLFiles[idx]#"
						append="#not doDownload#"
						remoteClients="#request.getRemoteClients()#">
						<cfif doDownload><cfheader name="Content-Disposition" value="inline; filename=#filename#"><!---
						 ---><cfcontent file="#target#" deletefile="yes" type="application/unknow"></cfif>
					</cfif>
				</cfloop>
			
        
        
        
            <!--- compile mapping --->
			<cfelseif form.subAction EQ "#stText.Buttons.compileAll#">
            
				<cfsetting requesttimeout="3000">		
				<cfset data.virtuals=toArrayFromForm("virtual")>
				<cfset data.stoponerrors=toArrayFromForm("stoponerror")>
				<cfset data.rows=toArrayFromForm("row")>
				
				<cfloop index="idx" from="1" to="#arrayLen(data.virtuals)#">
					<cfif arrayIndexExists(data.rows, idx) and data.virtuals[idx] NEQ "">
						<cfset data.toplevels[idx]=data.toplevels[idx]?:false>
						<cfset data.stoponerrors[idx]=data.stoponerrors[idx]?:false>
					
					<cfadmin 
						action="compileComponentMapping"
						type="#request.adminType#"
						password="#session["password"&request.adminType]#"
						
						virtual="#data.virtuals[idx]#"
						stoponerror="#data.stoponerrors[idx]#"
			remoteClients="#request.getRemoteClients()#">
						
					</cfif>
				</cfloop>
  
                
                
                
			
            
            <!--- delete mapping --->
            <cfelseif form.subaction EQ stText.Buttons.Delete>
            
            	<cfset data.virtuals=toArrayFromForm("virtual")>
				<cfset data.rows=toArrayFromForm("row")>
				
				<cfloop index="idx" from="1" to="#arrayLen(data.virtuals)#">
					
					<cfif arrayIndexExists(data.rows, idx) and data.virtuals[idx] NEQ "">
						<cfadmin 
							action="removeComponentMapping"
							type="#request.adminType#"
							password="#session["password"&request.adminType]#"
							
							virtual="#data.virtuals[idx]#"
			remoteClients="#request.getRemoteClients()#">
					
						<!--- <cfset admin.removeCustomTag(data.virtuals[idx])> --->
					</cfif>
				</cfloop>
           <cfelseif form.subaction EQ stText.Buttons.Update>
            	
                <cfset data.names=toArrayFromForm("name")>
				<cfset data.virtuals=toArrayFromForm("virtual")>
				<cfset data.physicals=toArrayFromForm("physical")>
				<cfset data.archives=toArrayFromForm("archive")>
				<cfset data.primaries=toArrayFromForm("primary")>
				<cfset data.inspects=toArrayFromForm("inspect")>
				<cfset data.inspectTemplateIntervalSlow=toArrayFromForm("inspectTemplateIntervalSlow")>
				<cfset data.inspectTemplateIntervalFast=toArrayFromForm("inspectTemplateIntervalFast")>
				<cfset data.rows=toArrayFromForm("row")>
				
                <cfloop index="idx" from="1" to="#arrayLen(data.physicals)#">
					<cfif arrayIndexExists(data.rows, idx) and data.virtuals[idx] NEQ "">
						<cfset data.inspects[idx]=data.inspects[idx]?:"">
					<cfset name=data.names[idx]?:"">
					<cfset virtual=trim(data.virtuals[idx])>
					<cfif len(name)>
						<cfset virtual="/"&name>
					</cfif>
					<cfadmin 
						action="updateComponentMapping"
						type="#request.adminType#"
						password="#session["password"&request.adminType]#"
						
						virtual="#virtual#"
						physical="#data.physicals[idx]#"
						archive="#data.archives[idx]#"
						primary="#data.primaries[idx]#"
						inspect="#data.inspects[idx]#"
						inspectTemplateIntervalSlow="#data.inspectTemplateIntervalSlow[idx]#"
						inspectTemplateIntervalFast="#data.inspectTemplateIntervalFast[idx]#"
						remoteClients="#request.getRemoteClients()#">
                	</cfif>
				</cfloop>
            <cfelse>
                <cfadmin 
                    action="updateComponent"
                    type="#request.adminType#"
                    password="#session["password"&request.adminType]#"
                    
                    componentDumpTemplate="#form.componentDumpTemplate#"
                    componentDataMemberDefaultAccess="#form.componentDataMemberAccess#"
                    triggerDataMember="#form.triggerDataMember ?: form.componentImplicitNotation ?: false#"
                    useShadow="#isDefined('form.componentUseVariablesScope') and form.componentUseVariablesScope#"
                    componentDefaultImport="#form.componentAutoImport#"
                    componentLocalSearch="#isDefined('form.componentLocalSearch') and form.componentLocalSearch#"
                    componentPathCache="#isDefined('form.componentUseCachePath') and form.componentUseCachePath#"
                    componentDeepSearch="#isDefined('form.componentDeepSearch') and form.componentDeepSearch EQ true#"
					returnformat="#form.returnformat?:"wddx"#"
						
                    
                    remoteClients="#request.getRemoteClients()#"
                    >
            </cfif>
            
            
            
            
            
			
		
		</cfcase>
	<!--- reset to server setting --->
		<cfcase value="#stText.Buttons.resetServerAdmin#">
			<cfadmin 
				action="updateComponent"
				type="#request.adminType#"
				password="#session["password"&request.adminType]#"
				
				baseComponentTemplate=""
				componentDumpTemplate=""
				componentDataMemberDefaultAccess=""
				triggerDataMember=""
				useShadow=""
                componentPathCache=""
                componentDefaultImport=""
                componentLocalSearch=""
                deepSearch=""
				remoteClients="#request.getRemoteClients()#">
		
		</cfcase>
	</cfswitch>
	<cfcatch>
		<cfset error.message=cfcatch.message>
		<cfset error.detail=cfcatch.Detail>
		<cfset error.cfcatch=cfcatch>
	</cfcatch>
</cftry>


<!--- 
Redirtect to entry --->
<cfif cgi.request_method EQ "POST" and error.message EQ "">
	<cflocation url="#request.self#?action=#url.action#" addtoken="no">
</cfif>


<!--- list all mappings and display necessary edit fields --->


<cfif not hasAccess><cfset noAccess(stText.setting.noAccess)></cfif>
<!--- Error Output --->
<cfset printError(error)>
<cfadmin 
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	action="getPerformanceSettings"
	returnVariable="performanceSettings">


<cfif url.action2 EQ "create">
	<cfinclude template="resources.component.edit.cfm">
<cfelse>
	<cfinclude template="resources.component.list.cfm">
</cfif>