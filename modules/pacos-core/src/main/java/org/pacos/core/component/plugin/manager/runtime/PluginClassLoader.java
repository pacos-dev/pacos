package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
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
    private final PluginPrivateLibraries libraries;
    private final Set<Class<?>> ownedClasses = new HashSet<>();
    private boolean archiveClosed;

    public PluginClassLoader(URL[] urls, ClassLoader parent) {
        this(urls, parent, PluginClassLoadingPolicy.legacy());
    }

    public PluginClassLoader(URL[] urls, ClassLoader parent, PluginClassLoadingPolicy policy) {
        this(urls, parent, policy, null);
    }

    private PluginClassLoader(URL[] urls, ClassLoader parent, PluginClassLoadingPolicy policy,
                              PluginPrivateLibraries libraries) {
        super(urls, Objects.requireNonNull(parent));
        this.policy = Objects.requireNonNull(policy);
        this.libraries = libraries;
    }

    public static PluginClassLoader openBundled(Path archive, ClassLoader parent, String pluginName,
                                                URL... runtimeUrls) throws IOException {
        var policy = PluginClassLoadingPolicy.isolated(pluginName);
        var libraries = PluginPrivateLibraries.open(archive, Path.of(System.getProperty("java.io.tmpdir")));
        try {
            var urls = new ArrayList<URL>();
            urls.add(archive.toUri().toURL());
            urls.addAll(Arrays.asList(runtimeUrls));
            urls.addAll(libraries.urls());
            return new PluginClassLoader(urls.toArray(URL[]::new), parent, policy, libraries);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                libraries.close();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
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
        if (libraries != null) {
            libraries.close();
        }
    }
}
