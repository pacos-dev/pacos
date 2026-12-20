package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;

import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;

/** Validates and prepares one V2 activation before the existing isolated lifecycle starts. */
public final class IsolatedV2RuntimePreparer {

    private final ClassLoader parent;
    private volatile HostContractRuntimeIndex host;

    public IsolatedV2RuntimePreparer() {
        this(IsolatedV2RuntimePreparer.class.getClassLoader());
    }

    IsolatedV2RuntimePreparer(ClassLoader parent) {
        this.parent = parent;
    }

    public PluginJar prepare(PluginDTO plugin, PluginJar archive) throws IOException {
        Path path = archive.getLibPath();
        HostContractRuntimeIndex contracts = host();
        PluginArtifactStructuralValidator.PreparedArtifact prepared =
                PluginArtifactStructuralValidator.prepare(path, Path.of(System.getProperty("java.io.tmpdir")));
        try {
            contracts.requireContracts(prepared.descriptor());
            var archives = new ArrayList<Path>();
            archives.add(path);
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
