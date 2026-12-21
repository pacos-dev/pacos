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

        indexClassOwnership(plugin, host, classes, diagnostics);
        reportDuplicateClasses(plugin, diagnostics);
        validateSealing(plugin, diagnostics);
        plugin.resources().forEach((name, entries) ->
                resources.put(name, entries.stream()
                        .map(entry -> new ResourceOwnership(entry.source(), entry.effectiveEntry(), Owner.PRIVATE))
                        .toList()));
        validateServices(plugin, classes, services, diagnostics);
        return new PluginArtifactOwnership(classes, resources, services, diagnostics);
    }

    private static void indexClassOwnership(PluginArtifactIndex plugin, SharedHostContractIndex host,
                                            Map<String, ClassOwnership> classes, List<Diagnostic> diagnostics) {
        host.classes().forEach((name, source) ->
                classes.put(name, new ClassOwnership(Owner.SHARED, source.archive(), source.effectiveEntry())));
        plugin.classes().forEach((name, entry) -> {
            if (!reportSharedClassCopy(name, entry, host, diagnostics)) {
                classes.put(name, new ClassOwnership(Owner.PRIVATE, entry.source(), entry.effectiveEntry()));
            }
        });
    }

    private static boolean reportSharedClassCopy(String name, PluginArtifactIndex.ClassEntry entry,
                                                 SharedHostContractIndex host, List<Diagnostic> diagnostics) {
        SharedHostContractIndex.Source shared = host.classes().get(name);
        if (shared == null) {
            return false;
        }
        diagnostics.add(new Diagnostic(Problem.SHARED_CLASS_COPY, name, List.of(shared.archive(), entry.source())));
        return true;
    }

    private static void reportDuplicateClasses(PluginArtifactIndex plugin, List<Diagnostic> diagnostics) {
        plugin.collisions().forEach((name, entries) ->
                diagnostics.add(new Diagnostic(Problem.DUPLICATE_CLASS, name,
                        entries.stream().map(PluginArtifactIndex.ClassEntry::source).toList())));
    }

    private static void validateSealing(PluginArtifactIndex plugin, List<Diagnostic> diagnostics) {
        plugin.packages().forEach((name, entries) -> {
            if (entries.size() > 1 && entries.stream().anyMatch(PluginArtifactIndex.PackageMetadata::sealed)) {
                diagnostics.add(new Diagnostic(Problem.SEALED_PACKAGE_CONFLICT, name,
                        entries.stream().map(PluginArtifactIndex.PackageMetadata::source).toList()));
            }
        });
    }

    private static void validateServices(PluginArtifactIndex plugin, Map<String, ClassOwnership> classes,
                                         Map<String, List<ServiceOwnership>> services, List<Diagnostic> diagnostics) {
        plugin.services().forEach((name, descriptors) -> {
            List<ServiceOwnership> resolved = new ArrayList<>();
            for (PluginArtifactIndex.ServiceDescriptor descriptor : descriptors) {
                resolved.add(validateServiceDescriptor(name, descriptor, classes, diagnostics));
            }
            services.put(name, resolved);
        });
    }

    private static ServiceOwnership validateServiceDescriptor(String name, PluginArtifactIndex.ServiceDescriptor descriptor,
                                                              Map<String, ClassOwnership> classes, List<Diagnostic> diagnostics) {
        ClassOwnership service = classes.get(name);
        boolean platformService = ClassLoader.getPlatformClassLoader().getResource(name.replace('.', '/') + ".class") != null;
        boolean orphan = service == null && !platformService;
        if (orphan) {
            diagnostics.add(new Diagnostic(Problem.ORPHAN_SERVICE_DESCRIPTOR, name, List.of(descriptor.source())));
        }
        List<ProviderOwnership> providers = new ArrayList<>();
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
        return new ServiceOwnership(name, descriptor.source(), descriptor.effectiveEntry(),
                service == null ? Owner.UNKNOWN : service.owner(), providers);
    }
}
