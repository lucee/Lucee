package lucee.runtime.exp;

import java.net.URL;

import lucee.runtime.ai.AIEngine;
import lucee.runtime.config.Config;
import lucee.runtime.type.util.KeyConstants;

/**
 * Exception for an AI connection answering with an error. A provider answers with an HTTP status like any other API, so
 * the status and the connection that produced it are carried the same way {@link HTTPException} carries them for an
 * HTTP call.
 */
public final class AIException extends HTTPException {

	private final String connection;

	public AIException(AIEngine engine, String message, String detail, int statusCode, String statusText, URL url) {
		super(message, detail, statusCode, statusText, url);
		this.connection = engine == null ? null : engine.getName();
	}

	/**
	 * @return the name of the AI connection that answered, null when the engine is not known
	 */
	public String getConnection() {
		return connection;
	}

	@Override
	public CatchBlock getCatchBlock(Config config) {
		CatchBlock sct = super.getCatchBlock(config);
		if (connection != null) sct.setEL(KeyConstants._connection, connection);
		return sct;
	}
}
