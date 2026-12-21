package org.pacos.core.component.plugin.manager.runtime;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.core.component.plugin.manager.runtime.artifact.SharedHostContractIndex;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginClassLoaderV2Test {

    @TempDir
    Path directory;

    @Test
    void whenCallLoadClassThenKeepsSharedIdentityAndPrivateStateSeparate() throws Exception {
        Fixture fixture = fixture();
        try (URLClassLoader parent = fixture.parent();
             PluginClassLoader a = fixture.open(fixture.pluginA(), parent);
             PluginClassLoader b = fixture.open(fixture.pluginB(), parent)) {
            Class<?> contract = parent.loadClass("api.Contract");
            assertSame(contract, a.loadClass("api.Contract"));
            assertSame(contract, b.loadClass("api.Contract"));
            Class<?> aVersion = a.loadClass("impl.Version");
            Class<?> bVersion = b.loadClass("impl.Version");
            assertNotSame(aVersion, bVersion);
            assertEquals("host", parent.loadClass("impl.Version").getMethod("value").invoke(null));
            assertEquals("a", aVersion.getMethod("value").invoke(null));
            assertEquals("b", bVersion.getMethod("value").invoke(null));
            aVersion.getField("state").setInt(null, 7);
            assertEquals(7, aVersion.getField("state").getInt(null));
            assertEquals(0, bVersion.getField("state").getInt(null));
            Object provider = a.loadClass("impl.Provider").getConstructor().newInstance();
            assertTrue(contract.isInstance(provider));
        }
    }

    @Test
    void whenCallLoadClassThenRejectsUnknownAndDoesNotFallBack() throws Exception {
        Fixture fixture = fixture();
        try (URLClassLoader parent = fixture.parent();
             PluginClassLoader loader = fixture.open(fixture.pluginA(), parent)) {
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass("host.Incidental"));
            assertSame(javax.sql.DataSource.class, loader.loadClass("javax.sql.DataSource"));
        }
        try (URLClassLoader parent = fixture.parentWithoutContracts();
             PluginClassLoader loader = fixture.open(fixture.pluginA(), parent)) {
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass("api.Contract"));
        }
    }

    @Test
    void whenCallLoadClassThenDoesNotFallBackAfterPrivateArchiveDisappears() throws Exception {
        Fixture fixture = fixture();
        try (URLClassLoader parent = fixture.parent();
             PluginClassLoader loader = fixture.open(fixture.pluginA(), parent)) {
            Files.delete(fixture.pluginA());
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass("impl.Version"));
            assertEquals("host", parent.loadClass("impl.Version").getMethod("value").invoke(null));
        }
    }

    @Test
    void whenCallLoadClassThenDefinesBridgeFromHostCodeSource() throws Exception {
        Fixture fixture = fixture();
        try (URLClassLoader parent = fixture.parent();
             PluginClassLoader loader = fixture.open(fixture.pluginA(), parent)) {
            Class<?> bridge = loader.loadClass("org.pacos.runtime.spring.IsolatedSpringRuntime");
            assertSame(loader, bridge.getClassLoader());
            assertEquals(fixture.host().toUri().toURL(),
                    bridge.getProtectionDomain().getCodeSource().getLocation());
            assertNotSame(parent.loadClass(bridge.getName()), bridge);
        }
    }

    @Test
    void whenCallGetResourcesThenKeepsOrderedLocalResourcesAndSharedDescriptors() throws Exception {
        Fixture fixture = fixture();
        try (URLClassLoader parent = fixture.parent();
             PluginClassLoader loader = fixture.open(fixture.pluginA(), parent)) {
            List<URL> resources = list(loader.getResources("same.txt"));
            assertEquals(2, resources.size());
            assertEquals(resources.getFirst(), loader.getResource("same.txt"));
            assertEquals(2, list(loader.getResources("META-INF/services/api.Contract")).size());
            assertEquals(1, list(loader.getResources("META-INF/services/api.Private")).size());
            assertEquals(1, list(loader.getResources("db/migration/test.sql")).size());
            assertEquals(1, list(loader.getResources("META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")).size());
            assertEquals(0, list(loader.getResources("host-only.txt")).size());
        }
    }

    @Test
    void whenCallServiceLoaderThenLoadsPrivateAndSharedProviders() throws Exception {
        Fixture fixture = fixture();
        try (URLClassLoader parent = fixture.parent();
             PluginClassLoader loader = fixture.open(fixture.pluginA(), parent)) {
            Class<?> shared = parent.loadClass("api.Contract");
            List<?> providers = ServiceLoader.load((Class<Object>) shared, loader).stream()
                    .map(Supplier::get).toList();
            assertEquals(2, providers.size());
            assertTrue(providers.stream().allMatch(shared::isInstance));
            Class<?> privateService = loader.loadClass("api.Private");
            List<?> privateProviders = ServiceLoader.load((Class<Object>) privateService, loader).stream()
                    .map(Supplier::get).toList();
            assertEquals(1, privateProviders.size());
            assertTrue(privateService.isInstance(privateProviders.getFirst()));
        }
    }

    @Test
    void whenCallServiceLoaderThenRejectsIncompatibleProvider() throws Exception {
        Fixture fixture = fixture();
        Path badDir = compile("bad", Map.of(
                "bad.Provider", "package bad; public class Provider {}"), List.of());
        Path bad = jar("bad", badDir, Map.of(
                "META-INF/services/api.Contract", "bad.Provider\n".getBytes()));
        try (URLClassLoader parent = fixture.parent();
             PluginClassLoader loader = PluginClassLoader.openV2(List.of(bad), fixture.index(), parent)) {
            Class<?> contract = parent.loadClass("api.Contract");
            ServiceLoader<Object> services = ServiceLoader.load((Class<Object>) contract, loader);
            try (var providers = services.stream()) {
                assertThrows(ServiceConfigurationError.class, providers::toList);
            }
        }
    }

    @Test
    void whenCallLoadClassConcurrentlyThenDefinesOneClass() throws Exception {
        Fixture fixture = fixture();
        try (URLClassLoader parent = fixture.parent();
             PluginClassLoader loader = fixture.open(fixture.pluginA(), parent);
             var executor = Executors.newFixedThreadPool(8)) {
            List<java.util.concurrent.Future<Class<?>>> results = new ArrayList<>();
            for (int i = 0; i < 32; i++) {
                results.add(executor.submit(() -> loader.loadClass("impl.Version")));
            }
            Class<?> first = results.getFirst().get();
            for (var result : results) {
                assertSame(first, result.get());
            }
        }
    }

    @Test
    void whenCallOpenV2ThenRejectsInvalidOwnershipAndBridgeCopy() throws Exception {
        Fixture fixture = fixture();
        Path duplicate = jar("duplicate", Map.of("impl/Version.class", new byte[0]));
        try (URLClassLoader parent = fixture.parent()) {
            var duplicateArchives = List.of(fixture.pluginA(), duplicate);
            var index = fixture.index();
            assertThrows(IllegalArgumentException.class,
                    () -> PluginClassLoader.openV2(duplicateArchives, index, parent));
            Path bridgeCopy = jar("bridge-copy", Map.of(
                    "org/pacos/runtime/spring/IsolatedSpringRuntime.class", new byte[0]));
            var bridgeArchives = List.of(bridgeCopy);
            assertThrows(IllegalArgumentException.class,
                    () -> PluginClassLoader.openV2(bridgeArchives, index, parent));
        }
    }

    @Test
    void whenCallCloseThenReleasesArchiveHandlesAndPreservesLegacyPolicy() throws Exception {
        Fixture fixture = fixture();
        try (URLClassLoader parent = fixture.parent()) {
            PluginClassLoader loader = fixture.open(fixture.pluginA(), parent);
            assertTrue(loader.getResourceAsStream("same.txt").read() >= 0);
            loader.close();
            Files.delete(fixture.pluginA());
            assertFalse(Files.exists(fixture.pluginA()));
            try (PluginClassLoader legacy = new PluginClassLoader(new URL[0], parent);
                 PluginClassLoader v1 = new PluginClassLoader(new URL[0], parent,
                         PluginClassLoadingPolicy.isolated("sample"))) {
                assertSame(parent.loadClass("api.Contract"), legacy.loadClass("api.Contract"));
                assertSame(parent.loadClass("api.Contract"), v1.loadClass("api.Contract"));
            }
        }
    }

    private Fixture fixture() throws Exception {
        Path hostDir = compile("host", Map.of(
                "api.Contract", "package api; public interface Contract { String value(); }",
                "host.Provider", "package host; public class Provider implements api.Contract { public String value(){return \"host\";} }",
                "org.pacos.runtime.spring.IsolatedSpringRuntime",
                "package org.pacos.runtime.spring; public class IsolatedSpringRuntime {}"), List.of());
        Path host = jar("host", hostDir, Map.of(
                "META-INF/services/api.Contract", "host.Provider\n".getBytes()));
        Path incidentalDir = compile("incidental", Map.of(
                "impl.Version", "package impl; public class Version { public static int state; public static String value(){return \"host\";} }",
                "host.Incidental", "package host; public class Incidental {}"), List.of());
        Path incidental = jar("incidental", incidentalDir, Map.of("host-only.txt", "secret".getBytes()));
        Path aDir = compile("a", Map.of(
                "api.Private", "package api; public interface Private { String value(); }",
                "impl.Version", "package impl; public class Version { public static int state; public static String value(){return \"a\";} }",
                "impl.Provider", "package impl; public class Provider implements api.Contract, api.Private { public String value(){return \"a\";} }"),
                List.of(hostDir));
        Path bDir = compile("b", Map.of(
                "impl.Version", "package impl; public class Version { public static int state; public static String value(){return \"b\";} }"),
                List.of(hostDir));
        Path a = jar("a", aDir, Map.of(
                "same.txt", "outer".getBytes(),
                "db/migration/test.sql", "select 1".getBytes(),
                "META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports", "test".getBytes(),
                "META-INF/services/api.Contract", "impl.Provider\n".getBytes(),
                "META-INF/services/api.Private", "impl.Provider\n".getBytes()));
        Path aNested = jar("a-nested", Map.of("same.txt", "nested".getBytes()));
        Path b = jar("b", bDir, Map.of());
        return new Fixture(host, incidental, a, aNested, b);
    }

    private Path compile(String name, Map<String, String> sources, List<Path> classpath) throws IOException {
        Path root = directory.resolve(name + "-src");
        Path output = directory.resolve(name + "-classes");
        Files.createDirectories(output);
        List<String> files = new ArrayList<>();
        sources.forEach((type, source) -> {
            try {
                Path file = root.resolve(type.replace('.', '/') + ".java");
                Files.createDirectories(file.getParent());
                Files.writeString(file, source);
                files.add(file.toString());
            } catch (IOException failure) {
                throw new IllegalStateException(failure);
            }
        });
        List<String> args = new ArrayList<>(List.of("-proc:none", "-d", output.toString()));
        if (!classpath.isEmpty()) {
            args.add("-classpath");
            args.add(classpath.getFirst().toString());
        }
        args.addAll(files);
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)));
        return output;
    }

    private Path jar(String name, Path classes, Map<String, byte[]> resources) throws IOException {
        Map<String, byte[]> entries = new java.util.LinkedHashMap<>(resources);
        try (var files = Files.walk(classes)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                entries.put(classes.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
            }
        }
        return jar(name, entries);
    }

    private Path jar(String name, Map<String, byte[]> entries) throws IOException {
        Path path = directory.resolve(name + ".jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(path))) {
            for (var entry : entries.entrySet()) {
                output.putNextEntry(new JarEntry(entry.getKey()));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return path;
    }

    private static List<URL> list(Enumeration<URL> enumeration) {
        return java.util.Collections.list(enumeration);
    }

    private record Fixture(Path host, Path incidental, Path pluginA, Path nestedA, Path pluginB) {
        SharedHostContractIndex index() throws IOException {
            return SharedHostContractIndex.create(List.of(
                    new SharedHostContractIndex.Artifact("org.pacos:pacos-core", host)));
        }
        URLClassLoader parent() throws IOException {
            return new URLClassLoader(new URL[]{host.toUri().toURL(), incidental.toUri().toURL()},
                    PluginClassLoaderV2Test.class.getClassLoader());
        }
        URLClassLoader parentWithoutContracts() throws IOException {
            return new URLClassLoader(new URL[]{incidental.toUri().toURL()},
                    PluginClassLoaderV2Test.class.getClassLoader());
        }
        PluginClassLoader open(Path plugin, ClassLoader parent) throws IOException {
            return PluginClassLoader.openV2(plugin.equals(pluginA) ? List.of(plugin, nestedA) : List.of(plugin),
                    index(), parent);
        }
    }
}
