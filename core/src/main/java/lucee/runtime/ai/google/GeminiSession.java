package lucee.runtime.ai.google;

import java.nio.charset.StandardCharsets;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URL;
import java.util.Iterator;
import java.util.List;
import java.util.Map.Entry;


import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.commons.lang.StringUtil;
import lucee.commons.lang.mimetype.MimeType;
import lucee.loader.util.Util;
import lucee.commons.net.http.HTTPEngine;
import lucee.commons.net.http.HTTPRequest;
import lucee.commons.net.http.HTTPResponse;
import lucee.runtime.ai.AIListenerCancelException;
import lucee.runtime.ai.AIResponseListener;
import lucee.runtime.ai.AISessionSupport;
import lucee.runtime.ai.AITokenLimits;
import lucee.runtime.ai.AIUtil;
import lucee.runtime.ai.Conversation;
import lucee.runtime.ai.ConversationImpl;
import lucee.runtime.ai.Part;
import lucee.runtime.ai.RequestSupport;
import lucee.runtime.ai.Response;
import lucee.runtime.converter.JSONConverter;
import lucee.runtime.converter.JSONDateFormat;
import lucee.runtime.exp.ApplicationException;
import lucee.runtime.exp.PageException;
import lucee.runtime.interpreter.JSONExpressionInterpreter;
import lucee.runtime.listener.SerializationSettings;
import lucee.runtime.op.Caster;
import lucee.runtime.type.Array;
import lucee.runtime.type.ArrayImpl;
import lucee.runtime.type.Collection.Key;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.util.KeyConstants;

public final class GeminiSession extends AISessionSupport {
	private static final String PROVIDER = "gcp.gemini";
	private GeminiEngine geminiEngine;
	private String systemMessage;

	public GeminiSession(GeminiEngine engine, String systemMessage, Conversation[] history, int limit, double temp, int connectTimeout, int socketTimeout) {
		super(engine, history, limit, temp, connectTimeout, socketTimeout);
		this.geminiEngine = engine;
		this.systemMessage = systemMessage;
	}

	@Override
	public Response inquiry(String message, AIResponseListener listener) throws PageException {
		checkTokenLimits();
		long start = System.nanoTime();
		try {
			Struct root = beforePromptSent(PROVIDER, geminiEngine.getModel(), listener != null, buildRequestRoot(message, null));
			return executeRequest(root, message, null, listener, start);
		}
		catch (AIListenerCancelException e) {
			throw e.getPageException();
		}
		catch (Exception e) {
			AIUtil.addFailedInquiry(this, PROVIDER, geminiEngine.getModel(), start, listener != null, e);
			throw Caster.toPageException(e);
		}
	}

	@Override
	public Response inquiry(List<Part> parts, AIResponseListener listener) throws PageException {
		checkTokenLimits();
		long start = System.nanoTime();
		try {
			Struct root = beforePromptSent(PROVIDER, geminiEngine.getModel(), listener != null, buildRequestRoot(null, parts));
			return executeRequest(root, null, parts, listener, start);
		}
		catch (AIListenerCancelException e) {
			throw e.getPageException();
		}
		catch (Exception e) {
			AIUtil.addFailedInquiry(this, PROVIDER, geminiEngine.getModel(), start, listener != null, e);
			throw Caster.toPageException(e);
		}
	}

	private Struct buildRequestRoot(String message, List<Part> parts) throws PageException {
		Struct root = new StructImpl(StructImpl.TYPE_LINKED);
		Array contents = new ArrayImpl();
		root.set(KeyConstants._contents, contents);
		Struct generationConfig = null;

		// Add generationConfig
		if (geminiEngine.generationConfig != null) {
			generationConfig = (Struct) geminiEngine.generationConfig.duplicate(true);
		}

		// Add temperature
		Double temperature = getTemperature();
		if (temperature != null) {
			if (generationConfig == null) generationConfig = new StructImpl();
			generationConfig.set(KeyConstants._temperature, temperature);
		}

		// maxTokensPerRequest also limits the answer, LDEV-6528
		long maxPerRequest = AITokenLimits.get(geminiEngine).getMaxTokensPerRequest();
		if (maxPerRequest > 0L && (generationConfig == null || !generationConfig.containsKey("maxOutputTokens"))) {
			if (generationConfig == null) generationConfig = new StructImpl();
			generationConfig.set("maxOutputTokens", maxPerRequest);
		}

		// generationConfig
		if (generationConfig != null) root.set("generationConfig", generationConfig);

		// Add system message
		if (!StringUtil.isEmpty(systemMessage, true)) {
			contents.append(createParts("user", systemMessage, null));
		}

		// Add history
		for (Conversation c: getHistoryAsList()) {
			if (c.getRequest().isMultiPart()) contents.append(createParts("user", null, c.getRequest().getQuestions()));
			else contents.append(createParts("user", c.getRequest().getQuestion(), null));
			contents.append(createParts("model", AIUtil.extractStringAnswer(c.getResponse()), null));
		}

		// Add current message/parts
		if (parts != null) {
			contents.append(createParts("user", null, parts));
		}
		else if (message != null) {
			contents.append(createParts("user", message, null));
		}
		else {
			throw new ApplicationException("you need to define parts or a message");
		}

		// custom
		if (geminiEngine.custom != null && !geminiEngine.custom.isEmpty()) {
			Iterator<Entry<Key, Object>> it = geminiEngine.custom.entryIterator();
			Entry<Key, Object> e;
			while (it.hasNext()) {
				e = it.next();
				if (!root.containsKey(e.getKey())) {
					root.set(e.getKey(), e.getValue());
				}
			}
		}
		return root;
	}

	private Response executeRequest(Struct root, String messageText, List<Part> parts, AIResponseListener listener, long start) throws Exception {
		URL url = geminiEngine.toURL(geminiEngine.baseURL, GeminiEngine.CHAT, listener != null ? GeminiEngine.TYPE_STREAM : GeminiEngine.TYPE_REG);
		HTTPRequest post = AISessionSupport.newRequest(HTTPRequest.POST, url);
		post.setHeader("Content-Type", AIUtil.createJsonContentType(geminiEngine.charset));

		// custom headers
		if (geminiEngine.headers != null) {
			for (Entry<String, String> e: geminiEngine.headers.entrySet()) {
				post.setHeader(e.getKey(), e.getValue());
			}
		}

		JSONConverter json = new JSONConverter(true, StandardCharsets.UTF_8, JSONDateFormat.PATTERN_CF, false);
		String str = json.serialize(null, root, SerializationSettings.SERIALIZE_AS_COLUMN, Boolean.TRUE);
		LogUtil.logx(null, Log.LEVEL_DEBUG, "ai", "send request message to [" + url.toExternalForm() + "] by [" + geminiEngine.getLabel() + "]: " + str, "ai", "application");

		post.setBody(str, null, geminiEngine.charset);

		AISessionSupport.setTimeout(post, this);

		try (HTTPResponse response = HTTPEngine.getEngine().execute(post)) {

			MimeType mt = MimeType.getInstance(AISessionSupport.contentType(response));

			String t = mt.getType() + "/" + mt.getSubtype();
			String cs = mt.getCharset() != null ? mt.getCharset().toString() : geminiEngine.charset;
			// reported before the mime branch, an error body is not always json
			if (response.getStatusCode() >= 400) {
				String errBody = response.getContentAsString(Util.isEmpty(cs, true) ? geminiEngine.charset : cs);
				LogUtil.logx(null, Log.LEVEL_DEBUG, "ai", "error response send by [" + geminiEngine.getLabel() + "]: " + errBody, "ai", "application");
				throw AIUtil.errorFromBody(this.getEngine(), errBody, response.getStatusCode(), response.getStatusText());
			}

			if ("text/event-stream".equals(t)) {
				if (Util.isEmpty(cs, true)) cs = geminiEngine.charset;
				JSONExpressionInterpreter interpreter = new JSONExpressionInterpreter();
				GeminiStreamResponse r = new GeminiStreamResponse(cs, listener);

				try (BufferedReader reader = new BufferedReader(
						cs == null ? new InputStreamReader(response.getContentAsStream()) : new InputStreamReader(response.getContentAsStream(), cs))) {
					String line;
					int index = 0;
					int chunks = 0;
					Struct prev = null;
					while ((line = reader.readLine()) != null) {
						if (prev != null) {
							r.addPart(prev, index++, false);
							prev = null;
							// the listener asked to cancel (LDEV-5110), stop reading, closing the reader closes the connection
							if (r.isCancelled()) break;
						}

						if (!line.startsWith("data: ")) continue;
						line = line.substring(6);
						LogUtil.logx(null, Log.LEVEL_DEBUG, "ai", "response chunk recieved send by [" + geminiEngine.getLabel() + "]: " + line, "ai", "application");
						prev = chunkReceived(PROVIDER, geminiEngine.getModel(), ++chunks, Caster.toStruct(interpreter.interpret(null, line)));
					}
					if (prev != null && !r.isCancelled()) {
						r.addPart(prev, index, true);
					}
				}

				AIUtil.addConversation(this, getHistoryAsList(), new ConversationImpl(RequestSupport.getInstance(messageText, parts), r), PROVIDER, geminiEngine.getModel(), start, true);
				return r;
			}
			else if ("application/json".equals(t)) {
				if (Util.isEmpty(cs, true)) cs = geminiEngine.charset;
				String rawStr = response.getContentAsString(geminiEngine.charset);
				LogUtil.logx(null, Log.LEVEL_DEBUG, "ai", "response recieved send by [" + geminiEngine.getLabel() + "]: " + rawStr, "ai", "application");
				Struct raw = Caster.toStruct(new JSONExpressionInterpreter().interpret(null, rawStr));

				Struct err = Caster.toStruct(raw.get(KeyConstants._error, null), null);
				if (err != null) {
					throw AIUtil.toException(this.getEngine(), Caster.toString(err.get(KeyConstants._message)), Caster.toString(err.get(KeyConstants._status, null), null),
							Caster.toString(err.get(KeyConstants._code, null), null), AIUtil.getStatusCode(response));
				}

				raw = responseReceived(PROVIDER, geminiEngine.getModel(), raw);

				GeminiResponse r = new GeminiResponse(raw, cs);
				AIUtil.addConversation(this, getHistoryAsList(), new ConversationImpl(RequestSupport.getInstance(messageText, parts), r), PROVIDER, geminiEngine.getModel(), start, false);
				return r;
			}
			else {
				throw unsupportedMimeTypeException(response, cs, t);
			}
		}
	}

	private Struct createParts(String role, String msg, List<Part> parts) throws PageException {
		Struct sctContents = new StructImpl(StructImpl.TYPE_LINKED);
		Array partsArray = new ArrayImpl();

		if (parts != null) {
			// Multipart content
			for (Part part: parts) {
				Struct sct = new StructImpl(StructImpl.TYPE_LINKED);

				if (part.isText()) {
					sct.set(KeyConstants._text, part.getAsString());
				}
				else {
					// Binary content (images, audio, files, etc.)
					// Gemini expects: {"inlineData": {"mimeType": "image/png", "data": "base64..."}}
					Struct inlineData = new StructImpl(StructImpl.TYPE_LINKED);
					inlineData.set("mimeType", part.getContentType());
					inlineData.set("data", Caster.toBase64(part.getAsBinary()));
					sct.set("inlineData", inlineData);
				}

				partsArray.append(sct);
			}
		}
		else if (msg != null) {
			// Simple text message
			Struct sct = new StructImpl(StructImpl.TYPE_LINKED);
			sct.set(KeyConstants._text, msg);
			partsArray.append(sct);
		}

		if (role != null) sctContents.set(KeyConstants._role, role.trim());
		sctContents.set(KeyConstants._parts, partsArray);

		return sctContents;
	}

	@Override
	public void release() {
		// nothing to give up
	}

	@Override
	public String getSystemMessage() {
		return systemMessage;
	}
}