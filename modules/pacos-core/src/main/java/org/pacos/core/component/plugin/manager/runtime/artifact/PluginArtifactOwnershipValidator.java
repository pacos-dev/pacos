package org.pacos.core.component.plugin.manager.runtime.artifact;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactOwnership.ClassOwnership;
import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactOwnership.Diagnostic;
import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactOwnership.Owner;
import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactOwnership.Problem;
import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactOwnership.ProviderOwnership;
import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactOwnership.ResourceOwnership;
import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactOwnership.ServiceOwnership;

/** Compares already-built indexes without inspecting bytecode or changing runtime delegation. */
public final class PluginArtifactOwnershipValidator {

    private PluginArtifactOwnershipValidator() { }

    public static PluginArtifactOwnership validate(PluginArtifactIndex plugin,
                                                   SharedHostContractIndex host) {
        Map<String, ClassOwnership> classes = new LinkedHashMap<>();
        Map<String, List<ResourceOwnership>> resources = new LinkedHashMap<>();
        Map<String, List<ServiceOwnership>> services = new LinkedHashMap<>();
        List<Diagnostic> diagnostics = new ArrayList<>();

        host.classes().forEach((name, source) ->
                classes.put(name, new ClassOwnership(Owner.SHARED, source.archive(), source.effectiveEntry())));
        plugin.classes().forEach((name, entry) -> {
            SharedHostContractIndex.Source shared = host.classes().get(name);
            if (shared != null) {
                diagnostics.add(new Diagnostic(Problem.SHARED_CLASS_COPY, name,
                        List.of(shared.archive(), entry.source())));
            } else {
                classes.put(name, new ClassOwnership(Owner.PRIVATE, entry.source(), entry.effectiveEntry()));
            }
        });
        plugin.collisions().forEach((name, entries) ->
                diagnostics.add(new Diagnostic(Problem.DUPLICATE_CLASS, name,
                        entries.stream().map(PluginArtifactIndex.ClassEntry::source).toList())));
        plugin.packages().forEach((name, entries) -> {
            if (entries.size() > 1 && entries.stream().anyMatch(PluginArtifactIndex.PackageMetadata::sealed)) {
                diagnostics.add(new Diagnostic(Problem.SEALED_PACKAGE_CONFLICT, name,
                        entries.stream().map(PluginArtifactIndex.PackageMetadata::source).toList()));
            }
        });
        plugin.resources().forEach((name, entries) ->
                resources.put(name, entries.stream()
                        .map(entry -> new ResourceOwnership(entry.source(), entry.effectiveEntry(), Owner.PRIVATE))
                        .toList()));
        plugin.services().forEach((name, descriptors) -> {
            List<ServiceOwnership> resolved = new ArrayList<>();
            for (PluginArtifactIndex.ServiceDescriptor descriptor : descriptors) {
                List<ProviderOwnership> providers = new ArrayList<>();
                ClassOwnership service = classes.get(name);
                boolean platformService = ClassLoader.getPlatformClassLoader().getResource(name.replace('.', '/') + ".class") != null;
                boolean orphan = service == null && !platformService;
                if (orphan) {
                    diagnostics.add(new Diagnostic(Problem.ORPHAN_SERVICE_DESCRIPTOR, name, List.of(descriptor.source())));
                }
                for (String provider : descriptor.providers()) {
                    ClassOwnership ownership = classes.get(provider);
                    Owner owner = ownership == null ? Owner.UNKNOWN : ownership.owner();
                    Path source = ownership == null ? null : ownership.source();
                    providers.add(new ProviderOwnership(provider, owner, source));
                    if (owner == Owner.UNKNOWN && !orphan) {
                        diagnostics.add(new Diagnostic(Problem.MISSING_PROVIDER, provider,
                                List.of(descriptor.source())));
                    }
                }
                resolved.add(new ServiceOwnership(name, descriptor.source(), descriptor.effectiveEntry(),
                        service == null ? Owner.UNKNOWN : service.owner(), providers));
            }
            services.put(name, resolved);
        });
        return new PluginArtifactOwnership(classes, resources, services, diagnostics);
    }
}
