<!--- <cfif isDefined("form")>
	<cfinclude template="act/resources.act_mapping.cfm">
</cfif> --->
<cfset error.message="">
<cfset error.detail="">

<!--- 
Defaults --->
<cfparam name="form.mainAction" default="none">
<cfparam name="url.action2" default="list">
<cfparam name="form.subAction" default="none">
<cfparam name="error" default="#struct(message:"",detail:"")#">
<cfadmin 
	action="getMappings"
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	returnVariable="mappings">

<cfadmin 
	action="securityManager"
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	returnVariable="hasAccess"
	secType="mapping"
	secValue="yes">

<cftry>
	<cfswitch expression="#form.mainAction#">
	<!--- UPDATE --->
		<cfcase value="#stText.Buttons.save#">
			<!--- compile all --->
			<cfif form.subAction EQ "#stText.Buttons.compileAll#">
				<cfsetting requesttimeout="3000">		
				<cfset data.virtuals=toArrayFromForm("virtual")>
				<cfset data.stoponerrors=toArrayFromForm("stoponerror")>
				<cfset data.rows=toArrayFromForm("row")>
				
				<cfloop index="idx" from="1" to="#arrayLen(data.virtuals)#">
					<cfif arrayIndexExists(data.rows, idx) and data.virtuals[idx] NEQ "">
						<cfset data.stoponerrors[idx]=(data.stoponerrors[idx]?:false)>
						<cfadmin
							action="compileMapping"
							type="#request.adminType#"
							password="#session["password"&request.adminType]#"
							virtual="#data.virtuals[idx]#"
							stoponerror="#data.stoponerrors[idx]#"
							errorVariable="request.compileErrors"
							remoteClients="#request.getRemoteClients()#">
						<cfset errorContext = "compiling #data.virtuals[idx]#">
						<cfinclude template="resources.mapping.compileError.cfm">
					</cfif>
				</cfloop>
				<cfset mappingsCompiled=true>
			</cfif>
			<!--- downloadArchive --->
			<cfset doDownload=form.subAction EQ stText.Buttons.downloadArchive>
			<cfif doDownload or form.subAction EQ stText.Buttons.addArchive>
				<cfsetting requesttimeout="3000">		
				<cfset data.virtuals=toArrayFromForm("virtual")>
				<cfset data.addCFMLFiles=toArrayFromForm("addCFMLFiles")>
				<cfset data.addNonCFMLFiles=toArrayFromForm("addNonCFMLFiles")>
				<cfset data.rows=toArrayFromForm("row")>
				
				<cfloop index="idx" from="1" to="#arrayLen(data.virtuals)#">
					<cfif arrayIndexExists(data.rows, idx) and data.virtuals[idx] NEQ "">
						<cfset data.addCFMLFiles[idx]=(data.addCFMLFiles[idx]?:false)>
						<cfset data.addNonCFMLFiles[idx]=(data.addNonCFMLFiles[idx]?:false)>
					
						<cfset ext="lar">
						<cfset target=getTempDirectory() & Rand() & "."&ext>
						<cfset filename=data.virtuals[idx]>
						<cfset filename=mid(filename,2,len(filename))>
						<cfif len(filename)>
							<cfset filename="archive-"&filename&"."&ext>
						<cfelse>
							<cfset filename="archive-root."&ext>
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
							action="createArchive"
							type="#request.adminType#"
							password="#session["password"&request.adminType]#"

							file="#target#"
							virtual="#data.virtuals[idx]#"
							addCFMLFiles="#data.addCFMLFiles[idx]#"
							addNonCFMLFiles="#data.addNonCFMLFiles[idx]#"
							append="#not doDownload#"
							errorVariable="request.compileErrors"
							remoteClients="#request.getRemoteClients()#">
						<cfset errorContext = "creating archive. The archive was not created">
						<cfinclude template="resources.mapping.compileError.cfm">
						<!--- download only an archive that was created without errors, otherwise the errors above are shown --->
						<cfset hasCompileErrors = isStruct( request.compileErrors ?: "" ) && structCount( request.compileErrors ) GT 0>
						<cfif doDownload && !hasCompileErrors && fileExists( target )>
							<cfheader name="Content-Disposition" value="inline; filename=#filename#"><!---
							 ---><cfcontent file="#target#" deletefile="yes" type="application/unknow">
						</cfif>
					</cfif>
				</cfloop>
			</cfif>
		<!--- update --->
			<cfif form.subAction EQ "#stText.Buttons.save#">
							
				<cfset data.physicals=toArrayFromForm("physical")>
				<cfset data.virtuals=toArrayFromForm("virtual")>
				<cfset data.archives=toArrayFromForm("archive")>
				<cfset data.primaries=toArrayFromForm("primary")>
				<cfset data.inspects=toArrayFromForm("inspect")>
				<cfset data.inspectTemplateIntervalSlow=toArrayFromForm("inspectTemplateIntervalSlow")>
				<cfset data.inspectTemplateIntervalFast=toArrayFromForm("inspectTemplateIntervalFast")>
				<cfset data.webAccessibles=toArrayFromForm("webAccessible")>
				<cfset data.listenerMode=toArrayFromForm("listenerMode")>
				<cfset data.listenerType=toArrayFromForm("listenerType")>
				<cfset data.rows=toArrayFromForm("row")>

				<cfloop index="idx" from="1" to="#arrayLen(data.virtuals)#">
					<cfif arrayIndexExists(data.rows, idx) and data.virtuals[idx] NEQ "">
						<cfset data.inspects[idx]=data.inspects[idx]?:"">
						<cfset data.webAccessibles[idx]=data.webAccessibles[idx]?:false>
						<cfadmin 
							action="updateMapping"
							type="#request.adminType#"
							password="#session["password"&request.adminType]#"
							virtual="#data.virtuals[idx]#"
							physical="#data.physicals[idx]#"
							archive="#data.archives[idx]#"
							primary="#data.primaries[idx]#"
							inspect="#data.inspects[idx]#"
							inspectTemplateIntervalSlow="#data.inspectTemplateIntervalSlow[idx]#"
							inspectTemplateIntervalFast="#data.inspectTemplateIntervalFast[idx]#"
							webAccessible="#data.webAccessibles[idx]#"
							listenerMode="#data.listenerMode[idx]#"
							listenerType="#data.listenerType[idx]#"
							remoteClients="#request.getRemoteClients()#">
						
					</cfif>
				</cfloop>
		<!--- delete --->
			<cfelseif form.subAction EQ "#stText.Buttons.Delete#">
				<cfset data.virtuals=toArrayFromForm("virtual")>
				<cfset data.rows=toArrayFromForm("row")>
				
				<cfloop index="idx" from="1" to="#arrayLen(data.virtuals)#">
					<cfif arrayIndexExists(data.rows, idx) and data.virtuals[idx] NEQ "">
						<cfadmin 
							action="removeMapping"
							type="#request.adminType#"
							password="#session["password"&request.adminType]#"
							virtual="#data.virtuals[idx]#"
							remoteClients="#request.getRemoteClients()#">
					</cfif>
				</cfloop>
			</cfif>
		</cfcase>
	</cfswitch>
	<cfcatch>
		<cfset error.message=cfcatch.message>
		<cfset error.detail=cfcatch.Detail>
	</cfcatch>
</cftry>

<!---
Redirtect to entry --->
<cfif cgi.request_method EQ "POST" and error.message EQ "" and not (structKeyExists(request, "compileErrors") and structCount(request.compileErrors) GT 0)>
	<!--- <cfif isDefined("url.action2")>
		<cfif isDefined("url.virtual")>
			<cflocation url="#request.self#?action=#url.action#&action2=#url.action2#&virtual=#url.virtual#" addtoken="no">
		</cfif>
		<cflocation url="#request.self#?action=#url.action#&action2=#url.action2#" addtoken="no">
	</cfif> --->
	<!--- LDEV-4364 pass the compile result on to the redirected page, so a refresh doesn't compile again --->
	<cfset redirectURL="#request.self#?action=#url.action#">
	<cfif mappingsCompiled?:false>
		<cfset redirectURL&="&compiled=true">
	</cfif>
	<cflocation url="#redirectURL#" addtoken="no">
</cfif>

<cfif isBoolean(url.compiled?:"") && url.compiled>
	<cfoutput><div class="message">#stText.Mappings.compileSuccess#</div></cfoutput>
</cfif>

<!--- 
Error Output--->
<cfif error.message NEQ "">
<cfoutput><span class="CheckError">
#replace(error.message,chr(10),'<br />','all')#
#replace(error.detail,chr(10),'<br />','all')#
</span><br><br></cfoutput>
</cfif>

<cfadmin 
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	action="getPerformanceSettings"
	returnVariable="performanceSettings">

<cfif url.action2 EQ "create">
	<cfinclude template="resources.mappings.edit.cfm">
<cfelse>
	<cfinclude template="resources.mappings.list.cfm">
</cfif>