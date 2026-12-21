package org.pacos.core.component.plugin.manager.runtime.artifact;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable ownership assessment; UNKNOWN is a first-class result for absent classes. */
public final class PluginArtifactOwnership {

    public enum Owner { SHARED, PRIVATE, UNKNOWN }
    public enum Problem { SHARED_CLASS_COPY, DUPLICATE_CLASS, SEALED_PACKAGE_CONFLICT, MISSING_PROVIDER, ORPHAN_SERVICE_DESCRIPTOR }

    private final Map<String, ClassOwnership> classes;
    private final Map<String, List<ResourceOwnership>> resources;
    private final Map<String, List<ServiceOwnership>> services;
    private final List<Diagnostic> diagnostics;

    PluginArtifactOwnership(Map<String, ClassOwnership> classes,
                            Map<String, List<ResourceOwnership>> resources,
                            Map<String, List<ServiceOwnership>> services,
                            List<Diagnostic> diagnostics) {
        this.classes = Collections.unmodifiableMap(new LinkedHashMap<>(classes));
        this.resources = copyLists(resources);
        this.services = copyLists(services);
        this.diagnostics = List.copyOf(diagnostics);
    }

    private static <T> Map<String, List<T>> copyLists(Map<String, List<T>> source) {
        Map<String, List<T>> copy = new LinkedHashMap<>();
        source.forEach((name, entries) -> copy.put(name, List.copyOf(entries)));
        return Collections.unmodifiableMap(copy);
    }

    public ClassOwnership classOwnership(String binaryName) {
        return classes.getOrDefault(binaryName, new ClassOwnership(Owner.UNKNOWN, null, null));
    }

    public Map<String, ClassOwnership> classes() { return classes; }
    public Map<String, List<ResourceOwnership>> resources() { return resources; }
    public Map<String, List<ServiceOwnership>> services() { return services; }
    public List<Diagnostic> diagnostics() { return diagnostics; }
    public boolean valid() { return diagnostics.stream().allMatch(d -> d.problem() == Problem.ORPHAN_SERVICE_DESCRIPTOR); }

    public record ClassOwnership(Owner owner, Path source, String effectiveEntry) { }
    public record ResourceOwnership(Path source, String effectiveEntry, Owner owner) { }
    public record ProviderOwnership(String binaryName, Owner owner, Path source) { }
    public record ServiceOwnership(String service, Path source, String effectiveEntry,
                                   Owner interfaceOwner, List<ProviderOwnership> providers) {
        public ServiceOwnership { providers = List.copyOf(providers); }
    }
    public record Diagnostic(Problem problem, String name, List<Path> sources) {
        public Diagnostic { sources = List.copyOf(sources); }
    }
}
