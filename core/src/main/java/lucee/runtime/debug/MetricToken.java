/**
 *
 * Copyright (c) 2014, the Railo Company Ltd. All rights reserved.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library.  If not, see <http://www.gnu.org/licenses/>.
 *
 **/
package lucee.runtime.debug;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Stateless, signed and short-lived tokens for the endpoints called by the debug/monitor overlay (LDEV-7215).
 *
 * The overlay (admin/info/Info.cfc) creates a token when it is rendered and sends it with its requests to
 * /lucee/debug/modern/metrics.cfm and /lucee/debug/modern/reference.cfm, which only answer requests with a valid token. The token is
 * "<expiry in millis>.<base64url HMAC-SHA256 of the expiry>", signed with a random secret that is created
 * once per JVM and never stored anywhere else.
 */
public final class MetricToken {

	public static final long TTL = 15 * 60 * 1000L;

	private static final String ALGORITHM = "HmacSHA256";
	private static final byte[] SECRET = new byte[32];
	// expiry (max 19 digits) + '.' + signature (43 chars)
	private static final int MAX_LENGTH = 64;

	static {
		new SecureRandom().nextBytes(SECRET);
	}

	private MetricToken() {}

	/**
	 * @return a new token that is valid for {@link #TTL} milliseconds
	 */
	public static String create() {
		return create(System.currentTimeMillis() + TTL);
	}

	static String create(long expiry) {
		String exp = Long.toString(expiry);
		return exp + "." + sign(exp);
	}

	/**
	 * Checks a token. Never throws, any input that is not a valid, unexpired token signed by this JVM returns false.
	 *
	 * @param token the token to check, may be null
	 * @return true if the token is valid and not expired
	 */
	public static boolean isValid(String token) {
		return isValid(token, System.currentTimeMillis());
	}

	static boolean isValid(String token, long now) {
		if (token == null) return false;
		int len = token.length();
		if (len == 0 || len > MAX_LENGTH) return false;

		int dot = token.indexOf('.');
		if (dot < 1 || dot > 19 || dot == len - 1 || token.indexOf('.', dot + 1) != -1) return false;

		String exp = token.substring(0, dot);
		for (int i = 0; i < dot; i++) {
			char c = exp.charAt(i);
			if (c < '0' || c > '9') return false;
		}

		long expiry;
		try {
			expiry = Long.parseLong(exp);
		}
		catch (NumberFormatException e) {
			return false;
		}
		if (now > expiry) return false;

		byte[] expected = sign(exp).getBytes(StandardCharsets.US_ASCII);
		byte[] actual = token.substring(dot + 1).getBytes(StandardCharsets.US_ASCII);
		return MessageDigest.isEqual(expected, actual);
	}

	private static String sign(String exp) {
		try {
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(new SecretKeySpec(SECRET, ALGORITHM));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(exp.getBytes(StandardCharsets.US_ASCII)));
		}
		catch (GeneralSecurityException e) {
			// HmacSHA256 is required by every Java runtime
			throw new IllegalStateException(e);
		}
	}
}
