package org.pacos.starter;

import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.config.jdbc.DataSourceLoader;
import org.pacos.config.jdbc.ModuleJDBCService;
import org.pacos.config.jdbc.ModuleLoader;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.DependencyResolverException;
import org.pacos.config.repository.PomDependencyResolver;
import org.pacos.config.repository.RepositoryClient;
import org.pacos.config.repository.data.AppArtifact;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Changes starter working directory and repository properties")
class SnapshotEngineInstallationTest {

    private static final String BASE = "3.8.0-SNAPSHOT";
    private static final String FIRST = "3.8.0-20261214.120000-9";
    private static final String SECOND = "3.8.0-20261214.120000-10";
    private static final String MANIFEST = "/repo/org/pacos/info/module/";
    private static final String ENGINE = "/repo/org/pacos/engine/";
    private static final String CORE = "/repo/org/pacos/pacos-core/";

    @TempDir
    Path directory;
    private final Map<String, byte[]> responses = new ConcurrentHashMap<>();
    private final Map<String, String> previous = new HashMap<>();
    private HttpServer server;
    private DataSource dataSource;
    private EngineInstaller installer;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = responses.get(exchange.getRequestURI().getPath());
            if (body == null) {
                exchange.sendResponseHeaders(404, -1);
            } else if ("HEAD".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Content-Length", Integer.toString(body.length));
                exchange.sendResponseHeaders(200, -1);
            } else {
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
        property("workingDir", directory.toString());
        property("pacos.environment", "test");
        property("spring.datasource.url", "jdbc:hsqldb:mem:snapshot_" +
                UUID.randomUUID().toString().replace("-", "") + ";DB_CLOSE_DELAY=-1");
        property("module.list.repo.url", "http://127.0.0.1:" + server.getAddress().getPort() + "/repo");
        property("version", BASE);
        dataSource = DataSourceLoader.load();
        installer = new EngineInstaller(dataSource);
    }

    @AfterEach
    void cleanUp() throws Exception {
        try {
            if (dataSource != null) {
                try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
                    statement.execute("SHUTDOWN");
                }
            }
        } finally {
            if (server != null) {
                server.stop(0);
            }
            previous.forEach((key, value) -> {
                if (value == null) {
                    System.clearProperty(key);
                } else {
                    System.setProperty(key, value);
                }
            });
        }
    }

    @Test
    void whenInstallSnapshotThenPersistExactArtifactsAndRestoreMissingBuildWithoutUpdating() throws Exception {
        publish(FIRST);
        var engine = installer.getEngineArtifact();
        var jdbc = new ModuleJDBCService(dataSource);
        var core = new AppArtifact("org.pacos", "pacos-core", FIRST);
        assertEquals(new AppArtifact("org.pacos", "engine", FIRST), engine);
        assertEquals(FIRST, jdbc.getInstalledSystemVersion());
        assertEquals(List.of(core), jdbc.loadActiveModules());
        assertTrue(installer.isValidInstallation());
        assertEquals(List.of(WorkingDir.getLibPath().resolve(core.getJarPath())), ModuleLoader.load());
        byte[] original = Files.readAllBytes(WorkingDir.getLibPath().resolve(core.getJarPath()));

        publish(SECOND);
        var next = RepositoryClient.loadModule();
        assertEquals(SECOND, next.version());
        assertNotEquals(jdbc.getInstalledSystemVersion(), next.version());
        var nextModules = PomDependencyResolver.resolveModules(next.modules());
        assertTrue(nextModules.stream().allMatch(module -> SECOND.equals(module.version())));
        assertEquals(engine, installer.getEngineArtifact());
        assertEquals(FIRST, jdbc.getInstalledSystemVersion());

        Files.delete(WorkingDir.getLibPath().resolve(core.getJarPath()));
        assertEquals(engine, installer.getEngineArtifact());
        assertArrayEquals(original, Files.readAllBytes(WorkingDir.getLibPath().resolve(core.getJarPath())));
        assertEquals(List.of(core), jdbc.loadActiveModules());
    }

    @Test
    void whenSnapshotManifestReferencesStableEngineThenResolveItFromSameRepository() throws Exception {
        publish(FIRST);
        put(MANIFEST + BASE + "/module-" + FIRST + ".json", """
                {"version":"3.8.0-SNAPSHOT","modules":[
                {"groupId":"org.pacos","artifactName":"engine","version":"25.3.7"},
                {"groupId":"org.pacos","artifactName":"pacos-core","version":"3.8.0-SNAPSHOT"}]}
                """.getBytes(StandardCharsets.UTF_8));
        put(ENGINE + "25.3.7/engine-25.3.7.jar", jar("stable engine"));

        assertEquals(new AppArtifact("org.pacos", "engine", "25.3.7"), installer.getEngineArtifact());
        assertEquals(List.of(new AppArtifact("org.pacos", "pacos-core", FIRST)),
                new ModuleJDBCService(dataSource).loadActiveModules());
        assertTrue(installer.isValidInstallation());
    }

    @Test
    void whenStableEngineIsUnavailableInSnapshotRepositoryThenDoNotFallBack() throws Exception {
        publish(FIRST);
        put(MANIFEST + BASE + "/module-" + FIRST + ".json", """
                {"version":"3.8.0-SNAPSHOT","modules":[
                {"groupId":"org.pacos","artifactName":"engine","version":"25.3.7"},
                {"groupId":"org.pacos","artifactName":"pacos-core","version":"3.8.0-SNAPSHOT"}]}
                """.getBytes(StandardCharsets.UTF_8));

        assertThrows(DependencyResolverException.class, installer::getEngineArtifact);
        assertNull(new ModuleJDBCService(dataSource).getInstalledSystemVersion());
    }

    @Test
    void whenSnapshotArtifactIsMissingThenDoNotActivateInstallation() throws Exception {
        publish(FIRST);
        responses.remove(CORE + BASE + "/pacos-core-" + FIRST + ".jar");

        assertThrows(DependencyResolverException.class, installer::getEngineArtifact);

        assertNull(new ModuleJDBCService(dataSource).loadEngineModule());
        assertNull(new ModuleJDBCService(dataSource).getInstalledSystemVersion());
    }

    @Test
    void whenRepositoryMetadataIsMissingThenDoNotUsePreviouslyCachedSnapshot() throws Exception {
        publish(FIRST);
        assertEquals(FIRST, RepositoryClient.getModuleConfiguration(BASE).version());
        responses.remove(MANIFEST + BASE + "/maven-metadata.xml");

        assertThrows(DependencyResolverException.class, () -> RepositoryClient.getModuleConfiguration(BASE));
    }

    @Test
    void whenSnapshotChecksumIsWrongThenRejectBeforeActivating() throws Exception {
        publish(FIRST);
        responses.put(CORE + BASE + "/pacos-core-" + FIRST + ".jar.sha1", "0".repeat(40).getBytes(StandardCharsets.UTF_8));

        assertThrows(DependencyResolverException.class, installer::getEngineArtifact);
        assertFalse(installer.isValidInstallation());
    }

    @Test
    void whenConfiguredRepositoryOnlyContainsSnapshotsThenInstallLatestWithoutVersionParameter() throws Exception {
        publish(FIRST);
        System.clearProperty("version");
        put(MANIFEST + "maven-metadata.xml", """
                <metadata><versioning><latest>3.8.0-SNAPSHOT</latest><versions>
                <version>3.7.0-SNAPSHOT</version>
                <version>3.8.0-SNAPSHOT</version></versions></versioning></metadata>
                """.getBytes(StandardCharsets.UTF_8));

        assertEquals(FIRST, installer.getEngineArtifact().version());
        assertEquals(FIRST, new ModuleJDBCService(dataSource).getInstalledSystemVersion());
        publish(SECOND);
        assertEquals(SECOND, RepositoryClient.loadModule().version());
        assertEquals(FIRST, installer.getEngineArtifact().version());
    }

    @Test
    void whenConfiguredRepositoryContainsReleaseAndSnapshotThenSelectReleaseWithoutExplicitVersion() throws Exception {
        publish(FIRST);
        System.clearProperty("version");
        put(MANIFEST + "maven-metadata.xml", """
                <metadata><versioning><latest>3.8.0-SNAPSHOT</latest><release>3.7.1</release>
                <versions><version>3.7.1</version><version>3.8.0-SNAPSHOT</version></versions>
                </versioning></metadata>
                """.getBytes(StandardCharsets.UTF_8));
        put(MANIFEST + "3.7.1/module-3.7.1.json", """
                {"version":"3.7.1","modules":[
                {"groupId":"org.pacos","artifactName":"engine","version":"25.3.7"}]}
                """.getBytes(StandardCharsets.UTF_8));
        put(ENGINE + "25.3.7/engine-25.3.7.jar", jar("stable engine"));

        assertEquals("3.7.1", RepositoryClient.loadModule().version());
        assertEquals("25.3.7", installer.getEngineArtifact().version());
        assertEquals("3.7.1", new ModuleJDBCService(dataSource).getInstalledSystemVersion());
    }

    @Test
    void whenSnapshotManifestDeclaresDifferentVersionThenReject() throws Exception {
        publish(FIRST);
        put(MANIFEST + BASE + "/module-" + FIRST + ".json", """
                {"version":"3.7.1","modules":[{"groupId":"org.pacos","artifactName":"engine","version":"25.3.7"}]}
                """.getBytes(StandardCharsets.UTF_8));

        assertThrows(DependencyResolverException.class, installer::getEngineArtifact);
        assertNull(new ModuleJDBCService(dataSource).getInstalledSystemVersion());
    }

    private void publish(String version) throws Exception {
        String manifest = """
                {"version":"3.8.0-SNAPSHOT","modules":[
                {"groupId":"org.pacos","artifactName":"engine","version":"3.8.0-SNAPSHOT"},
                {"groupId":"org.pacos","artifactName":"pacos-core","version":"3.8.0-SNAPSHOT"}]}
                """;
        metadata(MANIFEST, "org.pacos.info", "module", "json", version);
        metadata(ENGINE, "org.pacos", "engine", "jar", version);
        metadata(CORE, "org.pacos", "pacos-core", "jar", version);
        put(MANIFEST + BASE + "/module-" + version + ".json", manifest.getBytes(StandardCharsets.UTF_8));
        put(ENGINE + BASE + "/engine-" + version + ".jar", jar("engine:" + version));
        put(CORE + BASE + "/pacos-core-" + version + ".jar", jar("core:" + version));
    }

    private void metadata(String prefix, String group, String artifact, String extension, String version) throws Exception {
        int lastDash = version.lastIndexOf('-');
        String timestamp = version.substring("3.8.0-".length(), lastDash);
        String build = version.substring(lastDash + 1);
        String xml = """
                <metadata><groupId>%s</groupId><artifactId>%s</artifactId><version>%s</version>
                <versioning><snapshot><timestamp>%s</timestamp><buildNumber>%s</buildNumber></snapshot>
                <lastUpdated>20261214120000</lastUpdated><snapshotVersions><snapshotVersion>
                <extension>%s</extension><value>%s</value><updated>20261214120000</updated>
                </snapshotVersion></snapshotVersions></versioning></metadata>
                """.formatted(group, artifact, BASE, timestamp, build, extension, version);
        put(prefix + BASE + "/maven-metadata.xml", xml.getBytes(StandardCharsets.UTF_8));
    }

    private void put(String path, byte[] bytes) throws Exception {
        responses.put(path, bytes);
        responses.put(path + ".sha1", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes))
                .getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] jar(String content) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var stream = new JarOutputStream(bytes)) {
            stream.putNextEntry(new JarEntry("build.txt"));
            stream.write(content.getBytes(StandardCharsets.UTF_8));
            stream.closeEntry();
        }
        return bytes.toByteArray();
    }

    private void property(String key, String value) {
        previous.put(key, System.getProperty(key));
        System.setProperty(key, value);
    }
}
