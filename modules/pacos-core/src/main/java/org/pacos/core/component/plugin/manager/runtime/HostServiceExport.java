package org.pacos.core.component.plugin.manager.runtime;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;

/** Exposes only a shared interface and restores host classloader scope for service calls. */
final class HostServiceExport {

    private HostServiceExport() {
    }

    static Object expose(Class<?> contract, Object service, ClassLoader hostLoader) {
        Object target = contract.cast(service);
        return Proxy.newProxyInstance(contract.getClassLoader(), new Class<?>[]{contract}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "Host service " + contract.getName();
                    default -> throw new UnsupportedOperationException(method.getName());
                };
            }
            Thread thread = Thread.currentThread();
            ClassLoader original = thread.getContextClassLoader();
            thread.setContextClassLoader(hostLoader);
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException failure) {
                throw failure.getCause();
            } finally {
                thread.setContextClassLoader(original);
            }
        });
    }
}
