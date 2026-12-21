package org.pacos.core.component.plugin.manager.runtime.artifact;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Immutable host-owned class inventory, built once from explicitly selected contract artifacts. */
public final class SharedHostContractIndex {

    private static final String PRIVATE_BRIDGE = "org.pacos.runtime.spring.IsolatedSpringRuntime";

    private final Map<String, Source> classes;
    private final Map<String, List<PluginArtifactIndex.ResourceEntry>> resources;
    private final List<Artifact> artifacts;

    private SharedHostContractIndex(Map<String, Source> classes,
                                    Map<String, List<PluginArtifactIndex.ResourceEntry>> resources,
                                    List<Artifact> artifacts) {
        this.classes = Collections.unmodifiableMap(new LinkedHashMap<>(classes));
        Map<String, List<PluginArtifactIndex.ResourceEntry>> copy = new LinkedHashMap<>();
        resources.forEach((name, entries) -> copy.put(name, List.copyOf(entries)));
        this.resources = Collections.unmodifiableMap(copy);
        this.artifacts = List.copyOf(artifacts);
    }

    public static SharedHostContractIndex create(List<Artifact> artifacts) throws IOException {
        List<Artifact> ordered = List.copyOf(artifacts);
        if (ordered.isEmpty()) {
            throw new IllegalArgumentException("No shared contract artifacts specified");
        }
        validateArtifacts(ordered);
        Map<String, Source> classes = new LinkedHashMap<>();
        Map<String, List<PluginArtifactIndex.ResourceEntry>> resources = new LinkedHashMap<>();
        for (Artifact artifact : ordered) {
            indexArchive(artifact, classes, resources);
        }
        return new SharedHostContractIndex(classes, resources, ordered);
    }

    private static void validateArtifacts(List<Artifact> ordered) {
        Set<String> ids = new LinkedHashSet<>();
        Set<Path> paths = new LinkedHashSet<>();
        for (Artifact artifact : ordered) {
            if (!ids.add(artifact.id())) {
                throw new IllegalArgumentException("Duplicate shared artifact: " + artifact.id());
            }
            if (!paths.add(artifact.path())) {
                throw new IllegalArgumentException("Ambiguous shared source " + artifact.path());
            }
        }
    }

    private static void indexArchive(Artifact artifact, Map<String, Source> classes,
                                     Map<String, List<PluginArtifactIndex.ResourceEntry>> resources) throws IOException {
        PluginArtifactIndex archive;
        try {
            archive = PluginArtifactIndex.create(List.of(artifact.path()));
        } catch (IOException failure) {
            throw new IOException("Cannot index shared artifact " + artifact.id()
                    + " at " + artifact.path(), failure);
        }
        for (PluginArtifactIndex.ClassEntry entry : archive.classes().values()) {
            if (isPrivateBridge(entry.binaryName())) {
                continue;
            }
            indexClass(artifact, entry, classes);
        }
        archive.resources().forEach((name, entries) ->
                resources.computeIfAbsent(name, ignored -> new ArrayList<>()).addAll(entries));
    }

    private static void indexClass(Artifact artifact, PluginArtifactIndex.ClassEntry entry, Map<String, Source> classes) {
        Source previous = classes.putIfAbsent(entry.binaryName(),
                new Source(artifact.id(), artifact.path(), entry.effectiveEntry()));
        if (previous != null) {
            throw new IllegalArgumentException("Ambiguous shared class " + entry.binaryName()
                    + " in " + previous.artifactId() + " (" + previous.archive() + ") and "
                    + artifact.id() + " (" + artifact.path() + ")");
        }
    }

    private static boolean isPrivateBridge(String binaryName) {
        return binaryName.equals(PRIVATE_BRIDGE) || binaryName.startsWith(PRIVATE_BRIDGE + "$");
    }

    public boolean isShared(String binaryName) {
        return classes.containsKey(binaryName);
    }

    public Map<String, Source> classes() {
        return classes;
    }

    public Map<String, List<PluginArtifactIndex.ResourceEntry>> resources() {
        return resources;
    }

    public List<Artifact> artifacts() {
        return artifacts;
    }

    public record Artifact(String id, Path path) {
        public Artifact {
            if (id == null || id.isBlank() || path == null) {
                throw new IllegalArgumentException("Artifact id and path are required");
            }
        }
    }

    public record Source(String artifactId, Path archive, String effectiveEntry) { }
}
