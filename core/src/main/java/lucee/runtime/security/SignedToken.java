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
package lucee.runtime.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import lucee.commons.io.res.Resource;
import lucee.runtime.MappingImpl;
import lucee.runtime.PageContext;
import lucee.runtime.PageSource;
import lucee.runtime.config.Config;
import lucee.runtime.config.ConfigWebImpl;
import lucee.runtime.exp.ExpressionException;
import lucee.runtime.exp.PageException;

/**
 * Stateless, signed and short-lived tokens used by generateSignedToken() and verifySignedToken() (LDEV-7215).
 *
 * A token is "<expiry in millis>.<base64url HMAC-SHA256>". The HMAC is computed over the expiry and the
 * purpose, separated by a line feed (the expiry only contains digits, so the input cannot be ambiguous). Without a
 * custom secret, tokens are signed with a random secret that is created once per JVM and never exposed.
 *
 * Purposes starting with the reserved prefix "lucee." are only available to Lucee's own context templates and are
 * signed with a separate internal secret, so other CFML cannot create or check tokens for these purposes directly.
 * This does not stop application code from invoking Lucee's own templates (for example
 * new "lucee-server.admin.info.Info"()) and reading a token from their output.
 */
public final class SignedToken {

	public static final long DEFAULT_TIMEOUT = 900L;
	public static final String RESERVED_PREFIX = "lucee.";

	private static final String ALGORITHM = "HmacSHA256";
	private static final byte[] JVM_SECRET = randomSecret();
	private static final byte[] INTERNAL_SECRET = randomSecret();
	// expiry (max 19 digits) + '.' + signature (43 chars)
	private static final int MAX_LENGTH = 64;
	private static final String[] LUCEE_ARCHIVES = { "lucee-context.lar", "lucee-admin.lar", "lucee-doc.lar" };

	private SignedToken() {}

	private static byte[] randomSecret() {
		byte[] secret = new byte[32];
		new SecureRandom().nextBytes(secret);
		return secret;
	}

	/**
	 * Creates a token for the built-in functions.
	 *
	 * @param pc page context, used to check access to reserved purposes
	 * @param purpose purpose the token is bound to, may be null
	 * @param timeout lifetime in seconds
	 * @param secret custom secret, empty or null for the default secret
	 * @return the token
	 * @throws PageException when the timeout is invalid or the purpose is reserved for Lucee internal templates
	 */
	public static String generate(PageContext pc, String purpose, double timeout, String secret) throws PageException {
		if (Double.isNaN(timeout) || Double.isInfinite(timeout) || timeout <= 0 || timeout > Long.MAX_VALUE / 4000d) {
			throw new ExpressionException("invalid timeout [" + timeout + "], the timeout must be a positive number of seconds");
		}
		purpose = purpose == null ? "" : purpose;
		byte[] key = key(pc, purpose, secret);
		long expiry = System.currentTimeMillis() + (long) (timeout * 1000d);
		String exp = Long.toString(expiry);
		return exp + "." + sign(key, exp, purpose);
	}

	/**
	 * Verifies a token for the built-in functions. Never throws because of the token itself.
	 *
	 * @param pc page context, used to check access to reserved purposes
	 * @param token the token to check, may be null
	 * @param purpose purpose the token was created for, may be null
	 * @param secret custom secret, empty or null for the default secret
	 * @return true if the token is valid, not expired and was created for this purpose and secret
	 * @throws PageException when the purpose is reserved for Lucee internal templates
	 */
	public static boolean verify(PageContext pc, String token, String purpose, String secret) throws PageException {
		purpose = purpose == null ? "" : purpose;
		byte[] key = key(pc, purpose, secret);
		return verify(key, token, purpose, System.currentTimeMillis());
	}

	private static byte[] key(PageContext pc, String purpose, String secret) throws PageException {
		if (isReserved(purpose)) {
			if (!isLuceeInternalTemplate(pc)) {
				throw new ExpressionException("purpose [" + purpose + "] is reserved for Lucee internal templates, purposes starting with ["
						+ RESERVED_PREFIX + "] cannot be used here");
			}
			// reserved purposes always use the internal secret, a custom secret is ignored
			return INTERNAL_SECRET;
		}
		if (secret == null || secret.isEmpty()) return JVM_SECRET;
		return secret.getBytes(StandardCharsets.UTF_8);
	}

	public static boolean isReserved(String purpose) {
		return purpose != null && purpose.regionMatches(true, 0, RESERVED_PREFIX, 0, RESERVED_PREFIX.length());
	}

	/**
	 * Checks whether the template that is currently executing is one of Lucee's own context templates: a template
	 * loaded from one of the Lucee archives (lucee-context.lar, lucee-admin.lar, lucee-doc.lar) in the context directory
	 * of the web or server configuration, or a physical template below that context directory (for example
	 * admin/info/Info.cfc).
	 */
	public static boolean isLuceeInternalTemplate(PageContext pc) {
		if (pc == null) return false;
		PageSource ps = pc.getCurrentPageSource();
		if (ps == null || ps.getMapping() == null) return false;
		try {
			Resource phys = ps.getPhyscalFile();
			if (phys != null && phys.isFile()) {
				return isInContextDir(phys, pc.getConfig()) || isInContextDir(phys, ((ConfigWebImpl) pc.getConfig()).getConfigServerImpl());
			}
			// not available as physical file, so it is loaded from the mapping archive
			if (ps.getMapping() instanceof MappingImpl) {
				MappingImpl mapping = (MappingImpl) ps.getMapping();
				if (mapping.hasArchive()) {
					Resource archive = mapping.getArchive();
					if (archive != null) {
						return isLuceeArchive(archive, pc.getConfig()) || isLuceeArchive(archive, ((ConfigWebImpl) pc.getConfig()).getConfigServerImpl());
					}
				}
			}
		}
		catch (Exception e) {
			return false;
		}
		return false;
	}

	// the archive is one of Lucee's own archives directly in the context directory of the given configuration
	private static boolean isLuceeArchive(Resource archive, Config config) throws IOException {
		String dir = contextDir(config);
		if (dir == null) return false;
		String path = normalize(archive);
		if (!path.startsWith(dir)) return false;
		String name = path.substring(dir.length());
		for (String archiveName: LUCEE_ARCHIVES) {
			if (archiveName.equals(name)) return true;
		}
		return false;
	}

	private static boolean isInContextDir(Resource file, Config config) throws IOException {
		String dir = contextDir(config);
		return dir != null && isBelow(normalize(file), dir);
	}

	// canonical path of the context directory of the given configuration, with '/' as separator and a trailing '/', or null
	private static String contextDir(Config config) throws IOException {
		if (config == null || config.getConfigDir() == null) return null;
		return withTrailingSlash(normalize(config.getConfigDir().getRealResource("context")));
	}

	static String withTrailingSlash(String dir) {
		return dir.endsWith("/") ? dir : dir + "/";
	}

	// true when path is below dir; both are canonical paths, which use backslashes on Windows
	static boolean isBelow(String path, String dir) {
		if (path == null || dir == null) return false;
		return toSlash(path).startsWith(withTrailingSlash(toSlash(dir)));
	}

	private static String toSlash(String path) {
		return path.indexOf('\\') == -1 ? path : path.replace('\\', '/');
	}

	// canonical path with '/' as separator on every OS (Windows returns backslashes)
	private static String normalize(Resource res) throws IOException {
		String path = res.getCanonicalPath();
		return path.indexOf('\\') == -1 ? path : path.replace('\\', '/');
	}

	static boolean verify(byte[] key, String token, String purpose, long now) {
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

		byte[] expected = sign(key, exp, purpose).getBytes(StandardCharsets.US_ASCII);
		byte[] actual = token.substring(dot + 1).getBytes(StandardCharsets.US_ASCII);
		return MessageDigest.isEqual(expected, actual);
	}

	// creates a token with a given expiry, for tests
	static String create(byte[] key, long expiry, String purpose) {
		String exp = Long.toString(expiry);
		return exp + "." + sign(key, exp, purpose);
	}

	static byte[] jvmSecret() {
		return JVM_SECRET;
	}

	private static String sign(byte[] key, String exp, String purpose) {
		try {
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(new SecretKeySpec(key, ALGORITHM));
			mac.update(exp.getBytes(StandardCharsets.US_ASCII));
			mac.update((byte) '\n');
			mac.update(purpose.getBytes(StandardCharsets.UTF_8));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal());
		}
		catch (GeneralSecurityException e) {
			// HmacSHA256 is required by every Java runtime
			throw new IllegalStateException(e);
		}
	}
}
