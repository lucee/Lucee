package lucee.transformer.dynamic.meta.dynamic;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.BiFunction;

import lucee.transformer.dynamic.DynamicInvoker;
import lucee.transformer.dynamic.meta.Clazz;
import lucee.transformer.dynamic.meta.Method;

class MethodDynamic extends FunctionMemberDynamic implements Method {

	private static final long serialVersionUID = 7046827988301434206L;
	private java.lang.reflect.Method method;

	public MethodDynamic(Class declaringClass, String name) {
		super(name);
	}

	@Override
	public Object invoke(Object obj, Object... args) throws Exception {
		if (ConstructorDynamic.USE_DYN_CLASS_CREATION) {
			DynamicInvoker di = DynamicInvoker.getExistingInstance();
			Clazz clazzz = di.toClazz(getDeclaringClass());
			return ((BiFunction<Object, Object[], Object>) di.getInstance(clazzz, this, args)).apply(obj, args);

		}

		if (method == null) {
			method = getAccessibleMethod(getDeclaringClass());
		}

		// Verify the cached method works for this object
		if (obj != null && !method.getDeclaringClass().isAssignableFrom(obj.getClass())) {
			method = getAccessibleMethod(obj.getClass());
		}

		return method.invoke(obj, args);

	}

	private java.lang.reflect.Method getAccessibleMethod(Class<?> startClass) throws IllegalAccessException, SecurityException {
		String methodName = getName();
		Class<?>[] argTypes = getArgumentClasses();

		java.lang.reflect.Method m;
		// If the starting class itself is accessible, try it first
		if (isAccessibleClass(startClass)) {
			m = findPublicMethod(startClass, methodName, argTypes);
			if (m != null) return m;
		}

		// Walk up to find an accessible interface that declares this method as public
		for (Class<?> iface: getAllInterfaces(startClass)) {
			if (isAccessibleClass(iface)) {
				m = findPublicMethod(iface, methodName, argTypes);
				if (m != null) return m;
			}
		}

		// Walk up the superclass hierarchy
		Class<?> current = startClass.getSuperclass();
		while (current != null) {
			if (isAccessibleClass(current)) {
				m = findPublicMethod(current, methodName, argTypes);
				if (m != null) return m;
			}
			current = current.getSuperclass();
		}

		throw new IllegalAccessException("Unable to find an accessible method [" + toString() + "] ");
	}

	private static java.lang.reflect.Method findPublicMethod(Class<?> clazz, String methodName, Class<?>[] argTypes) throws SecurityException {
		java.lang.reflect.Method found = null;
		for (java.lang.reflect.Method m: clazz.getMethods()) {
			if (m.getName().equals(methodName) && Arrays.equals(m.getParameterTypes(), argTypes)) {
				if (found == null) found = m;
				else {
					// Several matches (for example covariant or bridge methods): keep the JDK's selection.
					try {
						return clazz.getMethod(methodName, argTypes);
					}
					catch (NoSuchMethodException e) {
						return null;
					}
				}
			}
		}
		return found;
	}

	/**
	 * Checks if a class is accessible - must be public AND exported from its module
	 */
	private boolean isAccessibleClass(Class<?> clazz) {
		if (!Modifier.isPublic(clazz.getModifiers())) {
			return false;
		}

		Module module = clazz.getModule();
		if (module == null || !module.isNamed()) {
			// Unnamed module (classpath) - accessible if public
			return true;
		}

		String packageName = clazz.getPackageName();

		// Check if the package is exported to everyone or to our module
		Module ourModule = MethodDynamic.class.getModule();
		return module.isExported(packageName) || module.isExported(packageName, ourModule);
	}

	// Helper to get all interfaces including inherited ones
	private static Set<Class<?>> getAllInterfaces(Class<?> clazz) {
		Set<Class<?>> interfaces = new LinkedHashSet<>();
		collectInterfaces(clazz, interfaces);
		return interfaces;
	}

	private static void collectInterfaces(Class<?> clazz, Set<Class<?>> interfaces) {
		if (clazz == null) return;

		for (Class<?> iface: clazz.getInterfaces()) {
			if (interfaces.add(iface)) {
				collectInterfaces(iface, interfaces); // interfaces can extend other interfaces
			}
		}
		collectInterfaces(clazz.getSuperclass(), interfaces); // superclass may implement more interfaces
	}
}
