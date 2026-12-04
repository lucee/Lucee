package lucee.runtime.ai.openai;

import java.nio.charset.StandardCharsets;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Iterator;
import java.util.List;
import java.util.Map.Entry;


import lucee.commons.io.IOUtil;
import lucee.commons.io.log.Log;
import lucee.commons.io.log.LogUtil;
import lucee.commons.lang.ExceptionUtil;
import lucee.commons.lang.StringUtil;
import lucee.commons.lang.mimetype.MimeType;
import lucee.loader.util.Util;
import lucee.commons.net.http.HTTPEngine;
import lucee.commons.net.http.HTTPRequest;
import lucee.commons.net.http.HTTPResponse;
import lucee.runtime.ai.AIEngineSupport;
import lucee.runtime.ai.AIListenerCancelException;
import lucee.runtime.ai.AIResponseListener;
import lucee.runtime.ai.AISessionSupport;
import lucee.runtime.ai.AIUtil;
import lucee.runtime.ai.Conversation;
import lucee.runtime.ai.ConversationImpl;
import lucee.runtime.ai.Part;
import lucee.runtime.ai.PartImpl;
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
import lucee.runtime.type.KeyImpl;
import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.util.KeyConstants;

public final class OpenAISession extends AISessionSupport {

	private static final String PROVIDER = "openai";
	private static final Key STREAM_OPTIONS = KeyImpl.init("stream_options");
	private static final Key MAX_TOKENS = KeyImpl.init("max_tokens");
	private static final Key MAX_COMPLETION_TOKENS = KeyImpl.init("max_completion_tokens");

	private OpenAIEngine openaiEngine;
	private String systemMessage;

	public OpenAISession(OpenAIEngine engine, String systemMessage, Conversation[] history, int limit, double temp, int connectTimeout, int socketTimeout) {
		super(engine, history, limit, temp, connectTimeout, socketTimeout);
		this.openaiEngine = engine;
		this.systemMessage = systemMessage;
	}

	@Override
	public Response inquiry(String message, AIResponseListener listener) throws PageException {
		checkTokenLimits();
		long start = System.nanoTime();
		try {
			Struct request = beforePromptSent(PROVIDER, model(), listener != null, buildRequest(message, null, listener != null));
			String messageText = message;
			return executeRequest(request, messageText, null, listener, start);
		}
		catch (AIListenerCancelException e) {
			throw e.getPageException();
		}
		catch (SocketTimeoutException ste) {
			ApplicationException ae = new ApplicationException(
					"A socket timeout occurred while querying the AI Engine [" + openaiEngine.getLabel() + "]. The configured timeout was " + getSocketTimeout() + " ms.");
			ExceptionUtil.initCauseEL(ae, ste);
			AIUtil.addFailedInquiry(this, PROVIDER, model(), start, listener != null, ae);
			throw ae;
		}
		catch (Exception e) {
			AIUtil.addFailedInquiry(this, PROVIDER, model(), start, listener != null, e);
			throw Caster.toPageException(e);
		}
	}

	@Override
	public Response inquiry(List<Part> parts, AIResponseListener listener) throws PageException {
		checkTokenLimits();
		long start = System.nanoTime();
		try {
			Struct request = beforePromptSent(PROVIDER, model(), listener != null, buildRequest(null, parts, listener != null));
			return executeRequest(request, null, parts, listener, start);
		}
		catch (AIListenerCancelException e) {
			throw e.getPageException();
		}
		catch (SocketTimeoutException ste) {
			ApplicationException ae = new ApplicationException(
					"A socket timeout occurred while querying the AI Engine [" + openaiEngine.getLabel() + "]. The configured timeout was " + getSocketTimeout() + " ms.");
			ExceptionUtil.initCauseEL(ae, ste);
			AIUtil.addFailedInquiry(this, PROVIDER, model(), start, listener != null, ae);
			throw ae;
		}
		catch (Exception e) {
			AIUtil.addFailedInquiry(this, PROVIDER, model(), start, listener != null, e);
			throw Caster.toPageException(e);
		}
	}

	private String model() {
		return getCallModel(openaiEngine.getModel());
	}

	private Struct buildRequest(String message, List<Part> parts, boolean stream) throws PageException {
		Array messages = new ArrayImpl();

		// Add system message
		if (!StringUtil.isEmpty(systemMessage)) {
			Struct msg = new StructImpl(StructImpl.TYPE_LINKED);
			msg.set(KeyConstants._role, "system");
			msg.set(KeyConstants._content, systemMessage);
			messages.append(msg);
		}

		// Add conversation history
		for (Conversation c: getHistoryAsList()) {
			// question
			Struct msg = new StructImpl(StructImpl.TYPE_LINKED);
			msg.set(KeyConstants._role, "user");
			if (c.getRequest().isMultiPart()) msg.set(KeyConstants._content, createContent(c.getRequest().getQuestions()));
			else msg.set(KeyConstants._content, c.getRequest().getQuestion());
			messages.append(msg);

			// answer
			msg = new StructImpl(StructImpl.TYPE_LINKED);
			msg.set(KeyConstants._role, "assistant");
			msg.set(KeyConstants._content, AIUtil.extractStringAnswer(c.getResponse()));
			messages.append(msg);
		}

		// Add current message/parts
		Struct userMsg = new StructImpl(StructImpl.TYPE_LINKED);
		userMsg.set(KeyConstants._role, "user");

		if (parts != null) {
			// Multipart content
			userMsg.set(KeyConstants._content, createContent(parts));
		}
		else {
			// Simple text message
			userMsg.set(KeyConstants._content, message);
		}
		messages.append(userMsg);

		// Build request
		Struct request = new StructImpl(StructImpl.TYPE_LINKED);
		request.set(KeyConstants._model, model());
		request.set(KeyConstants._messages, messages);
		request.set(KeyConstants._stream, stream);

		// without this option a stream has no usage (LDEV-6527)
		if (stream && !openaiEngine.streamUsageRejected && (openaiEngine.custom == null || !openaiEngine.custom.containsKey(STREAM_OPTIONS))) {
			Struct streamOptions = new StructImpl(StructImpl.TYPE_LINKED);
			streamOptions.set("include_usage", Boolean.TRUE);
			request.set(STREAM_OPTIONS, streamOptions);
		}

		// Add temperature if set
		Double temperature = getCallTemperature();
		if (temperature != null && openaiEngine.acceptsTemperature(Caster.toString(request.get(KeyConstants._model, null), null))) {
			request.set(KeyConstants._temperature, temperature);
		}

		// the per-call maxTokens (LDEV-7087) and maxTokensPerRequest (LDEV-6528) also limit the answer
		boolean callMax = hasCallMaxTokens();
		long maxPerRequest = getCallMaxTokens(0L);
		if (maxPerRequest > 0L
				&& (callMax || openaiEngine.custom == null || (!openaiEngine.custom.containsKey(MAX_TOKENS) && !openaiEngine.custom.containsKey(MAX_COMPLETION_TOKENS)))) {
			// OpenAI itself does not accept max_tokens for all models any more, other providers only know max_tokens
			request.set(openaiEngine.isOpenAI() ? MAX_COMPLETION_TOKENS : MAX_TOKENS, maxPerRequest);
		}

		// custom
		if (openaiEngine.custom != null && !openaiEngine.custom.isEmpty()) {
			Iterator<Entry<Key, Object>> it = openaiEngine.custom.entryIterator();
			Entry<Key, Object> e;
			while (it.hasNext()) {
				e = it.next();
				// the per-call maxTokens replaces the one of the connection
				if (callMax && (e.getKey().equals(MAX_TOKENS) || e.getKey().equals(MAX_COMPLETION_TOKENS))) continue;
				if (!request.containsKey(e.getKey())) {
					request.set(e.getKey(), e.getValue());
				}
			}
		}

		return request;
	}

	private Object createContent(List<Part> parts) throws PageException {
		// OpenAI expects array of content parts for multipart
		Array contentArray = new ArrayImpl();

		for (Part part: parts) {
			Struct contentPart = new StructImpl(StructImpl.TYPE_LINKED);

			if (part.isText()) {
				contentPart.set(KeyConstants._type, "text");
				contentPart.set(KeyConstants._text, part.getAsString());
			}
			else {
				String contentType = part.getContentType();
				String base64 = Caster.toBase64(part.getAsBinary());
				String dataUrl = "data:" + contentType + ";base64," + base64;

				// true or undefined
				if (!Boolean.FALSE.equals(openaiEngine.isMultiPartSupported())) {
					if (contentType.startsWith("image/")) {
						Struct image_url = new StructImpl(StructImpl.TYPE_LINKED);
						contentPart.set(KeyConstants._type, "image_url");
						contentPart.set("image_url", image_url);
						image_url.set(KeyConstants._url, dataUrl);
					}
					else {
						contentPart.set(KeyConstants._type, "file");
						Struct file = new StructImpl(StructImpl.TYPE_LINKED);
						contentPart.set(KeyConstants._file, file);

						String filename = PartImpl.getFileName(part);
						if (!StringUtil.isEmpty(filename)) file.set(KeyConstants._filename, filename);
						file.set("file_data", dataUrl);
					}
				}
				// false
				else {
					throw new ApplicationException(
							"The mime type [" + contentType + "] is not supported with the AI Engine [" + openaiEngine.getLabel() + "], only text is supported");
				}

				// possible types
				// 'text', 'image_url', 'input_audio', 'refusal', 'audio', and 'file'
			}

			contentArray.append(contentPart);
		}

		return contentArray;
	}

	private Response executeRequest(Struct request, String messageText, List<Part> parts, AIResponseListener listener, long start) throws Exception {
		if (openaiEngine.chatCompletionsURI == null) {
			openaiEngine.chatCompletionsURI = new URI(openaiEngine.getBaseURL() + "chat/completions");
		}

		JSONConverter json = new JSONConverter(true, StandardCharsets.UTF_8, JSONDateFormat.PATTERN_CF, false);
		String str = json.serialize(null, request, SerializationSettings.SERIALIZE_AS_COLUMN, Boolean.TRUE);
		LogUtil.logx(null, Log.LEVEL_DEBUG, "ai", "request message send by [" + openaiEngine.getLabel() + "]: " + str, "ai", "application");

		{
			HTTPResponse response = null;
			try {
				response = execute(str);

				MimeType mt = MimeType.getInstance(AISessionSupport.contentType(response));
				String t = mt.getType() + "/" + mt.getSubtype();
				String cs = mt.getCharset() != null ? mt.getCharset().toString() : openaiEngine.charset;
				// reported before the mime branch, an error body is not always json
				if (response.getStatusCode() >= 400) {
					String errBody = response.getContentAsString(Util.isEmpty(cs, true) ? openaiEngine.charset : cs);
					LogUtil.logx(null, Log.LEVEL_DEBUG, "ai", "error response send by [" + openaiEngine.getLabel() + "]: " + errBody, "ai", "application");
					String errMsg = AIUtil.errorMessage(errBody);
					// the model does not accept temperature, retry once without it (LDEV-6618)
					if (request.containsKey(KeyConstants._temperature) && AIEngineSupport.isTemperatureRejected(errMsg)) {
						openaiEngine.rejectTemperature(Caster.toString(request.get(KeyConstants._model, null), null));
						request.removeEL(KeyConstants._temperature);
						IOUtil.closeEL(response);
						response = null;
						return executeRequest(request, messageText, parts, listener, start);
					}
					// the provider does not accept stream_options, retry once without it and remember it (LDEV-6527)
					if (request.containsKey(STREAM_OPTIONS) && errMsg != null && errMsg.toLowerCase().indexOf("stream_options") != -1) {
						openaiEngine.streamUsageRejected = true;
						request.removeEL(STREAM_OPTIONS);
						IOUtil.closeEL(response);
						response = null;
						return executeRequest(request, messageText, parts, listener, start);
					}
					throw AIUtil.errorFromBody(this.getEngine(), errBody, response.getStatusCode(), response.getStatusText());
				}

				// stream false
				if ("application/json".equals(t)) {
					if (Util.isEmpty(cs, true)) cs = openaiEngine.charset;
					String rawStr = response.getContentAsString(openaiEngine.charset);
					LogUtil.logx(null, Log.LEVEL_DEBUG, "ai", "response recieved send by [" + openaiEngine.getLabel() + "]: " + rawStr, "ai", "application");
					Struct raw = Caster.toStruct(new JSONExpressionInterpreter().interpret(null, rawStr));

					Struct err = Caster.toStruct(raw.get(KeyConstants._error, null), null);
					if (err != null) {
						throw AIUtil.toException(this.getEngine(), Caster.toString(err.get(KeyConstants._message)), Caster.toString(err.get(KeyConstants._type, null), null),
								Caster.toString(err.get(KeyConstants._code, null), null), response.getStatusCode());
					}

					raw = responseReceived(PROVIDER, model(), raw);

					OpenAIResponse r = new OpenAIResponse(raw, cs);
					AIUtil.addConversation(this, getHistoryAsList(), new ConversationImpl(RequestSupport.getInstance(messageText, parts), r), PROVIDER, model(), start,
							false);
					return r;
				}
				// stream true
				else if ("text/event-stream".equals(t)) {
					if (Util.isEmpty(cs, true)) cs = openaiEngine.charset;
					JSONExpressionInterpreter interpreter = new JSONExpressionInterpreter();
					OpenAIStreamResponse r = new OpenAIStreamResponse(cs, listener);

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
							if ("[DONE]".equals(line)) break;
							LogUtil.logx(null, Log.LEVEL_DEBUG, "ai", "response chunk recieved send by [" + openaiEngine.getLabel() + "]: " + line, "ai", "application");
							Struct chunk = chunkReceived(PROVIDER, model(), ++chunks, Caster.toStruct(interpreter.interpret(null, line)));
							r.setUsage(chunk);
							// the last chunk only carries the usage and has no choices, it must not be the held chunk
							if (chunk.get("usage", null) != null && isEmpty(Caster.toArray(chunk.get("choices", null), null))) continue;
							prev = chunk;
						}
						if (prev != null && !r.isCancelled()) {
							r.addPart(prev, index, true);
						}
					}

					AIUtil.addConversation(this, getHistoryAsList(), new ConversationImpl(RequestSupport.getInstance(messageText, parts), r), PROVIDER, model(), start,
							true);
					return r;
				}
				else {
					throw unsupportedMimeTypeException(response, cs, t);
				}
			}
			finally {
				IOUtil.closeEL(response);
			}
		}
	}

	private static boolean isEmpty(Array arr) {
		return arr == null || arr.size() == 0;
	}

	private HTTPResponse execute(String str) throws IOException, URISyntaxException {
		int max = 3;
		HTTPResponse response = HTTPEngine.getEngine().execute(createHttpPost(openaiEngine.chatCompletionsURI, str));
		while (response.getStatusCode() >= 300 && response.getStatusCode() < 400) {
			if (--max == 0) return response;
			lucee.commons.net.http.Header locationHeader = response.getLastHeaderIgnoreCase("Location");
			if (locationHeader != null) {
				String redirectUrl = locationHeader.getValue();
				IOUtil.closeEL(response);

				openaiEngine.chatCompletionsURI = new URI(openaiEngine.chatCompletionsURI.getScheme(), openaiEngine.chatCompletionsURI.getUserInfo(),
						openaiEngine.chatCompletionsURI.getHost(), openaiEngine.chatCompletionsURI.getPort(), redirectUrl, openaiEngine.chatCompletionsURI.getQuery(),
						openaiEngine.chatCompletionsURI.getFragment());

				response = HTTPEngine.getEngine().execute(createHttpPost(openaiEngine.chatCompletionsURI, str));
			}
		}
		return response;
	}

	private HTTPRequest createHttpPost(URI uri, String str) throws java.net.MalformedURLException {
		HTTPRequest post = AISessionSupport.newRequest(HTTPRequest.POST, uri);
		post.setHeader("Content-Type", AIUtil.createJsonContentType(openaiEngine.charset));
		post.setHeader("Authorization", "Bearer " + openaiEngine.secretKey);
		// custom headers
		if (this.openaiEngine.headers != null) {
			for (Entry<String, String> e: openaiEngine.headers.entrySet()) {
				post.setHeader(e.getKey(), e.getValue());
			}
		}

		post.setBody(str, null, openaiEngine.charset);

		AISessionSupport.setRedirect(AISessionSupport.setTimeout(post, this));

		return post;
	}

	private String extractTextFromParts(List<Part> parts) {
		if (parts == null) return "";

		StringBuilder sb = new StringBuilder();
		for (Part part: parts) {
			if (part.isText()) {
				String text = part.getAsString();
				if (text != null) {
					if (sb.length() > 0) sb.append(" ");
					sb.append(text);
				}
			}
		}
		return sb.toString();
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