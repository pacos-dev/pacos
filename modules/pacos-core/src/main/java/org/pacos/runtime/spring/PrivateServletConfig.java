package org.pacos.runtime.spring;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;

/** Activation-local servlet attributes and read-only container metadata. */
final class PrivateServletConfig implements ServletConfig {

    private static final Set<String> READ_ONLY_METHODS = Set.of(
            "getContextPath", "getMajorVersion", "getMinorVersion", "getEffectiveMajorVersion",
            "getEffectiveMinorVersion", "getMimeType", "getResourcePaths", "getResource", "getResourceAsStream",
            "getRealPath", "getServerInfo", "getVirtualServerName", "getRequestCharacterEncoding",
            "getResponseCharacterEncoding", "getEffectiveSessionTrackingModes", "getDefaultSessionTrackingModes",
            "getSessionTimeout", "log");

    private final String name;
    private final Map<String, Object> attributes = new ConcurrentHashMap<>();
    private final ServletContext context;

    PrivateServletConfig(ServletConfig source, ClassLoader owner) {
        this.name = source.getServletName();
        ServletContext host = source.getServletContext();
        Object tempDirectory = host.getAttribute(ServletContext.TEMPDIR);
        if (tempDirectory != null) {
            attributes.put(ServletContext.TEMPDIR, tempDirectory);
        }
        this.context = ServletContext.class.cast(Proxy.newProxyInstance(ServletContext.class.getClassLoader(),
                new Class<?>[]{ServletContext.class}, (proxy, method, args) -> {
                    return switch (method.getName()) {
                        case "getAttribute" -> attributes.get((String) args[0]);
                        case "setAttribute" -> {
                            if (args[1] == null) {
                                attributes.remove((String) args[0]);
                            } else {
                                attributes.put((String) args[0], args[1]);
                            }
                            yield null;
                        }
                        case "removeAttribute" -> {
                            attributes.remove((String) args[0]);
                            yield null;
                        }
                        case "getAttributeNames" -> Collections.enumeration(Set.copyOf(attributes.keySet()));
                        case "getClassLoader" -> owner;
                        case "getServletContextName" -> name;
                        case "getInitParameter" -> null;
                        case "getInitParameterNames" -> Collections.emptyEnumeration();
                        case "getContext" -> host.getContextPath().equals(args[0]) ? proxy : null;
                        case "equals" -> proxy == args[0];
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "toString" -> "Private servlet context for " + name;
                        default -> {
                            if (!READ_ONLY_METHODS.contains(method.getName())) {
                                throw new UnsupportedOperationException("Unsupported private servlet operation: "
                                        + method.getName());
                            }
                            try {
                                yield method.invoke(host, args);
                            } catch (InvocationTargetException failure) {
                                throw failure.getCause();
                            }
                        }
                    };
                }));
    }

    @Override
    public String getServletName() {
        return name;
    }

    @Override
    public ServletContext getServletContext() {
        return context;
    }

    @Override
    public String getInitParameter(String name) {
        return null;
    }

    @Override
    public Enumeration<String> getInitParameterNames() {
        return Collections.emptyEnumeration();
    }

    void clear() {
        attributes.clear();
    }
}
