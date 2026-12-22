package org.pacos.core.component.plugin.manager.data;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;

import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.runtime.PluginClassLoader;
import org.pacos.core.component.plugin.manager.runtime.PluginClassLoaderDiagnostics;
import org.pacos.core.component.plugin.manager.runtime.PluginClasspathDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Provides access to plugin jar
 */
public class PluginJar {

    private static final Logger LOG = LoggerFactory.getLogger(PluginJar.class);
    private final Path path;
    private final String isolatedPluginName;
    private final URL[] runtimeUrls;
    private URLClassLoader urlClassLoader;
    private final String artifactName;
    private final String version;
    private long diagnosticId;

    public static PluginJar isolatedV2(PluginDTO plugin, PluginClassLoader loader) {
        PluginJar jar = new PluginJar(plugin, null);
        jar.urlClassLoader = loader;
        jar.track("ISOLATED_V2");
        return jar;
    }

    public PluginJar(PluginDTO plugin) {
        this(plugin, null);
    }

    public static PluginJar isolated(PluginDTO plugin, URL... runtimeUrls) {
        return new PluginJar(plugin, plugin.getArtifactName(), runtimeUrls);
    }

    private PluginJar(PluginDTO plugin, String isolatedPluginName, URL... runtimeUrls) {
        this.artifactName = plugin.getArtifactName();
        this.version = plugin.getVersion();
        this.runtimeUrls = runtimeUrls.clone();
        this.isolatedPluginName = isolatedPluginName;
        AppArtifact artifact = new AppArtifact(plugin.getGroupId(), plugin.getArtifactName(), plugin.getVersion());
        Path libPath = WorkingDir.getLibPath();
        this.path = libPath.resolve(artifact.getJarPath());
    }

    public boolean exists() {
        return path.toFile().exists();
    }

    /** True when the filesystem confirms the archive is absent. */
    public boolean isMissing() {
        return Files.notExists(path);
    }

    public boolean hasPrivateLibraries() throws IOException {
        try (var jar = new JarFile(path.toFile())) {
            return jar.stream().anyMatch(entry -> !entry.isDirectory()
                    && entry.getName().startsWith("META-INF/pacos/lib/"));
        }
    }

    public boolean hasV2Descriptor() throws IOException {
        try (var jar = new JarFile(path.toFile())) {
            return jar.getEntry(PluginClasspathDescriptor.ENTRY) != null;
        }
    }

    public URLClassLoader getPluginClassLoader() throws MalformedURLException {
        if (urlClassLoader == null) {
            URL jarUrl = path.toUri().toURL();
            ClassLoader parent = getClass().getClassLoader();
            if (isolatedPluginName == null) {
                this.urlClassLoader = new PluginClassLoader(new URL[]{jarUrl}, parent);
            } else {
                try {
                    this.urlClassLoader = PluginClassLoader.openBundled(path, parent, isolatedPluginName, runtimeUrls);
                } catch (IOException failure) {
                    throw new UncheckedIOException("Unable to open private plugin libraries: " + path, failure);
                }
            }
            track(isolatedPluginName == null ? "LEGACY" : "ISOLATED_V1");
        }
        return urlClassLoader;
    }

    private void track(String format) {
        diagnosticId = PluginClassLoaderDiagnostics.getInstance().opened(urlClassLoader, artifactName, version, format);
    }

    public void closeClassLoader() {
        if (urlClassLoader != null) {
            long closeStartedAt = System.nanoTime();
            LOG.info("Closing URLClassLoader for jar {}", path.toAbsolutePath());
            try {
                this.urlClassLoader.close();
                PluginClassLoaderDiagnostics.getInstance().closed(diagnosticId);
                LOG.info("Closed URLClassLoader for jar {} in {} ms",
                        path.toAbsolutePath(), (System.nanoTime() - closeStartedAt) / 1_000_000);
            } catch (IOException e) {
                throw new UncheckedIOException("Unable to close plugin classloader: " + path, e);
            }
        }
    }

    public Path getLibPath() {
        return path;
    }

    @Override
    public String toString() {
        return "PluginJar{" +
                "path=" + path +
                '}';
    }
}
