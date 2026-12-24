package lucee.runtime.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.Test;

public class SignedTokenTest {

	private static final byte[] JVM = SignedToken.jvmSecret();

	@Test
	public void defaultSecretTokenIsValid() {
		String token = SignedToken.create(JVM, System.currentTimeMillis() + 900_000, "");
		assertTrue(SignedToken.verify(JVM, token, "", System.currentTimeMillis()));
	}

	@Test
	public void tokenHasExpiryAndSignature() {
		long now = System.currentTimeMillis();
		String token = SignedToken.create(JVM, now + 900_000, "p");
		String[] parts = token.split("\\.");
		assertEquals(2, parts.length);
		assertTrue(parts[0].matches("[0-9]+"));
		assertTrue(parts[1].matches("[A-Za-z0-9_-]{43}"));
		assertEquals(now + 900_000, Long.parseLong(parts[0]));
	}

	@Test
	public void customSecretIsBound() {
		byte[] a = "secret-a".getBytes(StandardCharsets.UTF_8);
		byte[] b = "secret-b".getBytes(StandardCharsets.UTF_8);
		long now = System.currentTimeMillis();
		String token = SignedToken.create(a, now + 60_000, "");
		assertTrue(SignedToken.verify(a, token, "", now));
		assertFalse(SignedToken.verify(b, token, "", now));
		assertFalse(SignedToken.verify(JVM, token, "", now));

		String jvmToken = SignedToken.create(JVM, now + 60_000, "");
		assertFalse(SignedToken.verify(a, jvmToken, "", now));
	}

	@Test
	public void purposeIsBound() {
		long now = System.currentTimeMillis();
		String token = SignedToken.create(JVM, now + 60_000, "download");
		assertTrue(SignedToken.verify(JVM, token, "download", now));
		assertFalse(SignedToken.verify(JVM, token, "upload", now));
		assertFalse(SignedToken.verify(JVM, token, "", now));
		assertFalse(SignedToken.verify(JVM, token, "Download", now));

		// expiry and purpose cannot be shifted into each other
		String t1 = SignedToken.create(JVM, now + 60_000, "ab");
		String t2 = SignedToken.create(JVM, now + 60_000, "a\nb");
		assertNotEquals(t1, t2);
	}

	@Test
	public void reservedPrefixIsDetected() {
		assertTrue(SignedToken.isReserved("lucee.debug.modern"));
		assertTrue(SignedToken.isReserved("LUCEE.x"));
		assertFalse(SignedToken.isReserved("lucee"));
		assertFalse(SignedToken.isReserved("my.lucee.x"));
		assertFalse(SignedToken.isReserved(""));
		assertFalse(SignedToken.isReserved(null));
	}

	@Test
	public void expiredTokenIsRejected() {
		long now = System.currentTimeMillis();
		assertFalse(SignedToken.verify(JVM, SignedToken.create(JVM, now - 1, ""), "", now));
		String valid = SignedToken.create(JVM, now + 1000, "");
		assertTrue(SignedToken.verify(JVM, valid, "", now + 1000));
		assertFalse(SignedToken.verify(JVM, valid, "", now + 1001));
	}

	@Test
	public void tamperedTokenIsRejected() {
		long now = System.currentTimeMillis();
		String token = SignedToken.create(JVM, now + 60_000, "");
		int dot = token.indexOf('.');
		char c = token.charAt(dot + 1);
		String tamperedSig = token.substring(0, dot + 1) + (c == 'A' ? 'B' : 'A') + token.substring(dot + 2);
		assertFalse(SignedToken.verify(JVM, tamperedSig, "", now));

		long expiry = Long.parseLong(token.substring(0, dot));
		assertFalse(SignedToken.verify(JVM, (expiry + 60_000) + token.substring(dot), "", now));
	}

	@Test
	public void missingOrEmptyTokenIsRejected() {
		long now = System.currentTimeMillis();
		assertFalse(SignedToken.verify(JVM, null, "", now));
		assertFalse(SignedToken.verify(JVM, "", "", now));
	}

	@Test
	public void malformedOrOverLengthTokenIsRejected() {
		long now = System.currentTimeMillis();
		String token = SignedToken.create(JVM, now + 60_000, "");
		int dot = token.indexOf('.');
		String exp = token.substring(0, dot);
		String sig = token.substring(dot + 1);

		for (String bad: new String[] { "abc", ".", "." + sig, exp + ".", exp, sig, token + ".x", token + "." + sig, "-" + token, "+" + token,
				"e" + token, exp + "x." + sig, "99999999999999999999." + sig, " " + token, token + " ",
				new String(new char[1000]).replace('\0', 'a'), new String(new char[65]).replace('\0', '1') }) {
			assertFalse(bad, SignedToken.verify(JVM, bad, "", now));
		}
	}

	@Test
	public void isBelowIsIndependentOfThePathSeparator() {
		// Unix style
		assertTrue(SignedToken.isBelow("/opt/lucee/context/admin/info/Info.cfc", "/opt/lucee/context"));
		assertTrue(SignedToken.isBelow("/opt/lucee/context/admin/info/Info.cfc", "/opt/lucee/context/"));
		// Windows style, backslashes
		assertTrue(SignedToken.isBelow("C:\\lucee\\context\\admin\\info\\Info.cfc", "C:\\lucee\\context"));
		assertTrue(SignedToken.isBelow("C:\\lucee\\context\\admin\\info\\Info.cfc", "C:\\lucee\\context\\"));
		assertTrue(SignedToken.isBelow("C:\\lucee\\context\\admin\\info\\Info.cfc", "C:/lucee/context"));
		// a sibling directory with the same prefix is not below
		assertFalse(SignedToken.isBelow("/opt/lucee/context-evil/foo.cfm", "/opt/lucee/context"));
		assertFalse(SignedToken.isBelow("C:\\lucee\\context-evil\\foo.cfm", "C:\\lucee\\context"));
		// the directory itself is not below itself
		assertFalse(SignedToken.isBelow("/opt/lucee/context", "/opt/lucee/context"));
		assertFalse(SignedToken.isBelow("C:\\lucee\\context", "C:\\lucee\\context"));
		// outside
		assertFalse(SignedToken.isBelow("/opt/app/Info.cfc", "/opt/lucee/context"));
		assertFalse(SignedToken.isBelow(null, "/opt/lucee/context"));
		assertFalse(SignedToken.isBelow("/opt/lucee/context/a.cfm", null));
	}
}
