package tickets.ldev7170;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

import lucee.runtime.security.SecretProvider;

/** LDEV-7170 review test: wraps a SecretProvider, counts refresh() calls and makes refresh() slow. */
public class SlowSecretProvider implements InvocationHandler {

	private final SecretProvider target;
	private final long delayMs;
	private final AtomicInteger refreshCalls = new AtomicInteger();

	private SlowSecretProvider(SecretProvider target, long delayMs) {
		this.target = target;
		this.delayMs = delayMs;
	}

	public static SecretProvider wrap(SecretProvider target, long delayMs) {
		SlowSecretProvider h = new SlowSecretProvider(target, delayMs);
		return (SecretProvider) Proxy.newProxyInstance(SlowSecretProvider.class.getClassLoader(), new Class<?>[] { SecretProvider.class, Counter.class }, h);
	}

	public interface Counter {
		int getRefreshCalls();
	}

	@Override
	public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
		if ("getRefreshCalls".equals(method.getName())) return refreshCalls.get();
		if ("refresh".equals(method.getName())) {
			refreshCalls.incrementAndGet();
			Thread.sleep(delayMs);
		}
		try {
			return method.invoke(target, args);
		}
		catch (InvocationTargetException e) {
			throw e.getCause();
		}
	}
}
