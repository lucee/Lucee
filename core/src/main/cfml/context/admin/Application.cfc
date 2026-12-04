<!--- 
 * Copyright (c) 2014, the Railo Company Ltd. All rights reserved.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either 
 * version 2.1 of the License, or (at your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public 
 * License along with this library.  If not, see <http://www.gnu.org/licenses/>.
 * 
 ---><cfcomponent><cfscript>

this.name="webadmin#server.lucee.version#";
this.clientmanagement="no";
this.clientstorage="file"; 
this.scriptprotect="all";
this.sessionmanagement="yes";
this.sessionStorage="memory";
this.sessiontimeout="#createTimeSpan(0,0,30,0)#";
this.setclientcookies="yes";
this.setdomaincookies="no"; 
this.applicationtimeout="#createTimeSpan(1,0,0,0)#";
this.localmode=false;
this.web.charset="utf-8";
this.sessionCookie.httpOnly = true; // prevent access to session cookies from javascript
this.sessionCookie.sameSite = "strict";
this.sessionCookie.path = getContextFolderPath();  // the admin is always in a folder nested two directories deep, the session cookie covers the parent folder so the docs next to the admin can see the admin login
this.tag.cookie.sameSite = "strict";
this.tag.cookie.path = getAppFolderPath();
this.tag.cookie.httpOnly = true; // prevent access to session cookies from javascript
this.searchImplicitScopes = false;
this.searchResults = false;
this.security.limitEvaluation = true;
this.monitoring.showDebug=false;
this.monitoring.showDoc=false;
this.monitoring.showMetric=false;
this.monitoring.showTest=false;
this.nullSupport=false;

this.xmlFeatures = {
	externalGeneralEntities: false,
	secure: true,
	disallowDoctypeDecl: true
};

request.singleMode=getApplicationSettings().singleContext;
if(request.singleMode) request.adminType="server";
public function onRequestStart() {
	// if not logged in, we only allow access to admin|web|server[.cfm]
	if(!structKeyExists(session, "passwordWeb") && !structKeyExists(session, "passwordServer")){
		var path=cgi.request_url;
		var index=find("?", path);
		if(index > 0) {
			path=mid(path,1,index-1);
		}
		
		if(find(";", path)) {
			writeLog(text="The Lucee Admin bad path [#path#]", type="error", log="application");
			cfsetting(show:false);
			cfheader(statuscode="404" statustext="Invalid access");
			cfcontent(reset="true");
			abort;
		}
		
		var fileName=listLast(cgi.script_name,"/");
		if(fileName!="admin.cfm" && fileName!="web.cfm" && fileName!="server.cfm" && fileName!="index.cfm" && fileName!="restart.cfm") {
			writeLog(text="Lucee Admin request to restricted file [#filename#] before login", type="error", log="application");
			cfsetting(show:false);
			cfheader(statuscode="404" statustext="Invalid access");
			cfcontent(reset="true");
			abort;
		}
	}
}

public function onApplicationStart(){
	if(structKeyExists(server.system.environment,"LUCEE_ADMIN_ENABLED") && server.system.environment.LUCEE_ADMIN_ENABLED EQ false){
		writeLog(text="The Lucee Admin is disabled by [LUCEE_ADMIN_ENABLED]", type="error", log="application");
		cfheader(statuscode="404" statustext="Invalid access");
		abort;
	}
}

private function getContextFolderPath() cachedwithin="request"{
	var folder = listToArray( cgi.SCRIPT_NAME , "/" );
	return "/#folder[1]#/";
}

private function getAppFolderPath() cachedwithin="request"{
	var folder = listToArray( cgi.SCRIPT_NAME , "/" );
	return "/#folder[1]#/#folder[2]#/";
}

</cfscript></cfcomponent>
