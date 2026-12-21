package org.pacos.core.component.plugin.manager.runtime.artifact;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginArtifactOwnershipValidatorTest {

    @TempDir
    Path directory;

    @Test
    void whenCallValidateThenSeparatesSharedPrivateAndUnknownClasses() throws IOException {
        Path host = jar("host", false, Map.of("api/Service.class", ""));
        Path plugin = jar("plugin", false, Map.of("impl/Provider.class", ""));
        PluginArtifactOwnership ownership = validate(List.of(plugin), host);
        assertEquals(PluginArtifactOwnership.Owner.SHARED, ownership.classOwnership("api.Service").owner());
        assertEquals(PluginArtifactOwnership.Owner.PRIVATE, ownership.classOwnership("impl.Provider").owner());
        assertEquals(PluginArtifactOwnership.Owner.UNKNOWN, ownership.classOwnership("absent.Type").owner());
        assertTrue(ownership.valid());
    }

    @Test
    void whenCallValidateThenReportsSharedClassCopyWithSources() throws IOException {
        Path host = jar("host", false, Map.of("api/Service.class", ""));
        Path plugin = jar("plugin", false, Map.of("api/Service.class", ""));
        PluginArtifactOwnership ownership = validate(List.of(plugin), host);
        assertFalse(ownership.valid());
        assertEquals(new PluginArtifactOwnership.Diagnostic(
                PluginArtifactOwnership.Problem.SHARED_CLASS_COPY, "api.Service", List.of(host, plugin)),
                ownership.diagnostics().getFirst());
    }

    @Test
    void whenCallValidateThenReportsOuterAndNestedClassDuplicates() throws IOException {
        Path host = jar("host", false, Map.of());
        Path outer = jar("outer", false, Map.of("a/One.class", ""));
        Path nested = jar("nested", false, Map.of("a/One.class", ""));
        PluginArtifactOwnership ownership = validate(List.of(outer, nested), host);
        assertTrue(ownership.diagnostics().contains(new PluginArtifactOwnership.Diagnostic(
                PluginArtifactOwnership.Problem.DUPLICATE_CLASS, "a.One", List.of(outer, nested))));
    }

    @Test
    void whenCallValidateThenReportsNestedClassDuplicates() throws IOException {
        Path host = jar("host", false, Map.of());
        Path outer = jar("outer", false, Map.of());
        Path first = jar("first", false, Map.of("a/One.class", ""));
        Path second = jar("second", false, Map.of("a/One.class", ""));
        PluginArtifactOwnership ownership = validate(List.of(outer, first, second), host);
        assertTrue(ownership.diagnostics().contains(new PluginArtifactOwnership.Diagnostic(
                PluginArtifactOwnership.Problem.DUPLICATE_CLASS, "a.One", List.of(first, second))));
    }

    @Test
    void whenCallValidateThenReportsSealedPackageAcrossSources() throws IOException {
        Path host = jar("host", false, Map.of());
        Path outer = jar("outer", true, Map.of("a/One.class", ""));
        Path nested = jar("nested", false, Map.of("a/Two.class", ""));
        PluginArtifactOwnership ownership = validate(List.of(outer, nested), host);
        assertTrue(ownership.diagnostics().contains(new PluginArtifactOwnership.Diagnostic(
                PluginArtifactOwnership.Problem.SEALED_PACKAGE_CONFLICT, "a", List.of(outer, nested))));
    }

    @Test
    void whenCallValidateThenKeepsPrivateBridgeAndRepeatedResources() throws IOException {
        Path host = jar("host", false, Map.of(
                "org/pacos/runtime/spring/IsolatedSpringRuntime.class", "",
                "api/Service.class", ""));
        Path outer = jar("outer", false, Map.of("same.txt", "",
                "org/pacos/runtime/spring/IsolatedSpringRuntime.class", ""));
        Path nested = jar("nested", false, Map.of("same.txt", ""));
        PluginArtifactOwnership ownership = validate(List.of(outer, nested), host);
        assertEquals(PluginArtifactOwnership.Owner.PRIVATE,
                ownership.classOwnership("org.pacos.runtime.spring.IsolatedSpringRuntime").owner());
        assertEquals(List.of(outer, nested), ownership.resources().get("same.txt").stream()
                .map(PluginArtifactOwnership.ResourceOwnership::source).toList());
        assertTrue(ownership.valid());
    }

    @Test
    void whenCallValidateThenClassifiesPrivateAndSharedServices() throws IOException {
        Path host = jar("host", false, Map.of("api/Shared.class", "", "host/Provider.class", ""));
        Path plugin = jar("plugin", false, Map.of(
                "api/Private.class", "",
                "impl/Provider.class", "",
                "META-INF/services/api.Shared", "host.Provider\nimpl.Provider\n",
                "META-INF/services/api.Private", "impl.Provider\n"));
        PluginArtifactOwnership ownership = validate(List.of(plugin), host);
        assertEquals(PluginArtifactOwnership.Owner.SHARED,
                ownership.services().get("api.Shared").getFirst().interfaceOwner());
        assertEquals(List.of(PluginArtifactOwnership.Owner.SHARED, PluginArtifactOwnership.Owner.PRIVATE),
                ownership.services().get("api.Shared").getFirst().providers().stream()
                        .map(PluginArtifactOwnership.ProviderOwnership::owner).toList());
        assertEquals(PluginArtifactOwnership.Owner.PRIVATE,
                ownership.services().get("api.Private").getFirst().interfaceOwner());
        assertTrue(ownership.valid());
    }

    @Test
    void whenCallValidateThenWarnsAboutOrphanServiceDescriptor() throws IOException {
        Path host = jar("host", false, Map.of());
        Path plugin = jar("plugin", false, Map.of(
                "META-INF/services/absent.Service", "absent.Provider\n"));
        PluginArtifactOwnership ownership = validate(List.of(plugin), host);
        assertEquals(PluginArtifactOwnership.Owner.UNKNOWN,
                ownership.services().get("absent.Service").getFirst().interfaceOwner());
        assertEquals(PluginArtifactOwnership.Owner.UNKNOWN,
                ownership.services().get("absent.Service").getFirst().providers().getFirst().owner());
        assertEquals(new PluginArtifactOwnership.Diagnostic(
                PluginArtifactOwnership.Problem.ORPHAN_SERVICE_DESCRIPTOR, "absent.Service", List.of(plugin)),
                ownership.diagnostics().getFirst());
        assertTrue(ownership.valid());
    }

    @Test
    void whenCallValidateWithMissingProviderForKnownServiceThenRejectArtifact() throws IOException {
        Path host = jar("host", false, Map.of("api/Service.class", ""));
        Path plugin = jar("plugin", false, Map.of("META-INF/services/api.Service", "absent.Provider\n"));
        PluginArtifactOwnership ownership = validate(List.of(plugin), host);
        assertFalse(ownership.valid());
        assertEquals(PluginArtifactOwnership.Problem.MISSING_PROVIDER, ownership.diagnostics().getFirst().problem());
    }

    @Test
    void whenCallValidateWithMissingProviderForJdkServiceThenRejectArtifact() throws IOException {
        Path host = jar("host", false, Map.of());
        Path plugin = jar("plugin", false, Map.of("META-INF/services/java.sql.Driver", "absent.Provider\n"));
        PluginArtifactOwnership ownership = validate(List.of(plugin), host);
        assertFalse(ownership.valid());
        assertEquals(PluginArtifactOwnership.Problem.MISSING_PROVIDER, ownership.diagnostics().getFirst().problem());
    }

    @Test
    void whenCallValidateThenProducesDeterministicImmutableModel() throws IOException {
        Path host = jar("host", false, Map.of("api/Shared.class", ""));
        Path outer = jar("outer", false, Map.of("api/Shared.class", "", "a/One.class", "", "same.txt", ""));
        Path nested = jar("nested", false, Map.of("a/One.class", "", "same.txt", ""));
        PluginArtifactOwnership first = validate(List.of(outer, nested), host);
        PluginArtifactOwnership second = validate(List.of(outer, nested), host);
        assertEquals(first.diagnostics(), second.diagnostics());
        assertEquals(first.classes(), second.classes());
        assertEquals(first.resources(), second.resources());
        var classes = first.classes();
        var resources = first.resources().get("same.txt");
        var diagnostics = first.diagnostics();
        assertThrows(UnsupportedOperationException.class, classes::clear);
        assertThrows(UnsupportedOperationException.class, resources::clear);
        assertThrows(UnsupportedOperationException.class, diagnostics::clear);
    }

    private PluginArtifactOwnership validate(List<Path> pluginArchives, Path hostArchive) throws IOException {
        PluginArtifactIndex plugin = PluginArtifactIndex.create(pluginArchives);
        SharedHostContractIndex host = SharedHostContractIndex.create(
                List.of(new SharedHostContractIndex.Artifact("host:contract", hostArchive)));
        return PluginArtifactOwnershipValidator.validate(plugin, host);
    }

    private Path jar(String name, boolean sealed, Map<String, String> entries) throws IOException {
        Path path = directory.resolve(name + ".jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Sealed", Boolean.toString(sealed));
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(path), manifest)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue().getBytes());
                output.closeEntry();
            }
        }
        return path;
    }
}
