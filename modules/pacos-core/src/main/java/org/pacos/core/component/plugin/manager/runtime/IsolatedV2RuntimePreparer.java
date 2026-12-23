package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;

import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;

/** Validates and prepares one V2 activation before the existing isolated lifecycle starts. */
public final class IsolatedV2RuntimePreparer implements AutoCloseable {

    private final ClassLoader parent;
    // Volatile publishes the immutable index to the fast path. Initialization and close share this monitor.
    // PluginLifecycle drains admitted activations before closing host sources.
    @SuppressWarnings("java:S3077")
    private volatile HostContractRuntimeIndex host;
    // Volatile publishes the source set after initialization under this monitor, which also guards close.
    // The source set synchronizes archive access and stays open until PluginLifecycle shuts down.
    @SuppressWarnings("java:S3077")
    private volatile PlatformIsolatedArtifactSources isolated;

    public IsolatedV2RuntimePreparer() {
        this(IsolatedV2RuntimePreparer.class.getClassLoader());
    }

    IsolatedV2RuntimePreparer(ClassLoader parent) {
        this.parent = parent;
    }

    IsolatedV2RuntimePreparer(ClassLoader parent, HostContractRuntimeIndex host) {
        this.parent = parent;
        this.host = host;
    }

    // Class loading and initialization may fail with LinkageError.
    // Cleanup must also run for these failures before the original error is propagated.
    @SuppressWarnings("java:S1181")
    public PluginJar prepare(PluginDTO plugin, PluginJar archive) throws IOException {
        Path path = archive.getLibPath();
        HostContractRuntimeIndex contracts = host();
        PlatformIsolatedArtifactSources platformLibraries = isolated();
        PluginArtifactStructuralValidator.PreparedArtifact prepared =
                PluginArtifactStructuralValidator.prepare(path, Path.of(System.getProperty("java.io.tmpdir")));
        try {
            var archives = new ArrayList<Path>();
            archives.add(path);
            archives.addAll(platformLibraries.orderedArchives());
            archives.addAll(prepared.privateLibraries());
            PluginClassLoader loader = PluginClassLoader.openV2(archives, contracts.index(),
                    parent, prepared);
            return PluginJar.isolatedV2(plugin, loader);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                prepared.close();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private PlatformIsolatedArtifactSources isolated() throws IOException {
        PlatformIsolatedArtifactSources current = isolated;
        if (current == null) {
            synchronized (this) {
                current = isolated;
                if (current == null) {
                    current = PlatformIsolatedArtifactSources.fromRuntime(parent,
                            Path.of(System.getProperty("java.io.tmpdir")));
                    isolated = current;
                }
            }
        }
        return current;
    }

    @Override public synchronized void close() throws IOException {
        IOException failure = null;
        try {
            if (isolated != null) isolated.close();
        } catch (IOException cause) {
            failure = cause;
        }
        try {
            if (host != null) host.close();
        } catch (IOException cause) {
            if (failure == null) failure = cause;
            else failure.addSuppressed(cause);
        }
        if (failure != null) throw failure;
    }

    private HostContractRuntimeIndex host() throws IOException {
        HostContractRuntimeIndex current = host;
        if (current == null) {
            synchronized (this) {
                current = host;
                if (current == null) {
                    current = HostContractRuntimeIndex.create(parent);
                    host = current;
                }
            }
        }
        return current;
    }
}
