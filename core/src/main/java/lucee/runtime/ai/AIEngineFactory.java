package lucee.runtime.ai;

import java.lang.ref.SoftReference;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.osgi.framework.BundleException;

import lucee.commons.digest.HashUtil;
import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.commons.lang.ClassException;
import lucee.commons.lang.ClassUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigFactoryImpl;
import lucee.runtime.config.ConfigPro;
import lucee.runtime.config.Prop;
import lucee.runtime.config.PropFactory;
import lucee.runtime.db.ClassDefinition;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.PageException;
import lucee.runtime.op.Caster;
import lucee.runtime.type.Array;
import lucee.runtime.type.ArrayImpl;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.util.KeyConstants;

public final class AIEngineFactory implements PropFactory<AIEngine> {

	private static final Map<String, SoftReference<AIEngine>> instances = new ConcurrentHashMap<>();
	private static AIEngineFactory instance;

	public static String createId(ClassDefinition<? extends AIEngine> cd, Struct properties, String name, String _default) {
		Key[] keys = properties.keys();
		Arrays.sort(keys, new Comparator<Key>() {
			@Override
			public int compare(Key k1, Key k2) {
				return k1.getUpperString().compareTo(k2.getUpperString());
			}
		});

		StringBuilder sb = new StringBuilder()

				.append(name).append(';')

				.append(_default).append(';')

				.append(cd.toString()).append(';');

		for (Key k: keys) {
			sb.append(k).append(':').append(properties.get(k, "")).append(';');
		}
		return HashUtil.create64BitHashAsString(sb.toString());
	}

	public static AIEngineFactory getInstance() {
		if (instance == null) {
			instance = new AIEngineFactory();
		}
		return instance;
	}

	public static AIEngine getInstance(Config config, String name, Struct data) throws PageException, ClassException, BundleException {

		ClassDefinition<AIEngine> cd;
		try {
			cd = ConfigFactoryImpl.getClassDefinition(config, data, "", config.getIdentification());
		}
		catch (PageException e) {
			ApplicationException ae = new ApplicationException("AI connection [" + name + "] " + e.getMessage());
			ExceptionUtil.initCauseEL(ae, e);
			throw ae;
		}
		if (cd.hasClass()) {

			Struct custom = Caster.toStruct(data.get(KeyConstants._custom, null), null);
			if (custom == null) custom = Caster.toStruct(data.get(KeyConstants._properties, null), null);
			if (custom == null) custom = Caster.toStruct(data.get(KeyConstants._arguments, null), null);
			String _default = Caster.toString(data.get(KeyConstants._default, null), null);
			return getInstance(config, cd, custom, name, _default);
		}
		throw new ApplicationException("AI connection [" + name + "] has no class defined");
	}

	private static AIEngine getInstance(Config config, ClassDefinition<? extends AIEngine> cd, Struct properties, String name, String _default)
			throws PageException, ClassException, BundleException {
		String id = createId(cd, properties, name, _default);
		AIEngine aie = getExistingInstance(id, null);
		if (aie != null) return aie;

		try {
			aie = (AIEngine) ClassUtil.loadInstance(cd.getClazz());
			LogUtil.logx(config, Log.LEVEL_TRACE, "ai-factory", "create AI instance [" + cd.toString() + "]", "ai", "application");
			if (aie instanceof AIEngineSupport) ((AIEngineSupport) aie).setConfig(config);
			aie.init(cd, properties, name, _default, id);
		}
		catch (Exception e) {
			ExceptionUtil.rethrowIfNecessary(e);
			ApplicationException ae = new ApplicationException("AI connection [" + name + "] " + (e.getMessage() != null ? e.getMessage() : e.getClass().getName()));
			ExceptionUtil.initCauseEL(ae, e);
			throw ae;
		}
		instances.put(id, new SoftReference<AIEngine>(aie));
		return aie;
	}

	public static AIEngine getExistingInstance(String id, AIEngine defaultValue) {
		AIEngine aie;
		SoftReference<AIEngine> ref = instances.get(id);
		if (ref != null) {
			aie = ref.get();
			if (aie != null) return aie;
		}

		return defaultValue;
	}

	@Override
	public AIEngine evaluate(Config config, String name, Object val, short source) throws PageException {
		try {
			return getInstance(config, name, Caster.toStruct(val));
		}
		catch (Exception e) {
			ExceptionUtil.rethrowIfNecessary(e);
			ConfigFactoryImpl.log(config, e);
			((ConfigPro) config).recordAIEngineError(name, e.getMessage() != null ? e.getMessage() : e.getClass().getName(), e);
			return null;
		}
	}

	@Override
	public Struct schema(Prop<AIEngine> prop) {
		Struct sct = new StructImpl(Struct.TYPE_LINKED);
		sct.setEL(KeyConstants._type, "object");
		sct.setEL(KeyConstants._description, "Defines a Lucee AI Engine connection.");

		Struct properties = new StructImpl(Struct.TYPE_LINKED);
		sct.setEL(KeyConstants._properties, properties);

		// 1. ClassDefinition (No prefix used here as keys are "class", "bundleName", etc.)
		PropFactory.appendClassDefinitionProps(properties, "");

		// 2. custom (The dynamic configuration block)
		Struct custom = new StructImpl(Struct.TYPE_LINKED);
		custom.setEL(KeyConstants._type, "object");
		custom.setEL(KeyConstants._description, "Engine-specific parameters (e.g. model, temperature, apiKey).");
		custom.setEL(KeyImpl.init("additionalProperties"), true);

		Struct customProps = new StructImpl(Struct.TYPE_LINKED);
		customProps.setEL(AITokenLimits.MAX_TOKENS_PER_SESSION,
				PropFactory.createSimple("integer", "Maximum number of tokens a session may use. Further requests are refused (or logged) once it is reached. 0 or empty means no limit."));
		customProps.setEL(AITokenLimits.MAX_TOKENS_PER_REQUEST,
				PropFactory.createSimple("integer", "Maximum number of tokens of a single request. Limits the output of the provider and refuses (or logs) requests that are already as big as the limit. 0 or empty means no limit."));
		customProps.setEL(AITokenLimits.TOKEN_LIMIT_ACTION, PropFactory.createSimple("string", "What to do when a limit is reached: throw (default) or log."));
		customProps.setEL(AITokenLimits.TOKEN_WARNING_THRESHOLD,
				PropFactory.createSimple("number", "Fraction (0-1) of maxTokensPerSession at which a warning is written to the ai log, once per session."));
		custom.setEL(KeyConstants._properties, customProps);

		properties.setEL(KeyConstants._custom, custom);

		// 3. default
		properties.setEL(KeyConstants._default, PropFactory.createSimple("string", "Optional label for this engine instance."));

		// Required
		Array required = new ArrayImpl();
		required.appendEL("class");
		sct.setEL(KeyImpl.init("required"), required);

		return sct;
	}

	@Override
	public Object resolvedValue(AIEngine defaultValue) {
		return defaultValue;
	}
}
