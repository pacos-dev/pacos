package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.core.component.plugin.manager.runtime.artifact.SharedContractArtifacts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostContractRuntimeIndexTest {

    @TempDir
    Path directory;

    @Test
    void whenCallCreateThenIndexesOnlyArchivesVisibleToRuntimeLoader() throws Exception {
        try (URLClassLoader loader = loader()) {
            HostContractRuntimeIndex host = HostContractRuntimeIndex.create(loader);
            assertEquals(SharedContractArtifacts.IDS.size(), host.index().artifacts().size());
            assertTrue(host.index().artifacts().stream().allMatch(artifact -> artifact.path().startsWith(directory)));
        }
    }

    @Test
    void whenCallCreateThenReportsMissingContractFromCoreOnlyMavenRuntime() {
        IOException failure = assertThrows(IOException.class,
                () -> HostContractRuntimeIndex.create(getClass().getClassLoader()));
        assertTrue(failure.getMessage().contains("jakarta.servlet:jakarta.servlet-api"));
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.ideServletJar", matches = ".+")
    void whenRunWithDevelopmentClassDirectoriesAndServletDependencyThenResolveHost() throws Exception {
        URL servlet = Path.of(System.getProperty("pacos.test.ideServletJar")).toUri().toURL();
        try (URLClassLoader loader = new URLClassLoader(new URL[]{servlet}, getClass().getClassLoader())) {
            HostContractRuntimeIndex host = HostContractRuntimeIndex.create(loader);
            assertEquals(SharedContractArtifacts.IDS.size(), host.index().artifacts().size());
            assertTrue(host.index().artifacts().stream().anyMatch(artifact ->
                    artifact.path().endsWith(Path.of("target", "classes"))));
        }
    }

    @Test
    void whenCallRequireContractsThenRejectsUnresolvedPatchMinorAndMissing() throws Exception {
        try (URLClassLoader loader = loader()) {
            HostContractRuntimeIndex host = HostContractRuntimeIndex.create(loader);
            String id = SharedContractArtifacts.IDS.getFirst();
            host.requireContracts(descriptor(id + ":3.8.0"));
            IOException patch = assertThrows(IOException.class,
                    () -> host.requireContracts(descriptor(id + ":3.8.1")));
            assertTrue(patch.getMessage().contains("Incompatible host shared contract"));
            IOException minor = assertThrows(IOException.class,
                    () -> host.requireContracts(descriptor(id + ":3.9.0")));
            assertTrue(minor.getMessage().contains("Incompatible host shared contract"));
            IOException incompatible = assertThrows(IOException.class,
                    () -> host.requireContracts(descriptor(id + ":4.0.0")));
            assertTrue(incompatible.getMessage().contains("Incompatible host shared contract"));
            IOException missing = assertThrows(IOException.class,
                    () -> host.requireContracts(descriptor("missing:contract:1.0.0")));
            assertTrue(missing.getMessage().contains("Missing host shared contract"));
        }
    }

    @Test
    void whenCallCreateThenReportsMissingRequiredArchive() throws Exception {
        try (URLClassLoader loader = loader(1)) {
            IOException failure = assertThrows(IOException.class, () -> HostContractRuntimeIndex.create(loader));
            assertTrue(failure.getMessage().contains("Missing host shared contract"));
        }
    }

    @Test
    void whenCallCreateWithDevelopmentVariableFieldClassesThenUsesAdjacentMavenMetadata() throws Exception {
        String id = "org.vaadin.addons.variable:variable-field";
        String witness = "org/vaadin/addons/variablefield/provider/VariableProvider.class";
        Path classes = Files.createDirectories(directory.resolve("variable-field/target/classes"));
        Path classFile = classes.resolve(witness);
        Files.createDirectories(classFile.getParent());
        try (var input = getClass().getClassLoader().getResourceAsStream(witness)) {
            Files.copy(java.util.Objects.requireNonNull(input), classFile);
        }
        Path metadata = classes.resolveSibling("maven-archiver/pom.properties");
        Files.createDirectories(metadata.getParent());
        Files.writeString(metadata, "groupId=org.vaadin.addons.variable\nartifactId=variable-field\nversion=2.2\n");
        try (URLClassLoader loader = loader(0, classes.toUri().toURL(), id)) {
            HostContractRuntimeIndex host = HostContractRuntimeIndex.create(loader);
            assertTrue(host.index().artifacts().stream().anyMatch(artifact -> artifact.path().equals(classes)));
        }
    }

    private static PluginClasspathDescriptor descriptor(String contract) {
        return new PluginClasspathDescriptor(2, List.of(), List.of(contract));
    }

    private URLClassLoader loader() throws IOException {
        return loader(0);
    }

    private URLClassLoader loader(int skip) throws IOException {
        return loader(skip, null, null);
    }

    private URLClassLoader loader(int skip, URL developmentClasses, String omittedId) throws IOException {
        List<URL> urls = new ArrayList<>();
        if (developmentClasses != null) urls.add(developmentClasses);
        for (String id : SharedContractArtifacts.IDS.subList(skip, SharedContractArtifacts.IDS.size())) {
            if (id.equals(omittedId)) continue;
            String[] parts = id.split(":", 2);
            Path archive = Files.createTempFile(directory, "contract-", ".jar");
            Properties properties = new Properties();
            properties.setProperty("groupId", parts[0]);
            properties.setProperty("artifactId", parts[1]);
            properties.setProperty("version", "3.8.0");
            try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(archive))) {
                output.putNextEntry(new JarEntry("META-INF/maven/" + parts[0] + "/" + parts[1] + "/pom.properties"));
                properties.store(output, null);
                output.closeEntry();
            }
            urls.add(archive.toUri().toURL());
        }
        return new URLClassLoader(urls.toArray(URL[]::new), null);
    }
}
