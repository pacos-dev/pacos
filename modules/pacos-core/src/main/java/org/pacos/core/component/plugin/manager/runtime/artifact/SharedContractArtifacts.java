package org.pacos.core.component.plugin.manager.runtime.artifact;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Explicit V2 host contracts; coordinates identify archives, never their transitive closure. */
public final class SharedContractArtifacts {

    // The catalog returns a List.copyOf snapshot of immutable strings.
    @SuppressWarnings("java:S2386")
    public static final List<String> IDS = loadCatalog();

    private static List<String> loadCatalog() {
        try (InputStream input = SharedContractArtifacts.class.getResourceAsStream("/META-INF/pacos/shared-contracts-v1.txt")) {
            if (input == null) throw new IllegalStateException("Missing shared contract catalog");
            List<String> lines = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            if (lines.isEmpty() || !"version=1".equals(lines.getFirst())) throw new IllegalStateException("Unsupported shared contract catalog");
            List<String> ids = lines.subList(1, lines.size());
            if (ids.isEmpty() || ids.stream().anyMatch(id -> !id.matches("[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+")) || new LinkedHashSet<>(ids).size() != ids.size())
                throw new IllegalStateException("Invalid shared contract catalog");
            return List.copyOf(ids);
        } catch (IOException e) { throw new IllegalStateException("Unable to read shared contract catalog", e); }
    }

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
