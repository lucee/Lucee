package lucee.debug;

import java.io.File;
import java.nio.file.Paths;

import org.apache.catalina.Context;
import org.apache.catalina.Server;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.Tomcat;

import lucee.loader.util.Util;

public class Main {

	public static final String ARG_HOST = "LUCEE_DEBUG_HOST";
	public static final String ARG_PORT = "LUCEE_DEBUG_PORT";
	public static final String ARG_BASE = "LUCEE_DEBUG_BASE";
	public static final String ARG_WEBXML = "LUCEE_DEBUG_WEBXML";

	public static final String DEF_HOST = "localhost";
	public static final String DEF_PORT = "48888";

	public static void main(String[] args) throws Exception {

		Class<Main> clazz = Main.class;
		String binpath = clazz.getProtectionDomain().getCodeSource().getLocation().getPath();
		String s;

		System.out.println("Lucee is running from binaries at " + binpath);

		s = Util.getSystemPropOrEnvVar(ARG_BASE, "");
		if (s.isEmpty()) {
			s = Paths.get("", "dev/webapp").toAbsolutePath().toString();
		}

		String appBase = (new File(s)).getCanonicalPath().replace('\\', '/');
		String docBase = appBase + "/webroot";

		String webxml = Util.getSystemPropOrEnvVar(ARG_WEBXML, "");
		if (webxml.isEmpty()) {
			s = docBase + "/WEB-INF/web.xml";
			if (new File(s).exists()) {
				webxml = s;
			}
			else {
				s = Paths.get("", "loader/src/main/resources/debug/web.xml").toAbsolutePath().toString();
				if (new File(s).exists()) {
					webxml = s;
				}
			}
		}

		if (webxml.isEmpty()) throw (new IllegalArgumentException("web.xml not found at " + webxml));

		System.out.println("Setting appBase: " + appBase);
		System.out.println("Setting docBase: " + docBase);
		System.out.println("Setting web.xml: " + webxml);

		File f = new File(webxml);

		Tomcat tomcat = new Tomcat();

		tomcat.setBaseDir(appBase);

		s = Util.getSystemPropOrEnvVar(ARG_HOST, DEF_HOST);
		tomcat.setHostname(s);

		s = Util.getSystemPropOrEnvVar(ARG_PORT, DEF_PORT);
		tomcat.setPort(Integer.parseInt(s));

		tomcat.setAddDefaultWebXmlToWebapp(false);

		Context context = tomcat.addWebapp("", docBase);

		context.setAltDDName(webxml);
		context.setLogEffectiveWebXml(true);
		context.setResourceOnlyServlets("CFMLServlet");

		Connector connector = tomcat.getConnector();

		System.out.println(connector);

		tomcat.start();

		Server server = tomcat.getServer();

		server.await();
	}
}
