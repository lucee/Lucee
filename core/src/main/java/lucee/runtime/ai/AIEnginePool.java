package lucee.runtime.ai;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import lucee.commons.lang.ExceptionUtil;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigPro;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.PageException;

public final class AIEnginePool {

	private Map<String, AIEngine> instances = new ConcurrentHashMap<>();

	public AIEngine getEngine(Config config, String name) throws PageException {
		// get existing instance
		AIEngine aie = instances.get(name);
		if (aie != null) return aie;

		// loading new instance
		ConfigPro cpro = (ConfigPro) config;
		String key = name.toLowerCase();
		aie = cpro.getAIEngine(key);
		if (aie == null) {
			String error = cpro.getAIEngineErrors().get(key);
			if (error != null) {
				// fail at source: replay the recorded init error, named, unmasked, chained
				ApplicationException ae = new ApplicationException(error);
				Exception cause = cpro.getAIEngineError(key);
				if (cause != null) ExceptionUtil.initCauseEL(ae, cause);
				throw ae;
			}
			throw new ApplicationException(ExceptionUtil.similarKeyMessage(cpro.getAIEngineNames(), name, "source", "sources", "ai pool", true));
		}
		instances.put(name, aie);
		return aie;
	}

	public void flushEngine(String name) {
		instances.remove(name);
	}

}