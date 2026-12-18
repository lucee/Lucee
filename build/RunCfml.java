import java.nio.file.Files;
import java.nio.file.Paths;

import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;

/**
 * LDEV-7140 runs a CFML script with the Lucee that is on the classpath (the freshly built target/classes of the build), the
 * build needs a running Lucee to create the archives. Started as a Java source file: java -cp [classpath] -D... build/RunCfml.java [script]
 *
 * The exit code is 0 when the script ran, 1 when it threw. The engine is reset at the end (what CFMLServlet.destroy does), without it the
 * threads of the OSGi extension (Felix) keep the JVM alive.
 */
public class RunCfml {

	public static void main(String[] args) {
		int exitCode = 0;
		try {
			ScriptEngine engine = new ScriptEngineManager().getEngineByName("CFML");
			if (engine == null) throw new IllegalStateException("no script engine [CFML] found, is Lucee in the classpath?");
			engine.eval(new String(Files.readAllBytes(Paths.get(args[0])), "UTF-8"));
		}
		catch (Throwable t) {
			t.printStackTrace();
			exitCode = 1;
		}
		finally {
			try {
				lucee.loader.engine.CFMLEngineFactory.getInstance().reset();
			}
			catch (Throwable t) {
				t.printStackTrace();
			}
		}
		System.exit(exitCode);
	}
}
