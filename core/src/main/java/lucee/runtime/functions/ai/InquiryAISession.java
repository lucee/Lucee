package lucee.runtime.functions.ai;

import java.util.List;

import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.runtime.Component;
import lucee.runtime.PageContext;
import lucee.runtime.ai.AISession;
import lucee.runtime.ai.AIInquiryOptions;
import lucee.runtime.ai.AISessionMultipart;
import lucee.runtime.ai.AISessionSupport;
import lucee.runtime.ai.AIUtil;
import lucee.runtime.ai.ComplexAnswer;
import lucee.runtime.ai.Part;
import lucee.runtime.ai.PartImpl;
import lucee.runtime.ai.Response;
import lucee.runtime.ai.UDFAIResponseListener;
import lucee.runtime.exp.CasterException;
import lucee.runtime.exp.FunctionException;
import lucee.runtime.exp.PageException;
import lucee.runtime.ext.function.BIF;
import lucee.runtime.op.Caster;
import lucee.runtime.op.Decision;
import lucee.runtime.type.Struct;
import lucee.runtime.type.UDF;

/**
 * implementation of the Function arrayAppend
 */
public final class InquiryAISession extends BIF {

	private static final long serialVersionUID = 4034033693139930644L;

	@Override
	public Object invoke(PageContext pc, Object[] args) throws PageException {
		if (args.length < 2 || args.length > 3) throw new FunctionException(pc, "InquiryAISession", 2, 3, args.length);

		Object oSession = args[0];
		if (!(oSession instanceof AISession)) {
			throw new CasterException(oSession, AISession.class);
		}
		AISession ais = (AISession) oSession;

		// 3rd argument, a listener or a struct with the listener and the options of this call (LDEV-7087)
		UDF listener = null;
		AIInquiryOptions options = null;
		if (args.length > 2) {
			Object o = args[2];
			if (!(o instanceof UDF) && o instanceof Struct && !(o instanceof Component)) {
				options = AIInquiryOptions.toOptions(pc, (Struct) o);
				listener = options.getListener();
			}
			else listener = Caster.toFunction(o);
		}

		if (options != null && options.hasRequestOptions()) {
			if (!(ais instanceof AISessionSupport)) {
				throw new FunctionException(pc, "InquiryAISession", 3, "options", "the AI session of type [" + ais.getClass().getName()
						+ "] does not support the options model, temperature and maxTokens, only a listener can be passed");
			}
			((AISessionSupport) ais).setCallOptions(options);
			try {
				return inquire(pc, ais, args[1], listener);
			}
			finally {
				((AISessionSupport) ais).setCallOptions(null);
			}
		}
		return inquire(pc, ais, args[1], listener);
	}

	private Object inquire(PageContext pc, AISession ais, Object oQuestion, UDF listener) throws PageException {
		Response rsp = null;

		// simple string question
		if (Decision.isString(oQuestion)) {
			String question = Caster.toString(oQuestion);

			LogUtil.logx(pc.getConfig(), Log.LEVEL_INFO, "ai",
					"Submitting question to AI endpoint [" + ais.getEngine().getName() + "] from type [" + ais.getEngine().getLabel() + "]", "ai", "application");
			LogUtil.logx(pc.getConfig(), Log.LEVEL_DEBUG, "ai", "Submitting question to AI endpoint [" + ais.getEngine().getName() + "] from type ["
					+ ais.getEngine().getLabel() + "] with the following content: [" + question + "]", "ai", "application");

			if (listener != null) rsp = ais.inquiry(question, new UDFAIResponseListener(pc, listener));
			else rsp = ais.inquiry(question);
		}
		// multipart questions
		else if (Decision.isArray(oQuestion)) {
			List<Part> parts = PartImpl.toParts(pc, Caster.toNativeArray(oQuestion));

			LogUtil.logx(pc.getConfig(), Log.LEVEL_INFO, "ai",
					"Submitting question to AI endpoint [" + ais.getEngine().getName() + "] from type [" + ais.getEngine().getLabel() + "]", "ai", "application");
			LogUtil.logx(pc.getConfig(), Log.LEVEL_DEBUG, "ai", "Submitting question to AI endpoint [" + ais.getEngine().getName() + "] from type ["
					+ ais.getEngine().getLabel() + "] with the following texts: [" + AIUtil.extractTextFromParts(parts) + "]", "ai", "application");

			if (listener != null) rsp = AISessionMultipart.toAISessionMultipart(ais).inquiry(parts, new UDFAIResponseListener(pc, listener));
			else rsp = AISessionMultipart.toAISessionMultipart(ais).inquiry(parts);
		}
		else throw new FunctionException(pc, "inquiryAISession", 2, "question", "the question has to be a string or an array");

		return extractAnswer(rsp);
	}

	private Object extractAnswer(Response rsp) {
		if (rsp == null) return null;

		List<Part> answers = rsp.getAnswers();
		if (AIUtil.isTextOnly(answers)) return AIUtil.extractStringAnswer(rsp);

		return new ComplexAnswer(rsp);
	}

	public static String extractStringAnswer(Response rsp) {
		return AIUtil.extractStringAnswer(rsp);
	}
}