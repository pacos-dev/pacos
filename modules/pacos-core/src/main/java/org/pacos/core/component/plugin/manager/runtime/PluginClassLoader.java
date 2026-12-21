package org.pacos.core.component.plugin.manager.runtime;

import com.vaadin.flow.internal.ReflectionCache;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactIndex;
import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactOwnership;
import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactOwnershipValidator;
import org.pacos.core.component.plugin.manager.runtime.artifact.SharedHostContractIndex;

/**
 * Owns class definitions and their Vaadin reflection metadata for one activation.
 * Parent-loaded classes remain owned by the platform.
 */
public final class PluginClassLoader extends URLClassLoader {

    private final PluginClassLoadingPolicy policy;
    private final IsolatedV2LoadingPolicy v2Policy;
    private final PluginPrivateLibraries libraries;
    private final AutoCloseable preparedArtifact;
    private final Set<Class<?>> ownedClasses = new HashSet<>();
    private final Set<InputStream> resourceStreams = Collections.newSetFromMap(new WeakHashMap<>());
    private boolean archiveClosed;

    public PluginClassLoader(URL[] urls, ClassLoader parent) {
        this(urls, parent, PluginClassLoadingPolicy.legacy());
    }

    public PluginClassLoader(URL[] urls, ClassLoader parent, PluginClassLoadingPolicy policy) {
        this(urls, parent, policy, null);
    }

    private PluginClassLoader(URL[] urls, ClassLoader parent, PluginClassLoadingPolicy policy,
                              PluginPrivateLibraries libraries) {
        this(urls, parent, policy, null, libraries);
    }

    private PluginClassLoader(URL[] urls, ClassLoader parent, PluginClassLoadingPolicy policy,
                              IsolatedV2LoadingPolicy v2Policy, PluginPrivateLibraries libraries) {
        super(urls, Objects.requireNonNull(parent));
        this.policy = Objects.requireNonNull(policy);
        this.v2Policy = v2Policy;
        this.libraries = libraries;
        this.preparedArtifact = null;
    }

    private PluginClassLoader(URL[] urls, ClassLoader parent, IsolatedV2LoadingPolicy v2Policy,
                              AutoCloseable preparedArtifact) {
        super(urls, Objects.requireNonNull(parent));
        this.policy = PluginClassLoadingPolicy.legacy();
        this.v2Policy = v2Policy;
        this.libraries = null;
        this.preparedArtifact = preparedArtifact;
    }

    public static PluginClassLoader openV2(List<Path> orderedArchives,
                                            SharedHostContractIndex host, ClassLoader parent) throws IOException {
        return openV2(orderedArchives, host, parent, null);
    }

    static PluginClassLoader openV2(List<Path> orderedArchives, SharedHostContractIndex host,
                                    ClassLoader parent, AutoCloseable preparedArtifact) throws IOException {
        List<Path> archives = List.copyOf(orderedArchives);
        PluginArtifactIndex plugin = PluginArtifactIndex.create(archives);
        if (plugin.classes().keySet().stream().anyMatch(name ->
                name.startsWith("org.pacos.runtime.spring."))) {
            throw new IllegalArgumentException("Plugin artifact contains private runtime bridge");
        }
        PluginArtifactOwnership ownership = PluginArtifactOwnershipValidator.validate(plugin, host);
        if (!ownership.valid()) {
            throw new IllegalArgumentException("Invalid V2 artifact ownership: " + ownership.diagnostics());
        }
        ownership.diagnostics().forEach(diagnostic ->
                org.slf4j.LoggerFactory.getLogger(PluginClassLoader.class).warn("V2 artifact warning: {}", diagnostic));
        IsolatedV2LoadingPolicy v2 = new IsolatedV2LoadingPolicy(ownership, host);
        var urls = new ArrayList<URL>();
        host.artifacts().stream().filter(artifact -> artifact.id().equals("org.pacos:pacos-core"))
                .findFirst().ifPresent(artifact -> {
                    try {
                        urls.add(artifact.path().toUri().toURL());
                    } catch (MalformedURLException failure) {
                        throw new IllegalArgumentException("Invalid bridge source " + artifact.path(), failure);
                    }
                });
        for (Path archive : archives) {
            urls.add(archive.toUri().toURL());
        }
        return new PluginClassLoader(urls.toArray(URL[]::new), parent, v2, preparedArtifact);
    }

    // Release extracted libraries even if classloader creation fails with a linkage Error; rethrow the original failure.
    @SuppressWarnings("java:S1181")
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

    // Keep the delegation order and resolution together under the same class loading lock.
    @SuppressWarnings("java:S3776")
    @Override
    protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (v2Policy != null) {
            Class<?> type = findLoadedClass(name);
            if (type == null) {
                try {
                    type = ClassLoader.getPlatformClassLoader().loadClass(name);
                } catch (ClassNotFoundException ignored) {
                    switch (v2Policy.classOwner(name)) {
                        case SHARED -> type = getParent().loadClass(name);
                        case PRIVATE -> type = findClass(name);
                        case UNKNOWN -> throw new ClassNotFoundException(name);
                    }
                }
            }
            if (resolve) {
                resolveClass(type);
            }
            return type;
        }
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
        if (v2Policy != null) {
            return v2Policy.resources(name).stream().findFirst().map(PluginClassLoader::uncachedResource).orElse(null);
        }
        if (policy.isSharedResource(name)) {
            return getParent().getResource(name);
        }
        return policy.isLocalResource(name) ? findResource(name) : super.getResource(name);
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        if (v2Policy != null) {
            return Collections.enumeration(v2Policy.resources(name).stream()
                    .map(PluginClassLoader::uncachedResource).toList());
        }
        if (policy.isSharedResource(name)) {
            return getParent().getResources(name);
        }
        return policy.isLocalResource(name) ? findResources(name) : super.getResources(name);
    }

    @Override
    public URL findResource(String name) {
        if (v2Policy != null) {
            return getResource(name);
        }
        return uncachedResource(super.findResource(name));
    }

    @Override
    public Enumeration<URL> findResources(String name) throws IOException {
        if (v2Policy != null) {
            return getResources(name);
        }
        var resources = super.findResources(name);
        return new Enumeration<>() {
            @Override
            public boolean hasMoreElements() {
                return resources.hasMoreElements();
            }

            @Override
            public URL nextElement() {
                return uncachedResource(resources.nextElement());
            }
        };
    }

    private static URL uncachedResource(URL resource) {
        if (resource == null || !"jar".equals(resource.getProtocol())) {
            return resource;
        }
        try {
            return URL.of(URI.create(resource.toExternalForm()), new URLStreamHandler() {
                @Override
                protected URLConnection openConnection(URL url) throws IOException {
                    var connection = URI.create(url.toExternalForm()).toURL().openConnection();
                    connection.setUseCaches(false);
                    return connection;
                }
            });
        } catch (MalformedURLException failure) {
            throw new IllegalArgumentException("Invalid plugin resource URL: " + resource, failure);
        }
    }

    @Override
    public synchronized InputStream getResourceAsStream(String name) {
        Objects.requireNonNull(name);
        if (archiveClosed) {
            return null;
        }
        try {
            if (v2Policy != null) {
                URL resource = getResource(name);
                if (resource == null) {
                    return null;
                }
                InputStream stream = resource.openStream();
                resourceStreams.add(stream);
                return stream;
            }
            InputStream stream;
            if (policy.isSharedResource(name)
                    || (!policy.isLocalResource(name) && getParent().getResource(name) != null)) {
                // A delegated resource belongs to the parent, including its cached JarFile.
                stream = getParent().getResourceAsStream(name);
            } else {
                URL resource = findResource(name);
                if (resource == null) {
                    return null;
                }
                var connection = resource.openConnection();
                connection.setUseCaches(false);
                stream = connection.getInputStream();
            }
            if (stream != null) {
                resourceStreams.add(stream);
            }
            return stream;
        } catch (IOException failure) {
            return null;
        }
    }

    private void closeResourceStreams() throws IOException {
        var iterator = resourceStreams.iterator();
        while (iterator.hasNext()) {
            iterator.next().close();
            iterator.remove();
        }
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
            closeResourceStreams();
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
        if (preparedArtifact != null) {
            try {
                preparedArtifact.close();
            } catch (IOException failure) {
                throw failure;
            } catch (Exception failure) {
                throw new IOException("Unable to remove private V2 libraries", failure);
            }
        }
    }
}
