package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.runtime.artifact.SharedContractArtifacts;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Changes the working directory system property")
class IsolatedV2RuntimePreparerTest {

    @TempDir
    Path directory;

    private String previousWorkingDir;

    @AfterEach
    void restoreWorkingDirectory() {
        if (previousWorkingDir != null) {
            System.setProperty("workingDir", previousWorkingDir);
        } else {
            System.clearProperty("workingDir");
        }
    }

    @Test
    void whenCallPrepareThenCreatesV2LoaderWithoutPrivateLibrariesAndReusesHostIndex() throws Exception {
        try (URLClassLoader parent = host(false)) {
            IsolatedV2RuntimePreparer preparer = new IsolatedV2RuntimePreparer(parent);
            PluginJar first = plugin("first", descriptor("org.pacos:pacos-base:3.8.0"), true);
            PluginJar second = plugin("second", descriptor("org.pacos:pacos-base:3.8.0"), true);
            PluginJar firstRuntime = preparer.prepare(firstPlugin(), first);
            Object host = ReflectionTestUtils.getField(preparer, "host");
            PluginJar secondRuntime = preparer.prepare(secondPlugin(), second);
            assertSame(host, ReflectionTestUtils.getField(preparer, "host"));
            try {
                Class<?> privateClass = firstRuntime.getPluginClassLoader().loadClass(Payload.class.getName());
                assertSame(firstRuntime.getPluginClassLoader(), privateClass.getClassLoader());
                assertNotSame(privateClass, secondRuntime.getPluginClassLoader().loadClass(Payload.class.getName()));
            } finally {
                firstRuntime.closeClassLoader();
                secondRuntime.closeClassLoader();
            }
        }
    }

    @Test
    void whenCallPrepareConcurrentlyThenSharesOneHostIndex() throws Exception {
        try (URLClassLoader parent = host(false); var executor = Executors.newFixedThreadPool(2)) {
            IsolatedV2RuntimePreparer preparer = new IsolatedV2RuntimePreparer(parent);
            PluginJar first = plugin("first", descriptor("org.pacos:pacos-base:3.8.0"), true);
            PluginJar second = plugin("second", descriptor("org.pacos:pacos-base:3.8.0"), true);
            var a = executor.submit(() -> preparer.prepare(firstPlugin(), first));
            var b = executor.submit(() -> preparer.prepare(secondPlugin(), second));
            try (var firstRuntime = a.get().getPluginClassLoader();
                 var secondRuntime = b.get().getPluginClassLoader()) {
                assertNotNull(ReflectionTestUtils.getField(preparer, "host"));
                assertNotSame(firstRuntime, secondRuntime);
            }
        }
    }

    @Test
    void whenCallPrepareThenRejectsInvalidDescriptorAndMissingContractWithoutFallback() throws Exception {
        try (URLClassLoader parent = host(false)) {
            IsolatedV2RuntimePreparer preparer = new IsolatedV2RuntimePreparer(parent);
            PluginJar invalid = plugin("invalid", "{bad", false);
            assertTrue(invalid.hasV2Descriptor());
            assertThrows(IOException.class, () -> preparer.prepare(pluginDto("invalid"), invalid));
            PluginJar missing = plugin("missing", descriptor("missing:contract:1.0.0"), false);
            IOException failure = assertThrows(IOException.class,
                    () -> preparer.prepare(pluginDto("missing"), missing));
            assertTrue(failure.getMessage().contains("Missing host shared contract"));
        }
    }

    @Test
    void whenCallPrepareThenRejectsSharedClassCopy() throws Exception {
        try (URLClassLoader parent = host(true)) {
            IsolatedV2RuntimePreparer preparer = new IsolatedV2RuntimePreparer(parent);
            PluginJar archive = plugin("collision", descriptor("org.pacos:pacos-base:3.8.0"), true);
            long before = extractedDirectories();
            IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                    () -> preparer.prepare(pluginDto("collision"), archive));
            assertTrue(failure.getMessage().contains("SHARED_CLASS_COPY"));
            assertEquals(before, extractedDirectories());
        }
    }

    @Test
    void whenCallPrepareThenRejectsUnsupportedVersionWithoutFallback() throws Exception {
        try (URLClassLoader parent = host(false)) {
            IsolatedV2RuntimePreparer preparer = new IsolatedV2RuntimePreparer(parent);
            PluginJar archive = plugin("version", descriptor("org.pacos:pacos-base:3.8.0")
                    .replace("\"formatVersion\":2", "\"formatVersion\":3"), false);
            assertTrue(archive.hasV2Descriptor());
            IOException failure = assertThrows(IOException.class,
                    () -> preparer.prepare(pluginDto("version"), archive));
            assertTrue(failure.getMessage().contains("Unsupported plugin classpath format version"));
        }
    }

    @Test
    void whenCallPrepareAfterFailedPreparationThenAllowsRetry() throws Exception {
        try (URLClassLoader parent = host(false)) {
            IsolatedV2RuntimePreparer preparer = new IsolatedV2RuntimePreparer(parent);
            PluginJar invalid = plugin("retry", "{bad", true);
            assertThrows(IOException.class, () -> preparer.prepare(pluginDto("retry"), invalid));
            PluginJar corrected = plugin("retry", descriptor("org.pacos:pacos-base:3.8.0"), true);
            PluginJar runtime = preparer.prepare(pluginDto("retry"), corrected);
            try {
                assertSame(runtime.getPluginClassLoader(),
                        runtime.getPluginClassLoader().loadClass(Payload.class.getName()).getClassLoader());
            } finally {
                runtime.closeClassLoader();
            }
        }
    }

    @Test
    void whenCallPrepareAndCloseFourTimesThenReleasePrivateLibrariesAndClassLoaders() throws Exception {
        try (URLClassLoader parent = host(false)) {
            IsolatedV2RuntimePreparer preparer = new IsolatedV2RuntimePreparer(parent);
            Set<Path> baseline = extractedPaths();
            List<WeakReference<ClassLoader>> retired = new ArrayList<>();
            for (int cycle = 0; cycle < 4; cycle++) {
                PluginJar first = privatePlugin("first-" + cycle, "1.0");
                PluginJar second = privatePlugin("second-" + cycle, "2.0");
                PluginJar firstRuntime = preparer.prepare(pluginDto("first-" + cycle), first);
                PluginJar secondRuntime = preparer.prepare(pluginDto("second-" + cycle), second);
                PluginClassLoader firstLoader = (PluginClassLoader) firstRuntime.getPluginClassLoader();
                PluginClassLoader secondLoader = (PluginClassLoader) secondRuntime.getPluginClassLoader();
                assertNotSame(firstLoader, secondLoader);
                assertSame(firstLoader, firstLoader.loadClass(Payload.class.getName()).getClassLoader());
                assertSame(secondLoader, secondLoader.loadClass(Payload.class.getName()).getClassLoader());
                assertNotSame(firstLoader.loadClass(Payload.class.getName()),
                        secondLoader.loadClass(Payload.class.getName()));
                assertSame(parent.loadClass("java.lang.String"), firstLoader.loadClass("java.lang.String"));
                assertEquals("1.0", new String(firstLoader.getResourceAsStream("private-version.txt").readAllBytes(), StandardCharsets.UTF_8));
                assertEquals("2.0", new String(secondLoader.getResourceAsStream("private-version.txt").readAllBytes(), StandardCharsets.UTF_8));
                InputStream openStream = firstLoader.getResourceAsStream("private-version.txt");
                assertNotNull(openStream);
                retired.add(new WeakReference<>(firstLoader));
                retired.add(new WeakReference<>(secondLoader));
                assertEquals(baseline.size() + 2, extractedPaths().size());
                firstRuntime.closeClassLoader();
                assertEquals(true, ReflectionTestUtils.getField(firstLoader, "archiveClosed"));
                assertThrows(IOException.class, openStream::read);
                assertEquals(baseline.size() + 1, extractedPaths().size());
                assertEquals("2.0", new String(secondLoader.getResourceAsStream("private-version.txt").readAllBytes(), StandardCharsets.UTF_8));
                secondRuntime.closeClassLoader();
                assertEquals(true, ReflectionTestUtils.getField(secondLoader, "archiveClosed"));
                assertEquals(baseline, extractedPaths());
            }
            for (int attempt = 0; attempt < 30 && retired.stream().anyMatch(ref -> ref.get() != null); attempt++) {
                System.gc();
                Thread.sleep(100);
            }
            assertEquals(0, retired.stream().filter(ref -> ref.get() != null).count());
        }
    }

    private PluginJar privatePlugin(String name, String version) throws Exception {
        Path archive = new PluginJar(pluginDto(name)).getLibPath();
        Files.createDirectories(archive.getParent());
        Path nested = Files.createTempFile(directory, "private-", ".jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(nested))) {
            String entry = Payload.class.getName().replace('.', '/') + ".class";
            output.putNextEntry(new JarEntry(entry));
            try (var input = Payload.class.getResourceAsStream("/" + entry)) {
                input.transferTo(output);
            }
            output.closeEntry();
            output.putNextEntry(new JarEntry("private-version.txt"));
            output.write(version.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        byte[] bytes = Files.readAllBytes(nested);
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        String descriptor = "{\"formatVersion\":2,\"libraries\":[{\"gav\":\"test:private:" + version
                + "\",\"path\":\"META-INF/pacos/lib/private.jar\",\"sha256\":\"" + hash
                + "\"}],\"sharedContracts\":[]}";
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(archive))) {
            output.putNextEntry(new JarEntry(PluginClasspathDescriptor.ENTRY));
            output.write(descriptor.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            output.putNextEntry(new JarEntry("META-INF/pacos/lib/private.jar"));
            output.write(bytes);
            output.closeEntry();
        }
        return new PluginJar(pluginDto(name));
    }

    private static Set<Path> extractedPaths() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(path -> path.getFileName().toString().startsWith("pacos-plugin-libs-"))
                    .collect(Collectors.toSet());
        }
    }

    private static long extractedDirectories() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(path -> path.getFileName().toString().startsWith("pacos-plugin-libs-"))
                    .count();
        }
    }

    private PluginJar plugin(String name, String descriptor, boolean payload) throws Exception {
        PluginDTO plugin = pluginDto(name);
        Path archive = new PluginJar(plugin).getLibPath();
        Files.createDirectories(archive.getParent());
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(archive))) {
            output.putNextEntry(new JarEntry(PluginClasspathDescriptor.ENTRY));
            output.write(descriptor.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            if (payload) {
                String entry = Payload.class.getName().replace('.', '/') + ".class";
                output.putNextEntry(new JarEntry(entry));
                try (var input = Payload.class.getResourceAsStream("/" + entry)) {
                    input.transferTo(output);
                }
                output.closeEntry();
            }
        }
        return new PluginJar(plugin);
    }

    private URLClassLoader host(boolean includePayload) throws Exception {
        previousWorkingDir = System.getProperty("workingDir");
        System.setProperty("workingDir", directory.toString());
        List<URL> urls = new ArrayList<>();
        for (String id : SharedContractArtifacts.IDS) {
            String[] parts = id.split(":", 2);
            Path archive = Files.createTempFile(directory, "host-", ".jar");
            Properties properties = new Properties();
            properties.setProperty("groupId", parts[0]);
            properties.setProperty("artifactId", parts[1]);
            properties.setProperty("version", "3.8.0");
            try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(archive))) {
                output.putNextEntry(new JarEntry("META-INF/maven/" + parts[0] + "/" + parts[1] + "/pom.properties"));
                properties.store(output, null);
                output.closeEntry();
                if (includePayload && id.equals("org.pacos:pacos-base")) {
                    String entry = Payload.class.getName().replace('.', '/') + ".class";
                    output.putNextEntry(new JarEntry(entry));
                    try (var input = Payload.class.getResourceAsStream("/" + entry)) {
                        input.transferTo(output);
                    }
                    output.closeEntry();
                }
            }
            urls.add(archive.toUri().toURL());
        }
        return new URLClassLoader(urls.toArray(URL[]::new), null);
    }

    private static String descriptor(String contract) {
        return "{\"formatVersion\":2,\"libraries\":[],\"sharedContracts\":[\"" + contract + "\"]}";
    }

    private PluginDTO firstPlugin() { return pluginDto("first"); }
    private PluginDTO secondPlugin() { return pluginDto("second"); }

    private static PluginDTO pluginDto(String name) {
        PluginDTO plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName(name);
        plugin.setVersion("1.0.0");
        return plugin;
    }

    public static final class Payload { }
}
