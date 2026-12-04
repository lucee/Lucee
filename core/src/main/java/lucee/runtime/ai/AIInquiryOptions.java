package lucee.runtime.ai;

import lucee.runtime.PageContext;
import lucee.runtime.exp.FunctionException;
import lucee.runtime.exp.PageException;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.UDF;
import lucee.runtime.type.util.KeyConstants;

/**
 * The options of a single inquiryAISession call, passed as a struct in the 3rd argument. They apply to that call only, the
 * session keeps its own settings.
 */
public final class AIInquiryOptions {

	private static final String FUNCTION = "InquiryAISession";
	private static final Key LISTENER = KeyImpl.init("listener");
	private static final Key MAX_TOKENS = KeyImpl.init("maxTokens");
	private static final String SUPPORTED = "listener, model, temperature, maxTokens";

	private final UDF listener;
	private final String model;
	private final Double temperature;
	private final long maxTokens;

	private AIInquiryOptions(UDF listener, String model, Double temperature, long maxTokens) {
		this.listener = listener;
		this.model = model;
		this.temperature = temperature;
		this.maxTokens = maxTokens;
	}

	/**
	 * reads the options from the struct used as 3rd argument of inquiryAISession
	 */
	public static AIInquiryOptions toOptions(PageContext pc, Struct sct) throws PageException {
		UDF listener = null;
		String model = null;
		Double temperature = null;
		long maxTokens = 0L;

		Object o;
		for (Key key: sct.keys()) {
			o = sct.get(key, null);
			if (o == null) continue;

			if (key.equals(LISTENER)) {
				listener = Caster.toFunction(o, null);
				if (listener == null) throw new FunctionException(pc, FUNCTION, 3, "options", "the option [listener] has to be a function");
			}
			else if (key.equals(KeyConstants._model)) {
				model = toModel(pc, o);
			}
			else if (key.equals(KeyConstants._temperature)) {
				double d = Decision.isNumber(o) ? Caster.toDoubleValue(o, false, Double.NaN) : Double.NaN;
				if (Double.isNaN(d) || d < 0D || d > 1D) {
					throw new FunctionException(pc, FUNCTION, 3, "options", "the option [temperature] has to be a number between 0.0 and 1.0 (inclusive), now it is [" + o + "]");
				}
				temperature = d;
			}
			else if (key.equals(MAX_TOKENS)) {
				double d = Decision.isNumber(o) ? Caster.toDoubleValue(o, false, Double.NaN) : Double.NaN;
				if (Double.isNaN(d) || d < 1D || d != Math.floor(d)) {
					throw new FunctionException(pc, FUNCTION, 3, "options", "the option [maxTokens] has to be a positive whole number, now it is [" + o + "]");
				}
				maxTokens = (long) d;
			}
			else {
				throw new FunctionException(pc, FUNCTION, 3, "options", "the option [" + key.getString() + "] is not supported, the supported options are [" + SUPPORTED + "]");
			}
		}
		return new AIInquiryOptions(listener, model, temperature, maxTokens);
	}

	private static String toModel(PageContext pc, Object o) throws PageException {
		String model = Caster.toString(o, null);
		if (model != null) model = model.trim();
		if (model == null || model.isEmpty() || model.length() > 200) {
			throw new FunctionException(pc, FUNCTION, 3, "options", "the option [model] has to be a model name of the AI connection, now it is [" + o + "]");
		}
		// the model is part of the request (for some providers part of the URL), so only characters of a model name are accepted
		char c;
		for (int i = 0; i < model.length(); i++) {
			c = model.charAt(i);
			if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '-' || c == '_' || c == ':' || c == '/' || c == '@' || c == '+') continue;
			throw new FunctionException(pc, FUNCTION, 3, "options", "the option [model] contains the character [" + c + "], which is not allowed in a model name");
		}
		return model;
	}

	public UDF getListener() {
		return listener;
	}

	/** the model for this call, null to use the model of the connection */
	public String getModel() {
		return model;
	}

	/** the temperature for this call, null to use the one of the session */
	public Double getTemperature() {
		return temperature;
	}

	/** the maximum number of tokens of the answer for this call, 0 to use the default */
	public long getMaxTokens() {
		return maxTokens;
	}

	/** true if the options change anything of the request, the listener alone does not */
	public boolean hasRequestOptions() {
		return model != null || temperature != null || maxTokens > 0L;
	}
}
