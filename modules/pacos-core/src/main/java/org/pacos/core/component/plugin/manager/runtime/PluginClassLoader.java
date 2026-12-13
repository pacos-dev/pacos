package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.HashSet;
import java.util.Set;

import com.vaadin.flow.internal.ReflectionCache;

/**
 * Owns class definitions and their Vaadin reflection metadata for one activation.
 * Parent-loaded classes remain owned by the platform.
 */
public final class PluginClassLoader extends URLClassLoader {

    private final Set<Class<?>> ownedClasses = new HashSet<>();
    private boolean archiveClosed;

    public PluginClassLoader(URL[] urls, ClassLoader parent) {
        super(urls, parent);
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
