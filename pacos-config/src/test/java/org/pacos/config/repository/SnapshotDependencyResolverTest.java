package org.pacos.config.repository;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.AppRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Uses JVM-wide repository and working directory properties")
class SnapshotDependencyResolverTest {

    private static final String BASE = "1.0-SNAPSHOT";
    private static final String EXACT = "1.0-20261214.120000-1";
    private static final String PREFIX = "/repo/org/test/probe/";
    private static final AppArtifact REQUESTED = new AppArtifact("org.test", "probe", BASE);
    private static final AppArtifact RESOLVED = REQUESTED.forVersion(EXACT);

    @TempDir
    Path tempDir;
    private final Map<String, byte[]> responses = new ConcurrentHashMap<>();
    private final Map<String, String> previous = new HashMap<>();
    private HttpServer server;
    private AppRepository repository;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try {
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
            } finally {
                exchange.close();
            }
        });
        server.start();
        repository = new AppRepository("snapshot-test", "http://127.0.0.1:" + server.getAddress().getPort() + "/repo");
        property("workingDir", tempDir.toString());
        property("module.list.repo.url", repository.url());
    }

    @AfterEach
    void cleanUp() {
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

    @Test
    void whenResolveSnapshotThenPersistExactCoordinateAndRemoveStaging() throws Exception {
        publish("original");
        assertEquals(RESOLVED, PomDependencyResolver.resolveSnapshot(REQUESTED, repository, "jar"));
        assertEquals("original", Files.readString(destination()));
        assertNoStaging();
    }

    @Test
    void whenResolveSameSnapshotThenReuseImmutableArtifact() throws Exception {
        publish("original");
        PomDependencyResolver.resolveSnapshot(REQUESTED, repository, "jar");
        assertEquals(RESOLVED, PomDependencyResolver.resolveSnapshot(RESOLVED, repository, "jar"));
        assertEquals("original", Files.readString(destination()));
        assertNoStaging();
    }

    @Test
    void whenSnapshotContentChangesThenRejectReplacement() throws Exception {
        publish("original");
        PomDependencyResolver.resolveSnapshot(REQUESTED, repository, "jar");
        publish("modified");
        assertThrows(DependencyResolverException.class,
                () -> PomDependencyResolver.resolveSnapshot(REQUESTED, repository, "jar"));
        assertEquals("original", Files.readString(destination()));
        assertNoStaging();
    }

    @Test
    void whenSnapshotMissingThenRejectAndCleanStaging() throws IOException {
        assertThrows(DependencyResolverException.class,
                () -> PomDependencyResolver.resolveSnapshot(REQUESTED, repository, "jar"));
        assertFalse(Files.exists(destination()));
        assertNoStaging();
    }

    @Test
    void whenResolveReleaseAsSnapshotThenReject() {
        var release = REQUESTED.forVersion("1.0");
        assertThrows(IllegalArgumentException.class,
                () -> PomDependencyResolver.resolveSnapshot(release, repository, "jar"));
    }

    @Test
    void whenResolveTimestampedArtifactThenDownloadExactVersion() throws Exception {
        publish("original");
        assertTrue(PomDependencyResolver.resolve(RESOLVED, repository, "jar"));
        assertEquals("original", Files.readString(destination()));
    }

    @Test
    void whenResolveMixedModulesThenRetainExactSnapshotAndRelease() throws Exception {
        publish("original");
        var release = new AppArtifact("org.test", "stable", "2.0");
        put("/repo/org/test/stable/2.0/stable-2.0.jar", "release");
        assertEquals(List.of(RESOLVED, release), PomDependencyResolver.resolveModules(List.of(REQUESTED, release)));
        assertEquals("release", Files.readString(WorkingDir.getLibPath().resolve(release.getJarPath())));
    }

    @Test
    void whenResolveEmptyModulesThenReturnEmptyList() {
        assertEquals(List.of(), PomDependencyResolver.resolveModules(List.of()));
    }

    @Test
    void whenResolveNewSnapshotBuildThenDoNotReusePreviousArchive() throws Exception {
        publish("original");
        assertEquals(RESOLVED, PomDependencyResolver.resolveSnapshot(REQUESTED, repository, "jar"));
        var newBuild = REQUESTED.forVersion("1.0-20261214.120000-2");
        publish(newBuild.version(), "replacement");
        assertEquals(newBuild, PomDependencyResolver.resolveSnapshot(REQUESTED, repository, "jar"));
        assertEquals("original", Files.readString(destination()));
        assertEquals("replacement", Files.readString(WorkingDir.getLibPath().resolve(newBuild.getJarPath())));
    }

    @Test
    void whenResolveReleaseThenPreserveExistingBehavior() throws Exception {
        var release = REQUESTED.forVersion("1.0");
        var archive = WorkingDir.getLibPath().resolve(release.getJarPath());
        String remote = PREFIX + "1.0/probe-1.0.jar";
        put(remote, "original");
        assertTrue(PomDependencyResolver.resolve(release, repository, "jar"));
        put(remote, "replacement");
        assertTrue(PomDependencyResolver.resolve(release, repository, "jar"));
        assertEquals("original", Files.readString(archive));
        Files.delete(archive);
        assertTrue(PomDependencyResolver.resolve(release, repository, "jar"));
        assertEquals("replacement", Files.readString(archive));
    }

    @Test
    void whenResolveLegacySnapshotThenKeepTimestampedCacheCopyAfterNormalizedArchiveDeletion() throws Exception {
        publish("original");
        assertTrue(PomDependencyResolver.resolve(REQUESTED, repository, "jar"));
        var normalized = WorkingDir.getLibPath().resolve(REQUESTED.getJarPath());
        var cached = normalized.resolveSibling(RESOLVED.getJarFileName());
        assertEquals("original", Files.readString(normalized));
        Files.delete(normalized);
        assertEquals("original", Files.readString(cached));
        publish("replacement");
        assertTrue(PomDependencyResolver.resolve(REQUESTED, repository, "jar"));
        assertEquals("original", Files.readString(normalized));
        assertEquals(RESOLVED, PomDependencyResolver.resolveSnapshot(REQUESTED, repository, "jar"));
        assertEquals("replacement", Files.readString(destination()));
    }

    private Path destination() {
        return WorkingDir.getLibPath().resolve(RESOLVED.getJarPath());
    }

    private void assertNoStaging() throws IOException {
        try (var files = Files.list(WorkingDir.getLibPath())) {
            assertFalse(files.anyMatch(path -> path.getFileName().toString().startsWith(".snapshot-")));
        }
    }

    private void publish(String content) throws Exception {
        publish(EXACT, content);
    }

    private void publish(String version, String content) throws Exception {
        put(PREFIX + BASE + "/maven-metadata.xml", """
                <metadata><groupId>org.test</groupId><artifactId>probe</artifactId><version>1.0-SNAPSHOT</version>
                <versioning><snapshot><timestamp>20261214.120000</timestamp><buildNumber>1</buildNumber></snapshot>
                <lastUpdated>20261214120000</lastUpdated><snapshotVersions><snapshotVersion>
                <extension>jar</extension><value>%s</value><updated>20261214120000</updated>
                </snapshotVersion></snapshotVersions></versioning></metadata>
                """.formatted(version));
        put(PREFIX + BASE + "/probe-" + version + ".jar", content);
    }

    private void put(String path, String content) throws Exception {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        responses.put(path, bytes);
        responses.put(path + ".sha1", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes))
                .getBytes(StandardCharsets.UTF_8));
    }

    private void property(String key, String value) {
        previous.put(key, System.getProperty(key));
        System.setProperty(key, value);
    }
}
