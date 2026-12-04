/**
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
 */ 
component {

	if ( !isDocEnabled() ) {
		cfsetting( showDebugOutput=false );
		cfheader( statuscode="404", statustext="Not Found" );
		cfcontent( reset=true );
		abort;
	}

	this.name="luceedoc_#server.lucee.version#";
	this.clientmanagement="no";
	this.clientstorage="file"; 
	this.scriptprotect="all";
	// assets do not need a session, the pages only use it for the language of the labels
	this.sessionmanagement=!isAssetRequest();
	this.sessionStorage="memory";
	this.sessiontimeout="#createTimeSpan(0,0,5,0)#";
	this.sessionCookie.httpOnly = true;
	this.sessionCookie.sameSite = "strict";
	this.sessionCookie.path = getDocFolderPath();
	this.setclientcookies="yes";
	this.setdomaincookies="no"; 
	this.applicationtimeout="#createTimeSpan(1,0,0,0)#";
	this.localmode="update";
	this.web.charset="utf-8";

	variables.isDebug = true;		// ATTN: set to false for production!
	variables.componentCacheTimeout = 60000;


	function onApplicationStart() {

		Application.objects.utils = new DocUtils();
		Application.objects.missingTemplateHandler = new StaticResourceProvider();
	}


	function onRequestStart( target ) {

		if ( isAssetRequest() ) return;

		param name="cookie.lucee_admin_lang" default="en";
		Session.lucee_admin_lang = cookie.lucee_admin_lang;

		param name="URL.item"   default="";
		param name="URL.format" default="html";
		// the admin labels (text.cfm) read request.adminType, the admin only has a server type
		param name="request.adminType" default="server";

		// the component list is only needed by the components page
		if ( listLast( cgi.script_name, "/" ) == "components.cfm" ) {
			request.componentDetails = getComponentDetails( isAdminLoggedIn() );
		}
	}

	function onMissingTemplate( target ) {

		if ( variables.isDebug )	onApplicationStart();		// disable cache for debug/develop

		Application.objects.missingTemplateHandler.onMissingTemplate( target );
	}

	// Private functions
	private boolean function isDocEnabled() {
		var enabled = createObject( "java", "lucee.commons.io.SystemUtil" ).getSystemPropOrEnvVar( "lucee.admin.enabled", "true" );
		return !isBoolean( enabled ) || enabled;
	}

	private boolean function isAssetRequest() cachedwithin="request" {
		return findNoCase( "/assets/", cgi.script_name ) > 0;
	}

	private string function getDocFolderPath() cachedwithin="request" {
		var folder = listToArray( cgi.script_name, "/" );
		if ( folder.len() < 3 ) return "/";
		return "/#folder[1]#/#folder[2]#/";
	}

	/**
	 * true if the caller is logged into the Lucee Administrator, checked against the session of the admin application
	 */
	private boolean function isAdminLoggedIn() {
		try {
			var pc = getPageContext();
			var adminAppName = "webadmin" & server.lucee.version;
			var sessions = [];

			var cookies = pc.getHttpServletRequest().getCookies();
			if ( !isNull( cookies ) ) {
				var scopeContext = pc.getCFMLFactory().getScopeContext();
				var cfids = {};
				for ( var c in cookies ) {
					if ( c.getName() == "cfid" && !structKeyExists( cfids, c.getValue() ) ) {
						cfids[ c.getValue() ] = true;
						var s = scopeContext.getExistingCFSessionScope( adminAppName, c.getValue() );
						if ( !isNull( s ) && !s.isExpired() ) arrayAppend( sessions, s );
					}
				}
			}
			var httpSession = pc.getHttpServletRequest().getSession( false );
			if ( !isNull( httpSession ) ) {
				var js = httpSession.getAttribute( adminAppName );
				if ( !isNull( js ) && !js.isExpired() ) arrayAppend( sessions, js );
			}

			for ( var s in sessions ) {
				for ( var type in [ "server" ] ) {
					if ( !structKeyExists( s, "password" & type ) ) continue;
					try {
						admin action="connect" type="#type#" password="#s[ 'password' & type ]#";
						return true;
					}
					catch ( e ) {}
				}
			}
		}
		catch ( e ) {}
		return false;
	}

	/**
	 * without an admin login only Lucee's own packages (org.lucee.cfml) are listed, the lists are cached for a short time
	 */
	private struct function getComponentDetails( required boolean all ) {
		var key = arguments.all ? "all" : "lucee";
		var cache = application.componentDetailsCache ?: {};
		if ( structKeyExists( cache, key ) && ( getTickCount() - cache[ key ].created ) < variables.componentCacheTimeout ) {
			return cache[ key ].data;
		}
		lock name="luceedoc_componentDetails_#key#" type="exclusive" timeout=30 {
			cache = application.componentDetailsCache ?: {};
			if ( structKeyExists( cache, key ) && ( getTickCount() - cache[ key ].created ) < variables.componentCacheTimeout ) {
				return cache[ key ].data;
			}
			var data = buildComponentDetails( arguments.all );
			cache[ key ] = { created: getTickCount(), data: data };
			application.componentDetailsCache = cache;
			return data;
		}
	}

	private struct function buildComponentDetails( required boolean all ) {
		var details = {};
		try {
			details.pack = getPackages( arguments.all ? "" : "org.lucee.cfml" );
		}
		catch ( e ) {
			details.pack = [ "org.lucee.cfml" ];
		}

		arraySort( details.pack, "textnocase" );
		details.cfcs = [];
		for ( var index = details.pack.len(); index > 0; index-- ) {
			var currPack = details.pack[ index ];
			try {
				var tmpComponents = ComponentListPackage( currPack );
			}
			catch ( e ) {
				arrayDeleteAt( details.pack, index );
				continue;
			}

			for ( var i = 1; i <= tmpComponents.len(); i++ ) {
				tmpComponents[ i ] = currPack & "." & tmpComponents[ i ];
			}
			if ( tmpComponents.len() == 0 ) {
				arrayDeleteAt( details.pack, index );
				continue;
			}
			else arrayAppend( details.cfcs, tmpComponents, true );
		}
		arraySort( details.cfcs, "textnocase" );
		return details;
	}

	function toPackage(required string root,required string path) localmode=true {
		path=replace(path,root,'');// TODO make this better
		path=ListCompact(path,'\/');
		path=replace(path,'\','.','all');
		path=replace(path,'/','.','all');
		return path;
	}
	function getPackages( string basePackage="" ) localmode=true {
		pc=getPageContext();
		config=pc.getConfig();
		mappings=config.getComponentMappings();

		sct={};
		for(m in mappings) {
			if(isNull(m.getPhysical())) continue;
			root=m.getPhysical().getAbsolutePath();
			path=root;
			if(len(arguments.basePackage)) {
				base=m.getPhysical().getRealResource(replace(arguments.basePackage,'.','/','all'));
				if(!base.isDirectory()) continue;
				path=base.getAbsolutePath();
			}
			directory
				recurse=true
				type="file"
				action="list"
				directory=path
				name="list";
			loop query=list {
				if(list.type=='file'){
					p=toPackage(root,list.directory);
					if(p.isEmpty()) continue;
					sct[p]='';
				}
			}
		}
		arr=[];
		loop struct=sct index='k' {
			arrayAppend(arr,k);
		}
		return arr;
	}

}
