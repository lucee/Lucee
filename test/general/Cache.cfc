<!--- 
 *
 * Copyright (c) 2015, Lucee Association Switzerland. All rights reserved.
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
 ---><cfscript>
component extends="org.lucee.cfml.test.LuceeTestCase"	{

	// LDEV-7237: since Lucee 9 the default listener type is "modern", so Application.cfm is only
	// executed when the listener type is "mixed" (or "classic"). These tests cover Application.cfm.
	function beforeAll() {
		admin action="getApplicationListener" type="server" password=server.SERVERADMINPASSWORD returnVariable="variables.ldev7237Listener";
		admin action="updateApplicationListener" type="server" password=server.SERVERADMINPASSWORD
			listenerType="mixed" listenerMode=variables.ldev7237Listener.mode applicationPathTimeout=variables.ldev7237Listener.applicationPathTimeout;
	}

	function afterAll() {
		admin action="updateApplicationListener" type="server" password=server.SERVERADMINPASSWORD
			listenerType=variables.ldev7237Listener.type listenerMode=variables.ldev7237Listener.mode applicationPathTimeout=variables.ldev7237Listener.applicationPathTimeout;
	}



	public void function testApplicationCFC1(){
		checkEnv("mixed,modern");
		var uri=createURI("appCFC1/index.cfm");
		local.res=_InternalRequest(template:uri);
		assertEquals("123456",res.filecontent.trim());

		local.res=_InternalRequest(template:uri);
		assertEquals("123456",res.filecontent.trim());
	}

	public void function testApplicationCFC2(){
		checkEnv("mixed,modern");
		var uri=createURI("appCFC2/index.cfm");
		local.res=_InternalRequest(template:uri);
		assertEquals("12",res.filecontent.trim());

		local.res=_InternalRequest(template:uri);
		assertEquals("12",res.filecontent.trim());
	}

	public void function testApplicationCFM1(){
		checkEnv("mixed,classic");
		var uri=createURI("appCFM1/index.cfm");
		local.res=_InternalRequest(template:uri);
		assertEquals("123456",res.filecontent.trim());

		local.res=_InternalRequest(template:uri);
		assertEquals("123456",res.filecontent.trim());
	}

	public void function testApplicationCFM2(){
		checkEnv("mixed,classic");
		var uri=createURI("appCFM2/index.cfm");
		local.res=_InternalRequest(template:uri);
		assertEquals("12",res.filecontent.trim());

		local.res=_InternalRequest(template:uri);
		assertEquals("12",res.filecontent.trim());
	}

	private function checkEnv(list) {

		admin
			action="getApplicationListener"
			type="web"
			password=server.WEBADMINPASSWORD
			returnVariable="local.listener";
		if(!listFindNoCase(list,listener.type)) throw "invalid listenber type ["&listener.type&"], valid types are ["&list&"]";
	}


	private string function createURI(string calledName){
		var baseURI="/test/#listLast(getDirectoryFromPath(getCurrenttemplatepath()),"\/")#/";
		return baseURI&""&calledName;
	}

} 
</cfscript>