package org.pacos.core.component.plugin.manager.runtime.artifact;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.pacos.contracts.SharedContractCatalog;

/** Explicit V2 host contracts; coordinates identify archives, never their transitive closure. */
public final class SharedContractArtifacts {

    public static final List<String> IDS = SharedContractCatalog.IDS;

    private SharedContractArtifacts() { }

    public static SharedHostContractIndex create(Map<String, Path> hostArtifacts) throws IOException {
        Set<String> missing = new LinkedHashSet<>(IDS);
        missing.removeAll(hostArtifacts.keySet());
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Missing shared contract artifacts: " + missing);
        }
        List<SharedHostContractIndex.Artifact> selected = new ArrayList<>();
        for (String id : IDS) {
            selected.add(new SharedHostContractIndex.Artifact(id, hostArtifacts.get(id)));
        }
        return SharedHostContractIndex.create(selected);
    }
}
