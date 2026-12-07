<cfscript>
	current.label = "Lucee " & server.lucee.version & " - " & current.label;
	error.message="";
	error.detail="";
	if(isNull(form.mainAction)) form.mainAction="none";

	stText.Overview.aiFeatures = "AI features"
	stText.Overview.updates = "Updates"

	stText.Overview.skill = "AI Skill"
	stText.Overview.skillDescShort = "Machine-readable skill file for AI assistants (Claude, etc.) — always up to date with the latest Lucee documentation."
	stText.Overview.skillUrl = "https://docs.lucee.org/lucee.skill"

	stText.Overview.mcp = "Lucee MCP Server"
	stText.Overview.mcpDescShort = "Model Context Protocol (MCP) server for Lucee — connect AI assistants (Claude, Cursor, etc.) to Lucee documentation and tools."
	stText.Overview.mcpUrl = "https://mcp.lucee-services.com"

	stText.Overview.skillDesc = "A machine-readable skill file for AI assistants (Claude, ChatGPT, etc.) that gives them 
            deep knowledge of Lucee. It includes a full recipe index covering configuration, caching, 
            datasources, threading, Docker, ORM, extensions, AI integration, and more — plus direct 
            links to technical specs for APIs, class names, and function signatures. 
            Automatically updated whenever new documentation is added.
            Copy the URL into your AI assistant's custom instructions or system prompt 
            to get accurate, Lucee-specific answers.";


</cfscript>

<cftry>
	<cfswitch expression="#form.mainAction#">
	<!--- UPDATE Label --->
		<cfcase value="#stText.Buttons.Update#">
			<cfset data.label=toArrayFromForm("label")>
			<cfset data.hash=toArrayFromForm("hash")>

			<cfloop index="idx" from="1" to="#arrayLen(data.label)#">
				<cfif len(trim(data.label[idx]))>
                	<cfadmin
                    action="updateLabel"
                    type="#request.adminType#"
                    password="#session["password"&request.adminType]#"

                    label="#data.label[idx]#"
                    hash="#data.hash[idx]#">
                 </cfif>
            </cfloop>
		</cfcase>
	<!--- UPDATE API Key --->
		<cfcase value="#stText.Buttons.OK#">
			<cfadmin
                    action="updateApiKey"
                    type="#request.adminType#"
                    password="#session["password"&request.adminType]#"
                    key="#trim(form.apiKey)#">
		</cfcase>
	</cfswitch>
	<cfcatch>

		<cfset error.message=cfcatch.message>
		<cfset error.detail=cfcatch.Detail>
		<cfset error.cfcatch=cfcatch>
	</cfcatch>
</cftry>
<!---
Redirect to entry --->
<cfif cgi.request_method EQ "POST" and error.message EQ "" and form.mainAction NEQ "none">
	<cflocation url="#request.self#" addtoken="no">
</cfif>
<cfscript>
function checkServletEnv() {
	try {
		var pc=getPageContext();
		var factory=pc.getCFMLFactory();
		var servlet=factory.getServlet();
		var servletName=servlet.getClass().getName();
	}
	// in case direct java access is disabled
	catch(e) {
		return;
	}
	
	if("lucee.loader.servlet.javax.HttpServletJakarta" == servletName) {
		return "Lucee is running in Java EE/javax compatibility mode. For optimal performance, consider upgrading your server to a Jakarta EE environment (Tomcat 10, Jetty 11, Undertow 3.0, Payara 6, WildFly 30). While compatibility mode works, native Jakarta EE support offers better performance and future compatibility.";
	}
	
	if("lucee.loader.servlet.CFMLServlet" == servletName) {
		return "The deprecated [lucee.loader.servlet.CFMLServlet] is being used. Please configure your web server to use [lucee.loader.servlet.javax.CFMLServlet] for Java EE/javax environments or [lucee.loader.servlet.jakarta.CFMLServlet] for Jakarta EE environments instead.";
	}
}
function formatUptime( required date startTime, required struct txt ) {
	var total = max( 0, dateDiff( "n", arguments.startTime, now() ) );
	var days = int( total / 1440 );
	var hours = int( ( total mod 1440 ) / 60 );
	var minutes = total mod 60;
	if ( days > 0 ) return days & " " & ( days == 1 ? txt.uptimeDay : txt.uptimeDays ) & ", " & hours & " " & ( hours == 1 ? txt.uptimeHour : txt.uptimeHours );
	if ( hours > 0 ) return hours & " " & ( hours == 1 ? txt.uptimeHour : txt.uptimeHours ) & ", " & minutes & " " & ( minutes == 1 ? txt.uptimeMinute : txt.uptimeMinutes );
	if ( minutes > 0 ) return minutes & " " & ( minutes == 1 ? txt.uptimeMinute : txt.uptimeMinutes );
	return txt.uptimeLessThanMinute;
}
msg=checkServletEnv();
</cfscript>
<cfif not isNull(msg)>
<div class="warning nofocus">
	<cfoutput>#msg#</cfoutput>
</div>
</cfif>
<cfset lucee_version = "UNKNOWN">
<cfinclude template="version.cfm">


<!---
Error Output --->
<cfset printError(error)>

<cfhtmlbody>
    <script src="../res/js/echarts-all.js.cfm" type="text/javascript"></script>
    <script type="text/javascript">
    	var chartTimer;
    	var chartPollInterval = 5000; // regular delay between polls
    	var chartPollMaxInterval = 60000; // upper limit for the delay while polls keep failing
    	var chartPollFailures = 0; // consecutive failed polls
    	labels={'heap':"Heap",'nonheap':"Non-Heap",'cpuSystem':"Whole System",'cpuProcess':"Lucee Process"};
		// LDEV-6794: the next poll is always scheduled, whether the current one worked or not,
		// otherwise a single failed poll stops the charts for good. Failures back off modestly.
		function scheduleNextRequest(){
			if (chartTimer === null) // set to null when navigating away from the overview page
				return;
			var delay = Math.min(chartPollInterval * Math.pow(2, chartPollFailures), chartPollMaxInterval);
			chartTimer = setTimeout(requestData, delay);
		}
		function requestData(){
			jQuery.ajax({
				type: "POST",
				<cfoutput>url: "./#request.self#?action=chartAjax",</cfoutput>
				error: function(jqXHR, textStatus, errorThrown){
					chartPollFailures++;
					console.warn("admin overview: chart update failed (" + textStatus + (errorThrown ? ": " + errorThrown : "") + "), retrying");
					scheduleNextRequest();
				},
				success: function(result){
				try {
					if (typeof result !== 'object' || result === null){
						// e.g. the login page after the session expired
						chartPollFailures++;
						console.warn("admin overview: chart update returned an unexpected response, retrying");
						return;
					}
					var arr =["heap","nonheap"];
					$.each(arr,function(index,chrt){
						window["series_"+chrt] = window[chrt+"Chart"].series[0].data; //*charts*.series[0].data
						window["series_"+chrt].push(result[chrt].PUSED); // push the value into series[0].data
						window[chrt+"Chart"].series[0].data = window["series_"+chrt];
						if(window[chrt+"Chart"].series[0].data.length > 60){
						window[chrt+"Chart"].series[0].data.shift(); //shift the array
						}
						window[chrt+"Chart"].xAxis[0].data.push(new Date().toLocaleTimeString()); // current time
						if(window[chrt+"Chart"].xAxis[0].data.length > 60){
						window[chrt+"Chart"].xAxis[0].data.shift(); //shift the Time value
						}
						window[chrt].setOption(window[chrt+"Chart"]); // passed the data into the chats
						var stats = result[chrt];
						$('#' +chrt +'-label').text( stats.PUSED + "%, " + stats.USED + "Mb / " + stats.MAX + "Mb" );
					});
					var arr2 =["cpuSystem"];
					$.each(arr2,function(index,chrt){
						cpuSystemSeries1 = cpuSystemChartOption.series[0].data; //*charts*.series[0].data
						cpuSystemSeries1.push(result["cpuSystem"]); // push the value into series[0].data
						cpuSystemSeries2 = cpuSystemChartOption.series[1].data; //*charts*.series[0].data
						cpuSystemSeries2.push(result["cpuProcess"]); // push the value into series[0].data
						cpuSystemChartOption.series[0].data = cpuSystemSeries1;
						cpuSystemChartOption.series[1].data = cpuSystemSeries2;
						if(cpuSystemChartOption.series[0].data.length > 60){
							cpuSystemChartOption.series[0].data.shift(); //shift the array
						}
						if(cpuSystemChartOption.series[1].data.length > 60){
							cpuSystemChartOption.series[1].data.shift(); //shift the array
						}
						cpuSystemChartOption.xAxis[0].data.push(new Date().toLocaleTimeString()); // current time
						if(cpuSystemChartOption.xAxis[0].data.length > 60){
						cpuSystemChartOption.xAxis[0].data.shift(); //shift the Time value
						}
						window[chrt].setOption(cpuSystemChartOption); // passed the data into the chats
					});
					chartPollFailures = 0;
				}
				finally {
					scheduleNextRequest();
				}
				}
			})
		}
		var dDate=[new Date().toLocaleTimeString()]; // current time


		// intialize charts
		$.each(["heap","nonheap"], function(i, data){
			window[data] = echarts.init(document.getElementById(data),'macarons'); // intialize echarts
			window[data+"Chart"] = {
				backgroundColor: ["#ffffff"],
				tooltip : {'trigger':'axis',
					formatter : function (params) {
						return params[0].seriesName + ": " + params[0].value + "%" + '<br>' +params[0].name ;
					}
				},

				color: ["<cfoutput>#request.adminType EQ "server" ? '##3399CC': '##BF4F36'#</cfoutput>"],
				grid : {
					width: '82%',
					height: '65%',
					x:'30px',
					y:'25px'
				},
				xAxis : [{
					'type':'category',
					'boundaryGap' : false,
					'data':[0]
				}],
				yAxis : [{
					'type':'value',
					'min':'0',
					'max':'100',
					'splitNumber': 2
				}],
				series : [
					{
					'name': labels[data] +' Memory',
					'type':'line',
					smooth:true,
					itemStyle: {normal: {areaStyle: {type: 'default'}}},
					'data': [0]
					}
				]
			}; // data
			window[data].setOption(window[data+"Chart"]); // passed the data into the chats
		});

		var cpuSystem = echarts.init(document.getElementById('cpuSystem'),'macarons'); // intialize echarts
		var cpuSystemChartOption = {
			backgroundColor: ["#ffffff"],
			tooltip : {'trigger':'axis',
				formatter : function (params) {
					var series2 = "";
					if(params.length == 2) {
						series2 =  params[1].seriesName + ": "+ params[1].value + "%" + '<br>' +params[0].name;
					}
					return params[0].seriesName + ": " + params[0].value + "%" + '<br>'  + series2;
				}
			},
			legend: {
				data:['System CPU', 'Lucee CPU']
			},

			color: ["<cfoutput>#request.adminType EQ "server" ? '##3399CC': '##BF4F36'#</cfoutput>", "<cfoutput>#request.adminType EQ "server" ? '##BF4F36': '##3399CC'#</cfoutput>"],
			grid : {
				width: '82%',
				height: '65%',
				x:'30px',
				y:'25px'
			},
			xAxis : [{
				'type':'category',
				'boundaryGap' : false,
				'data':[0]
			}],
			yAxis : [{
				'type':'value',
				'min':'0',
				'max':'100',
				'splitNumber': 2
			}],
			series : [
				{
				'name': 'System CPU',
				'type':'line',
				smooth:true,
				itemStyle: {normal: {areaStyle: {type: 'default'}}},
				'data': [0]
				},
				{
				'name': 'Lucee CPU',
				'type':'line',
				smooth:true,
				itemStyle: {normal: {areaStyle: {type: 'default'}}},
				'data': [0]
				}

			]
		}; // data
		// console.log(cpuSystemChartOption);
		cpuSystem.setOption(cpuSystemChartOption); // passed the data into the chats
        requestData();
    </script>
</cfhtmlbody>

<cfset total=query(
	name:["Total"],
	type:[""],
	used:[server.java.totalMemory-server.java.freeMemory],
	max:[server.java.totalMemory],
	init:[0]
)>
<cfoutput>
	<div class="pageintro">
		#stText.Overview.introdesc[request.adminType]#
	</div>
	<cfinclude template="adminAINavigation.cfm">
	<cfset overviewHasRemoteClientUsage = structKeyExists(request, "hasRemoteClientUsage") ? request.hasRemoteClientUsage : false>
	<cfset overviewNavIndex = adminAIBuildNavigationIndex(
		navigation,
		stText,
		request,
		isRestricted,
		hasScheduler,
		overviewHasRemoteClientUsage,
		isLuceneInstalled()
	)>
	<cfset request.adminAINavIndex = overviewNavIndex>
	




	<cfadmin
		action="getInfo"
		type="#request.adminType#"
		password="#session["password"&request.adminType]#"
		returnVariable="info">
	<cfadmin
		action="getAPIKey"
		type="#request.adminType#"
		password="#session["password"&request.adminType]#"
		returnVariable="apiKey">

<cfadmin
	action="getCompilerSettings"
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	returnVariable="compiler">


<cfadmin
	action="getScope"
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	returnVariable="scope">

<cfadmin
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	action="getPerformanceSettings"
	returnVariable="performance">

<cfadmin
	action="getContexts"
	type="#request.adminType#"
	password="#session["password"&request.adminType]#"
	returnVariable="contexts">
<cfadmin
    action="getExtensions"
    type="server"
    returnVariable="docsServer">
<cfadmin
    action="getExtensions"
    type="web"
    returnVariable="docsWeb">

	<cfif request.adminType EQ "server">
		<cfset names=StructKeyArray(info.servlets)>
		<cfif len(names) and !ArrayContainsNoCase(names,"Rest",true)>
			<div class="warning nofocus">
				#stText.Overview.warning.warningMsg# 
			</div>
		</cfif>
		<cfif getJavaVersion() LT 8>
			<div class="warning nofocus">
				#stText.Overview.warning.JavaVersion# #server.java.version# #stText.Overview.warning.JavaVersionNotSupport#
				<cfif getJavaVersion() EQ 7>
					#stText.Overview.warning.Java7NotSupport# 
				</cfif>
			</div>
		</cfif>
	</cfif>

	<cfset systemInfo=GetSystemMetrics()>


	<!--- installed libs --->
	<cfif request.adminType EQ "web" or request.singlemode >	
		<cfadmin
			action="getTLDs"
			type="#request.adminType#"
			password="#session["password"&request.adminType]#"
			returnVariable="tlds">
		<cfadmin
			action="getFLDs"
			type="#request.adminType#"
			password="#session["password"&request.adminType]#"
			returnVariable="flds">

		<cfif isQuery(tlds)>
			<cfset tlds=listToArray(valueList(tlds.displayname))>
		</cfif>
		<cfif isQuery(flds)>
			<cfset flds=listToArray(valueList(flds.displayname))>
		</cfif>
	</cfif>
	<div class="okay collapsible-banner-box" tabindex="0">
		<div class="collapsible-banner-panel">
			<div class="collapsible-banner-summary">#stText.Overview.aiFeatures#</div>
			<div class="collapsible-banner-body">
				<h4>#stText.Overview.skill#</h4>
				<div class="comment">#stText.Overview.skillDescShort#</div>
				<a href="#stText.Overview.skillUrl#" target="_blank" rel="noopener" class="longwords" style="text-decoration:underline">#stText.Overview.skillUrl#</a>
				<h4 style="margin-top:1em">#stText.Overview.mcp#</h4>
				<div class="comment">#stText.Overview.mcpDescShort#</div>
				<a href="#stText.Overview.mcpUrl#" target="_blank" rel="noopener" class="longwords" style="text-decoration:underline">#stText.Overview.mcpUrl#</a>
			</div>
		</div>
	</div>
	<div id="updateInfoBox" class="error collapsible-banner-box" tabindex="0" style="display:none">
		<div class="collapsible-banner-panel">
			<div class="collapsible-banner-summary">#stText.Overview.updates#</div>
			<div class="collapsible-banner-body">
				<div id="updateInfoDesc"></div>
			</div>
		</div>
	</div>
	<cfhtmlbody>
		<script type="text/javascript">
			$( function() {
				$('##updateInfoDesc').load('?action=update&adminType=#request.admintype#', function(response) {
					if ($.trim(response) !== '') {
						$('##updateInfoBox').show();
					}
				});
			} );
		</script>
	</cfhtmlbody>
	<table style="width:100%">
		<tr>
			<td valign="top" colspan="3">
				<h2>#stText.setting.info#</h2>
			<table width="100%"><tr><td>
				<!--- Memory --->
				<table class="maintbl">
					<tbody>
						<tr>
							<th colspan="2" scope="row">
								<h3>#stText.setting.memory#</h3>
								#stText.setting.memoryDesc#
							</th>
						</tr>
						<tr>
							<td width="50%"><b>#stText.Overview.pool['HEAP']#</b> <span id="heap-label" style="padding-left:10px;"></span>
								<div id="heap" style="min-width: 100px; height: 150px; margin: 0 auto;"></div>
								
							</td>
							<td width="50%"><b>#stText.Overview.pool['NON_HEAP']#</b><span id="nonheap-label" style="padding-left:10px;"></span><br>
								<div id="nonheap" style="min-width: 100px; height: 150px; margin: 0 auto;"></div>
								
							</td>
						</tr>

					</tbody>
				</table>
				
				<!--- CPU --->
				<table class="maintbl">
					<tbody>
							<tr>
								<th colspan="2" scope="row">
									<h3>#stText.setting.cpu#</h3>
									#stText.setting.cpuDesc#
								</th>
							</tr>
							<tr>
								<td width="50%"><b>#stText.setting.cpuSystem#</b>
									<div id="cpuSystem" style="min-width: 100px; height: 150px; margin: 0 auto;"></div>
								</td>
							</tr>

					</tbody>
				</table>
				<br>
				<!--- Scopes --->
				<table class="maintbl">
					<tbody>
						<tr>
							<th rowspan="3" scope="row" style="width:50%">
								<h3>#stText.setting.scopes#</h3>
								#stText.setting.scopesDesc#
							</th>
							<td style="width:35%"><b>#stText.setting.scopeApplication#</b></td>
							<td align="right" style="width:15%">#systemInfo.applicationContextCount#</td>
						</tr>
						<tr>
							<td><b>#stText.setting.scopeSession#</b></td>
							<td align="right">#systemInfo.sessionCount#</td>
						</tr>
						<tr>
							<td><b>#stText.setting.scopeClient#</b></td>
							<td align="right">#systemInfo.clientCount#</td>
						</tr>

					</tbody>
				</table>
				<!--- Requests/Threads ---->
				<table class="maintbl">
					<tbody>

						<tr>
							<th rowspan="3" scope="row" style="width:50%">
								<h3>#stText.setting.request#</h3>
								#stText.setting.requestDesc#
							</th>
							<td style="width:35%"><b>#stText.setting.req#</b></td>
							<cfset nbr=systemInfo.activeRequests>
							<td align="right" <cfif nbr GTE 50> style="color:##cc0000"</cfif>>#nbr#</td>
						</tr>
						<tr>
							<td><b>#stText.setting.queued#</b></td>
							<cfset nbr=systemInfo.queueRequests>
							<td align="right" <cfif nbr GTE 20> style="color:##cc0000"</cfif>>#nbr#</td>
						</tr>
						<tr>
							<td><b>#stText.setting.thread#</b></td>
							<cfset nbr=systemInfo.activeThreads>
							<td align="right" <cfif nbr GTE 50> style="color:##cc0000"</cfif>>#nbr#</td>
						</tr>

					</tbody>
				</table>
				<!--- Datasource ---->
				<table class="maintbl">
					<tbody>
						<tr>
							<th scope="row" style="width:50%" rowspan="2">
								<h3>#stText.setting.datasource#</h3>
								#stText.setting.datasourceDesc#
							</th>
							<cfset nbr=systemInfo.activeDatasourceConnections>
							<td style="width:35%"><b>#stText.Settings.active#</b></td>
							<td align="right" <cfif nbr GTE 50> style="color:##cc0000"</cfif>>#nbr#</td>
						</tr>
						<tr>
							<cfset nbr=systemInfo.idleDatasourceConnections>
							<td style="width:35%"><b>#stText.Settings.idle#</b></td>
							<td align="right" <cfif nbr GTE 50> style="color:##cc0000"</cfif>>#nbr#</td>
						</tr>
					</tbody>
				</table>
				<!--- Tasks ---->
				<table class="maintbl">
					<tbody>

						<tr>
							<th rowspan="2" scope="row" style="width:50%">
								<h3>#stText.setting.task#</h3>
								#stText.setting.taskDesc#
							</th>
							<td style="width:35%"><b>#stText.setting.taskOpen#</b></td>
							<cfset nbr=systemInfo.tasksOpen>
							<td align="right" <cfif nbr GTE 50> style="color:##cc0000"</cfif>>#nbr#</td>
						</tr>
						<tr>
							<td><b>#stText.setting.taskClose#</b></td>
							<cfset nbr=systemInfo.tasksClosed>
							<td align="right" <cfif nbr GTE 20> style="color:##cc0000"</cfif>>#nbr#</td>
						</tr>

					</tbody>
				</table>
				</td></tr></table>
			</td>
		</tr>


		<cfadmin
		action="getMinVersion"
		type="#request.adminType#"
		password="#session["password"&request.adminType]#"
		returnVariable="minVersion">
		<tr>
			<td valign="top" colspan="3">
				<br>
				<!--- Info --->
				<h2>#stText.Overview.Info#</h2>
				<table width="100%">
				<tr>
					<td width="50%">
						<table class="maintbl">
							<tbody>

								<tr>
									<th scope="row">#stText.Overview.Version#</th>
									<td>Lucee #server.lucee.version#</td>
								</tr>
								<tr>
									<th scope="row">#stText.Overview.VersionName#</th>
									<td><a href="#server.lucee.versionNameExplanation#" target="_blank">#server.lucee.versionName#</a></td>
								</tr>
								<tr>
									<th nowrap="nowrap" scope="row">#stText.Overview.ReleaseDate#</th>
									<td>#lsDateFormat(server.lucee['release-date'])#</td>
								</tr>
								<tr>
									<th nowrap="nowrap" scope="row">#stText.Overview.serverStarted#</th>
									<td>#lsDateFormat(systemInfo.startTime)# #lsTimeFormat(systemInfo.startTime)# (#formatUptime(systemInfo.startTime, stText.Overview)#)</td>
								</tr>
								<cfif request.singleMode or request.adminType EQ "web">
								<tr>
									<th nowrap="nowrap" scope="row">#stText.Overview.label#</th>
									<td>#encodeForHTML(info.label?:"")#</td>
								</tr>
								</cfif>

								<cfif request.singlemode or  request.adminType EQ "web">
								<tr>
									<th nowrap="nowrap" scope="row">#stText.Overview.InstalledTLs#</th>
									<td>
										<cfloop index="idx" from="1" to="#arrayLen(tlds)#">
											- #tlds[idx]# <!--- ( #iif(tlds[idx].type EQ "cfml",de('lucee'),de('jsp'))# ) ---><br>
										</cfloop>
									</td>
								</tr>
								</cfif>
								<cfif request.singlemode or request.adminType EQ "web">
								<tr>
									<th nowrap="nowrap" scope="row">#stText.Overview.InstalledFLs#</th>
									<td>
										<cfloop index="idx" from="1" to="#arrayLen(flds)#">
											- #flds[idx]#<br>
										</cfloop>
									</td>
								</tr>
								</cfif>

							</tbody>
						</table>
					</td>
					<td width="50%">
						<table class="maintbl">
							<tbody>
								<tr>
									<th scope="row">#stText.Overview.remote_addr#</th>
									<td>#cgi.remote_addr#</td>
								</tr>
								<tr>
									<th scope="row">Loader Version</th>
									<td>#minversion#</td>
								</tr>
								<tr>
									<th scope="row">#stText.overview.servletContainer#</th>
									<td>#server.servlet.name#</td>
								</tr>
								<tr>
									<th scope="row">Java</th>
									<td>
										<!--- <cfset serverNow=createObject('java','java.util.Date')> --->
										#server.java.version# (#server.java.vendor#)<cfif structKeyExists(server.java,"archModel")> #server.java.archModel#bit</cfif>
									</td>
								</tr>
								<tr>
									<th scope="row">#stText.Overview.server_name#</th>
									<td>#cgi.server_name#</td>
								</tr>
								<tr>
									<th scope="row">#stText.Overview.OS#</th>
									<td>#server.OS.Name# (#server.OS.Version#)<cfif structKeyExists(server.os,"archModel")> #server.os.archModel#bit</cfif></td>
								</tr>
								<tr>
									<th scope="row">Architecture</th>
									<td>
									<cfif StructKeyExists(server.os,"archModel") and StructKeyExists(server.java,"archModel")>
									<cfif server.os.archModel NEQ server.java.archModel>OS #server.os.archModel#bit/JRE #server.java.archModel#bit<cfelse>#server.os.archModel#bit</cfif>
									</cfif>
									</td>
								</tr>
								<cfif request.singleMode or request.adminType EQ "web">
									<tr>
										<th scope="row">#stText.Overview.hash#</th>
										<td>#encodeForHTML(info.hash?:"")#</td>
									</tr>
								</cfif>

							</tbody>
						</table>
					</td>
				</tr>
				<tr>
					<td width="50%">
						<table class="maintbl">
							<tbody>
								<tr>
									<th scope="row">#stText.setting.inspectTemplate#</th>
									<td <cfif performance.inspectTemplate EQ "always">style="color:##cc0000"</cfif>>
										<cfif performance.inspectTemplate EQ "never">
											#stText.setting.inspectTemplateNever#
										<cfelseif performance.inspectTemplate EQ "once">
											#stText.setting.inspectTemplateOnce#
										<cfelseif performance.inspectTemplate EQ "always">
											#stText.setting.inspectTemplateAlways#
										<cfelseif performance.inspectTemplate EQ "auto">
											#stText.setting.inspectTemplateAuto#
										</cfif>
									</td>
								</tr>
								<tr>
									<th scope="row">#stText.setting.dotNotation#</th>
									<td <cfif compiler.DotNotationUpperCase>style="color:##cc0000"</cfif>>
										<cfif compiler.DotNotationUpperCase>#stText.setting.dotNotationUpperCase#<cfelse>#stText.setting.dotNotationOriginalCase#</cfif>
									</td>
								</tr>
							</tbody>
						</table>
					</td>
					<td width="50%">
						<table class="maintbl">
							<tbody>
								<tr>
									<th scope="row">#stText.compiler.nullSupport#</th>
									<td <cfif !compiler.nullSupport>style="color:##cc0000"</cfif>>
										<cfif compiler.nullSupport>
											#stText.compiler.nullSupportFull#
										<cfelse>
											#stText.compiler.nullSupportPartial#
										</cfif>
								</td>
								</tr>
							<tr>
								<th scope="row">#stText.Scopes.LocalMode#</th>
								<td <cfif scope.localMode EQ "classic">style="color:##cc0000"</cfif>>
									<cfif scope.localMode EQ "modern">#stText.Scopes.LocalModeModern#<cfelse>#stText.Scopes.LocalModeClassic#</cfif>
								</td>
							</tr>
							</tbody>
						</table>
					</td>
				</tr>

				<tr>
					<td colspan="2">
						<table class="maintbl">
							<tbody>
								<tr>
								</tr>
								<tr>
									<th scope="row">#stText.Overview.config#</th>
									<td>#info.config#</td>
								</tr>
								<cfif !isNull(info.root)>
								<tr>
									<th scope="row">#stText.Overview.webroot#</th>
									<td>#info.root?:''#</td>
								</tr>
								</cfif>
							</tbody>
						</table>
					</td>
				</tr>
				</table>
			</td>
		</tr>




		<tr>
			<td colspan="3">
				<br>
				<!--- Resources 
				<h2>#stText.Overview.resources#</h2>--->
				<table class="maintbl">
					<tbody>
						<!--- Lucee AI Skill --->
						<tr>
							<td>
								<a href="https://docs.lucee.org/lucee.skill" target="_blank">#stText.Overview.skill#</a>
								<div class="comment">#stText.Overview.skillDesc#</div>
							</td>
						</tr>
						<!--- Prof Support --->
						<tr>
							<td>
								<a href="https://lucee.org/support.html" target="_blank">#stText.Overview.Professional#</a>
								<div class="comment">#stText.Overview.ProfessionalDesc#</div>
							</td>
						</tr>
						<!--- Doc --->
						<tr>
							<td>
								<a href="https://docs.lucee.org" target="_blank">#stText.Overview.onlineDocsLink#</a>
								<div class="comment">#stText.Overview.onlineDocsDesc#</div>
							</td>
						</tr>
						<!--- Reference --->
						<tr>
							<td>
								<cfif Listfind(valueList(docsServer.name),"Lucee Documentation") eq 0 && Listfind(valueList(docsWeb.name),"Lucee Documentation") eq 0>
									<a href="#cgi.script_name#?action=ext.applications" title="#stText.overview.installDocsLink#">
										#stText.overview.installDocsLink#</a>
								<cfelse>
									<a href="../doc/index.cfm" target="_blank">#stText.Overview.localRefLink#</a>
								</cfif>
								<div class="comment">#stText.Overview.localRefDesc#</div>
							</td>
						</tr>
						<!--- Mailing List --->
						<tr>
							<td>
								<a href="https://dev.lucee.org/" target="_blank">#stText.Overview.Mailinglist#</a>
								<div class="comment">#stText.Overview.MailinglistDesc#</div>
							</td>
						</tr>
						<!--- Jira --->
						<tr>
							<td>
								<a href="http://issues.lucee.org/" target="_blank">#stText.Overview.issueTracker#</a>
								<div class="comment">#stText.Overview.issueTrackerDesc#</div>
							</td>
						</tr>
						<!--- Blog --->
						<tr>
							<td>
								<a href="http://blog.lucee.org" target="_blank">#stText.Overview.blog#</a>
								<div class="comment">#stText.Overview.blogDesc#</div>
							</td>
						</tr>
						<!--- X (formerly Twitter) --->
						<tr>
							<td>
								<a href="https://x.com/lucee_server" target="_blank">#stText.Overview.twitter#</a>
								<div class="comment">#stText.Overview.twitterDesc#</div>
							</td>
						</tr>
					</tbody>
				</table>
			</td>
		</tr>
	</table>

	<cfif request.admintype EQ "server">

		<h2>#stText.Overview.contexts.title#</h2>
		<div class="itemintro">
			#stText.Overview.contexts.desc# 
		</div>
		<cfformClassic onerror="customError" action="#request.self#" method="post">
			<table class="maintbl">
				<thead>
					<tr>
						<th width="15%">#stText.Overview.contexts.label#</th>
						<th width="25%">#stText.Overview.contexts.url#</th>
						<th width="30%">#stText.Overview.contexts.webroot#</th>
						<th width="30%">#stText.Overview.contexts.config_file#</th>
					</tr>
				</thead>
				<tbody>
					<cfset rst=contexts>
					<cfloop query="contexts">
						<tr>
							<td>
								<input type="hidden" name="hash_#rst.currentrow#" value="#rst.hash#"/>
								<input type="text" style="width:99%" name="label_#rst.currentrow#" value="#encodeForHTMLAttribute(rst.label)#"/>
							</td>
							<td><cfif len(rst.url)><a target="_blank" href="#rst.url#/lucee/admin/web.cfm">#rst.url#</a></cfif></td>
							<td>#rst.path#</td>
							<td>#rst.config_file#</td>
						</tr>

						<cfset filesThreshold = 100000>
						<cfif ( contexts.clientElements GT filesThreshold ) || ( contexts.sessionElements GT filesThreshold )>

							<tr>
								<td colspan="4" style="background-color:##FCC;" align="center">
									Warning:
									<cfif ( contexts.clientElements GT filesThreshold )>
										<b>#numberFormat( contexts.clientElements, "," )#</b> Client files
									</cfif>
									<cfif ( contexts.sessionElements GT filesThreshold )>
										<b>#numberFormat( contexts.sessionElements, "," )#</b> Session files
									</cfif>
								</td>
							</tr>
						</cfif>
					</cfloop>
				</tbody>
				<tfoot>
					<tr>
						<td colspan="4">
							<input class="button submit" type="submit" name="mainAction" value="#stText.Buttons.Update#">
							<input class="button reset" type="reset" name="cancel" value="#stText.Buttons.Cancel#">
						</td>
					</tr>
				</tfoot>
			</table>
		</cfformClassic>
	</cfif>
</cfoutput>
<cfscript>
	function getJavaVersion() {
		var verArr=listToArray(server.java.version,'.');
		if(verArr[1]>2) {
			return verArr[1];
		} else if (verArr.len() GT 1) {
			return verArr[2];
		} else {
		    return val(server.java.version);
		}
	}
</cfscript>
