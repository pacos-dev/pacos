package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import com.vaadin.flow.internal.ReflectionCache;

/**
 * Owns class definitions and their Vaadin reflection metadata for one activation.
 * Parent-loaded classes remain owned by the platform.
 */
public final class PluginClassLoader extends URLClassLoader {

    private final PluginClassLoadingPolicy policy;
    private final Set<Class<?>> ownedClasses = new HashSet<>();
    private boolean archiveClosed;

    public PluginClassLoader(URL[] urls, ClassLoader parent) {
        this(urls, parent, PluginClassLoadingPolicy.legacy());
    }

    public PluginClassLoader(URL[] urls, ClassLoader parent, PluginClassLoadingPolicy policy) {
        super(urls, Objects.requireNonNull(parent));
        this.policy = Objects.requireNonNull(policy);
    }

    @Override
    protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (policy.isSharedClass(name)) {
            Class<?> type = getParent().loadClass(name);
            if (resolve) {
                resolveClass(type);
            }
            return type;
        }
        if (!policy.isLocalClass(name)) {
            return super.loadClass(name, resolve);
        }
        Class<?> type = findLoadedClass(name);
        if (type == null) {
            type = findClass(name);
        }
        if (resolve) {
            resolveClass(type);
        }
        return type;
    }

    @Override
    public URL getResource(String name) {
        if (policy.isSharedResource(name)) {
            return getParent().getResource(name);
        }
        return policy.isLocalResource(name) ? findResource(name) : super.getResource(name);
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        if (policy.isSharedResource(name)) {
            return getParent().getResources(name);
        }
        return policy.isLocalResource(name) ? findResources(name) : super.getResources(name);
    }

    @Override
    protected synchronized Class<?> findClass(String name) throws ClassNotFoundException {
        Class<?> type = super.findClass(name);
        ownedClasses.add(type);
        return type;
    }

    @Override
    public synchronized void close() throws IOException {
        if (!archiveClosed) {
            super.close();
            archiveClosed = true;
        }

        var iterator = ownedClasses.iterator();
        while (iterator.hasNext()) {
            ReflectionCache.clearAll(iterator.next());
            iterator.remove();
        }
    }
}
