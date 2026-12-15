package org.pacos.core.component.plugin.manager.isolation;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Enumeration;
import java.util.Set;

/** Test-only experiment: private packages are local-only; all others are parent-first. */
final class SelectivePluginClassLoader extends URLClassLoader {

    private final Set<String> privatePackagePrefixes;
    private final Set<String> privateResourcePrefixes;

    SelectivePluginClassLoader(URL[] urls, ClassLoader parent, Set<String> privatePackagePrefixes) {
        this(urls, parent, privatePackagePrefixes, Set.of());
    }

    SelectivePluginClassLoader(URL[] urls, ClassLoader parent, Set<String> privatePackagePrefixes,
                               Set<String> privateResourcePrefixes) {
        this("isolation-experiment", urls, parent, privatePackagePrefixes, privateResourcePrefixes);
    }

    SelectivePluginClassLoader(String name, URL[] urls, ClassLoader parent, Set<String> privatePackagePrefixes,
                               Set<String> privateResourcePrefixes) {
        super(name, urls, parent);
        this.privatePackagePrefixes = Set.copyOf(privatePackagePrefixes);
        this.privateResourcePrefixes = Set.copyOf(privateResourcePrefixes);
    }

    @Override
    public URL getResource(String name) {
        return isPrivateResource(name) ? findResource(name) : super.getResource(name);
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        return isPrivateResource(name) ? findResources(name) : super.getResources(name);
    }

    private boolean isPrivateResource(String name) {
        if (privateResourcePrefixes.stream().anyMatch(name::startsWith)) {
            return true;
        }
        String servicePrefix = "META-INF/services/";
        if (name.startsWith(servicePrefix)) {
            String service = name.substring(servicePrefix.length());
            return privatePackagePrefixes.stream().anyMatch(service::startsWith);
        }
        return privatePackagePrefixes.stream().map(prefix -> prefix.replace('.', '/'))
                .anyMatch(name::startsWith);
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
