package lucee.runtime.ai;

import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import lucee.commons.io.log.LogUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.StringUtil;
import lucee.commons.net.HTTPUtil;
import lucee.runtime.db.ClassDefinition;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.PageException;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.Struct;

public abstract class AIEngineSupport implements AIEngine {

	public static final String DEFAULT_USERAGENT = "Lucee (AI Request)";
	private String id;
	private ClassDefinition<? extends AIEngine> cd;
	private Struct properties;
	private String name;
	private String _default;

	@Override
	public AIEngine init(ClassDefinition<? extends AIEngine> cd, Struct properties, String name, String _default, String id) throws PageException {
		this.cd = cd;
		this.properties = properties;
		this.name = name;
		this._default = _default;
		this.id = id;
		return this;
	}

	@Override
	public String getDefault() {
		return _default;
	}

	@Override
	public String getName() {
		return name;
	}

	@Override
	public ClassDefinition<? extends AIEngine> getClassDefinition() {
		return cd;
	}

	@Override
	public Struct getProperties() {
		return properties;
	}

	public final AISession createSession(String inialMessage) throws PageException {
		return createSession(inialMessage, null, -1, -1D, -1, -1);
	}

	public final AISession createSession(String inialMessage, Conversation[] history) throws PageException {
		return createSession(inialMessage, history, -1, -1D, -1, -1);
	}

	@Override
	public String getId() {
		return id;
	}

	public static void log(Exception e) {
		LogUtil.log("ai", "ai", e);
	}

	public static URL checkUrl(String url) throws ApplicationException {
		try {
			return HTTPUtil.toURL(url, HTTPUtil.ENCODED_AUTO);
		}
		catch (Exception e) {
			ApplicationException ae = new ApplicationException("property [url]: [" + url + "] is not a valid URL");
			ExceptionUtil.initCauseEL(ae, e);
			throw ae;
		}
	}

	public static void checkCharset(String charset) throws ApplicationException {
		try {
			if (!Charset.isSupported(charset))
				throw new ApplicationException("property [charset]: [" + charset + "] is not supported");
		}
		catch (IllegalCharsetNameException e) {
			ApplicationException ae = new ApplicationException("property [charset]: [" + charset + "] is not supported");
			ExceptionUtil.initCauseEL(ae, e);
			throw ae;
		}
	}

	public static Double checkTemperature(Object value) throws ApplicationException {
		if (value == null || StringUtil.isEmpty(Caster.toString(value, null), true)) return null;
		if (!Decision.isNumber(value))
			throw new ApplicationException("property [temperature] should be a number between 0 and 1, was [" + value + "]");
		Double temperature = Caster.toDouble(value, null);
		if (temperature < 0D || temperature > 1D)
			throw new ApplicationException("property [temperature] should be a number between 0 and 1, was [" + temperature + "]");
		return temperature;
	}

	@Override
	public List<AIModel> getModels(List<AIModel> defaultValue) {
		try {
			return getModels();
		}
		catch (Exception e) {
			return defaultValue;
		}
	}

	protected static Map<String, String> toHeaders(Struct struct) throws PageException {
		if (struct == null || struct.isEmpty()) {
			return new HashMap<>();
		}
		Map<String, String> map = new HashMap<>();
		Iterator<Entry<Key, Object>> it = struct.entryIterator();
		Entry<Key, Object> e;
		while (it.hasNext()) {
			e = it.next();
			map.put(e.getKey().getString(), Caster.toString(e.getValue()));
		}

		return map;
	}
}
