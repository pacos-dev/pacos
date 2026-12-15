package org.pacos.core.component.plugin.manager.isolation;

import java.lang.ref.WeakReference;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.ServletConfig;
import org.hsqldb.jdbc.JDBCDriver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.isolation.artifact.ProxyArtifactRuntimeFixture;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "pacos.test.proxyIsolation.jar", matches = ".+")
// The bounded GC polling loop verifies classloader reclamation rather than assuming a fixed completion time.
@SuppressWarnings("java:S2925")
class ProxyArtifactIsolationExperimentTest {

    private static final String API = "/plugin/proxy/server";
    private static final String NAME = "isolation%_probe";

    @TempDir
    Path tempDir;

    private URL[] urls;
    private String jdbcUrl;
    private boolean extended;

    @BeforeEach
    void configureArchive() throws Exception {
        Path jar = Path.of(System.getProperty("pacos.test.proxyIsolation.jar")).toAbsolutePath();
        assertTrue(Files.isRegularFile(jar), "Expected actual Proxy artifact");
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar)));
        System.out.println("Proxy artifact SHA-256: " + hash);
        extended = Boolean.parseBoolean(System.getProperty("pacos.test.proxyIsolation.extended", "true"));
        if (extended) {
            Class.forName(JDBCDriver.class.getName(), true, getClass().getClassLoader());
            assertTrue(hostJdbcDriverRegistered());
        }
        urls = PluginArtifactArchive.create(tempDir.resolve("runtime-fixture.jar"), jar, extended,
                ProxyArtifactRuntimeFixture.class, ProxyArtifactRuntimeFixture.MvcConfiguration.class);
        jdbcUrl = "jdbc:hsqldb:file:" + tempDir.resolve("proxy-db").toAbsolutePath() + ";shutdown=true";
    }

    @Test
    void whenLoadProxyArtifactThenPrivateMvcAndPersistenceWork() throws Exception {
        try (var backend = backend()) {
            runCycle(1, freePort(), backend, true);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.persistenceIsolation.gc", matches = "true")
    void whenRestartProxyArtifactFourTimesThenClassLoadersBecomeCollectible() throws Exception {
        List<WeakReference<ClassLoader>> references = new ArrayList<>();
        try (var backend = backend()) {
            int port = freePort();
            for (int cycle = 1; cycle <= 4; cycle++) {
                references.add(runCycle(cycle, port, backend, cycle == 1));
            }
        }
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (references.stream().anyMatch(reference -> !reference.refersTo(null)) && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(100);
        }
        var result = ClassLoaderRetentionDiagnostics.capture("proxy-artifact-isolation", List.of(), references);
        System.out.println(result.summary());
        if (!result.privateCycles().isEmpty()) {
            ClassLoaderRetentionDiagnostics.dumpOnFailure("proxy-artifact-isolation");
        }
        assertTrue(result.privateCycles().isEmpty(), result.summary());
    }

    private WeakReference<ClassLoader> runCycle(int cycle, int port, ServerSocket backend, boolean seed)
            throws Exception {
        Set<String> packages = new HashSet<>(Set.of("org.pacos.plugin.proxy.",
                ProxyArtifactRuntimeFixture.class.getPackageName() + ".", "org.springframework.",
                "org.aopalliance.", "org.flywaydb."));
        if (extended) {
            packages.addAll(Set.of("org.hsqldb.", "com.zaxxer.hikari.", "com.fasterxml.jackson.core.", "com.fasterxml.jackson.databind.",
                    "com.fasterxml.jackson.dataformat.", "com.fasterxml.jackson.datatype."));
        }
        try (var loader = new SelectivePluginClassLoader("proxy-artifact-" + cycle, urls, getClass().getClassLoader(),
                packages, Set.of("META-INF/spring.", "META-INF/spring/", "db/migration/proxy/",
                        "proxy-module.properties"))) {
            var servletContext = new MockServletContext();
            var config = new MockServletConfig(servletContext, "proxy-isolation");
            Thread thread = Thread.currentThread();
            ClassLoader original = thread.getContextClassLoader();
            thread.setContextClassLoader(loader);
            try {
                assertSame(WindowConfig.class, loader.loadClass(WindowConfig.class.getName()));
                assertSame(SettingTab.class, loader.loadClass(SettingTab.class.getName()));
                Class<?> type = loader.loadClass(ProxyArtifactRuntimeFixture.class.getName());
                assertSame(loader, type.getClassLoader());
                try (var runtime = (ProxyArtifactRuntimeProbe) type
                        .getConstructor(ServletConfig.class, String.class, Map.class, boolean.class)
                        .newInstance(config, jdbcUrl, Map.of(), extended)) {
                    assertEquals("Proxy", runtime.windows().getFirst().title());
                    assertSame(loader, runtime.windows().getFirst().activatorClass().getClassLoader());
                    assertEquals("Proxy", runtime.settings().getFirst().getTitle());
                    if (seed) {
                        runtime.seedConfiguration(port, backend.getLocalPort());
                    }
                    var list = request(runtime, "GET", API, "%_", 200);
                    assertTrue(list.contains(NAME), list);
                    assertFalse(list.contains("isolation-decoy"), list);
                    assertTrue(request(runtime, "GET", API + "/1", null, 200).contains("STOPPED"));
                    request(runtime, "GET", API + "/999999", null, 404);
                    assertTrue(request(runtime, "POST", API + "/1/start", null, 200).contains("RUNNING"));
                    verifyRelayAndShutdown(runtime, port, backend);
                }
                try (var available = new ServerSocket()) {
                    available.setReuseAddress(true);
                    available.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port));
                }
                return new WeakReference<>(loader);
            } finally {
                thread.setContextClassLoader(original);
                if (extended) {
                    assertTrue(hostJdbcDriverRegistered(), "Plugin shutdown must not deregister the host driver");
                }
            }
        }
    }

    private static boolean hostJdbcDriverRegistered() {
        return DriverManager.drivers().anyMatch(driver -> driver.getClass() == JDBCDriver.class);
    }

    private static String request(ProxyArtifactRuntimeProbe runtime, String method, String path,
                                  String search, int expectedStatus) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        if (search != null) {
            request.setParameter("search", search);
        }
        var response = new MockHttpServletResponse();
        runtime.dispatch(request, response);
        assertEquals(expectedStatus, response.getStatus(), response.getContentAsString());
        return response.getContentAsString();
    }

    private static void verifyRelayAndShutdown(ProxyArtifactRuntimeProbe runtime, int port, ServerSocket backend)
            throws Exception {
        try (var client = new Socket()) {
            client.connect(new InetSocketAddress("127.0.0.1", port), 3000);
            client.setSoTimeout(3000);
            try (var upstream = backend.accept()) {
                upstream.setSoTimeout(3000);
                client.getOutputStream().write(65);
                assertEquals(65, upstream.getInputStream().read());
                upstream.getOutputStream().write(66);
                assertEquals(66, client.getInputStream().read());
                runtime.prepareShutdown();
                assertClosed(client);
                assertClosed(upstream);
            }
        }
    }

    private static void assertClosed(Socket socket) throws Exception {
        try {
            assertEquals(-1, socket.getInputStream().read());
        } catch (SocketException expected) {
            org.junit.jupiter.api.Assertions.assertNotNull(expected.getMessage());
        }
    }

    private static ServerSocket backend() throws Exception {
        var socket = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        socket.setSoTimeout(3000);
        return socket;
    }

    private static int freePort() throws Exception {
        try (var socket = backend()) {
            return socket.getLocalPort();
        }
    }
}
