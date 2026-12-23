package lucee.runtime.debug;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MetricTokenTest {

	@Test
	public void validTokenIsAccepted() {
		String token = MetricToken.create();
		assertTrue(MetricToken.isValid(token));
	}

	@Test
	public void tokenHasExpiryAndSignature() {
		String token = MetricToken.create();
		String[] parts = token.split("\\.");
		assertEquals(2, parts.length);
		assertTrue(parts[0].matches("[0-9]+"));
		assertTrue(parts[1].matches("[A-Za-z0-9_-]{43}"));
		long expiry = Long.parseLong(parts[0]);
		long now = System.currentTimeMillis();
		assertTrue(expiry > now);
		assertTrue(expiry <= now + MetricToken.TTL + 1000);
	}

	@Test
	public void missingOrEmptyTokenIsRejected() {
		assertFalse(MetricToken.isValid(null));
		assertFalse(MetricToken.isValid(""));
		assertFalse(MetricToken.isValid("   "));
	}

	@Test
	public void tamperedSignatureIsRejected() {
		String token = MetricToken.create();
		int dot = token.indexOf('.');
		char c = token.charAt(dot + 1);
		String tampered = token.substring(0, dot + 1) + (c == 'A' ? 'B' : 'A') + token.substring(dot + 2);
		assertNotEquals(token, tampered);
		assertFalse(MetricToken.isValid(tampered));

		// signature of another expiry must not validate
		String other = MetricToken.create(System.currentTimeMillis() + 60_000);
		String mixed = token.substring(0, dot + 1) + other.substring(other.indexOf('.') + 1);
		if (!mixed.equals(token)) assertFalse(MetricToken.isValid(mixed));
	}

	@Test
	public void tamperedExpiryIsRejected() {
		String token = MetricToken.create();
		int dot = token.indexOf('.');
		long expiry = Long.parseLong(token.substring(0, dot));
		String tampered = (expiry + 60_000) + token.substring(dot);
		assertFalse(MetricToken.isValid(tampered));
	}

	@Test
	public void expiredTokenIsRejected() {
		long now = System.currentTimeMillis();
		String expired = MetricToken.create(now - 1);
		assertFalse(MetricToken.isValid(expired, now));

		String valid = MetricToken.create(now + 1000);
		assertTrue(MetricToken.isValid(valid, now));
		assertTrue(MetricToken.isValid(valid, now + 1000));
		assertFalse(MetricToken.isValid(valid, now + 1001));
	}

	@Test
	public void malformedTokenIsRejected() {
		String token = MetricToken.create();
		int dot = token.indexOf('.');
		String exp = token.substring(0, dot);
		String sig = token.substring(dot + 1);

		assertFalse(MetricToken.isValid("abc"));
		assertFalse(MetricToken.isValid("."));
		assertFalse(MetricToken.isValid("." + sig));
		assertFalse(MetricToken.isValid(exp + "."));
		assertFalse(MetricToken.isValid(exp));
		assertFalse(MetricToken.isValid(sig));
		assertFalse(MetricToken.isValid(token + ".x"));
		assertFalse(MetricToken.isValid(token + "." + sig));
		assertFalse(MetricToken.isValid("-" + token));
		assertFalse(MetricToken.isValid("+" + token));
		assertFalse(MetricToken.isValid("e" + token));
		assertFalse(MetricToken.isValid(exp + "x." + sig));
		assertFalse(MetricToken.isValid("99999999999999999999." + sig));
		assertFalse(MetricToken.isValid(" " + token));
		assertFalse(MetricToken.isValid(new String(new char[1000]).replace('\0', 'a')));
	}
}
