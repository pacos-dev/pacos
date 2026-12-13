package org.pacos.core.component.plugin.manager.isolation;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.Set;

/** Test-only experiment: private packages are local-only; all others are parent-first. */
final class SelectivePluginClassLoader extends URLClassLoader {

    private final Set<String> privatePackagePrefixes;

    SelectivePluginClassLoader(URL[] urls, ClassLoader parent, Set<String> privatePackagePrefixes) {
        super(urls, parent);
        this.privatePackagePrefixes = Set.copyOf(privatePackagePrefixes);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (privatePackagePrefixes.stream().noneMatch(name::startsWith)) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> type = findLoadedClass(name);
            if (type == null) {
                type = findClass(name);
            }
            if (resolve) {
                resolveClass(type);
            }
            return type;
        }
    }
}
