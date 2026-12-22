package org.pacos.core.component.plugin.manager.isolation;

import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.stream.Collectors;

import org.config.IntegrationTestContext;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.PluginRuntimeFactory;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.runtime.InitializablePluginRuntime;
import org.pacos.core.component.plugin.manager.runtime.IsolatedPluginRuntimeFactory;
import org.pacos.core.component.plugin.manager.runtime.IsolatedV2RuntimePreparer;
import org.pacos.core.component.plugin.manager.runtime.V2RuntimeTestSupport;
import org.pacos.core.component.security.dto.AppPermissionConfig;
import org.pacos.core.component.token.dto.ApiTokenForm;
import org.pacos.core.component.token.service.ApiAuthorizationService;
import org.pacos.core.component.token.service.ApiPermissionCatalog;
import org.pacos.core.component.token.service.ApiTokenPermissionService;
import org.pacos.core.component.token.service.ApiTokenService;
import org.pacos.core.config.api.PluginRequestFilter;
import org.pacos.plugin.apiprobe.config.ApiSecurityProbe;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "pacos.test.apiSecurity.bundles", matches = ".+")
@EnabledIfSystemProperty(named = "pacos.test.ideServletJar", matches = ".+")
class PluginHttpIsolationExperimentTest extends IntegrationTestContext {

    @TempDir
    Path temporary;
    @Autowired
    private ApplicationContext context;
    @Autowired
    private ApiTokenService tokens;
    @Autowired
    private ApiTokenPermissionService grants;
    @Autowired
    private ApiAuthorizationService authorization;
    @Autowired
    private ApiPermissionCatalog catalog;
    @Autowired
    private EntityManager entityManager;

    private String previousDir;
    private PluginResource resources;
    private IsolatedV2RuntimePreparer preparer;

    @BeforeEach
    void prepare() throws Exception {
        previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", temporary.toRealPath().toString());
        preparer = V2RuntimeTestSupport.createPreparer();
        resources = new PluginResource(context);
        VaadinMock.mockSystem();
    }

    @AfterEach
    void restore() throws Exception {
        if (preparer != null) {
            preparer.close();
        }
        if (previousDir == null) {
            System.clearProperty("workingDir");
        } else {
            System.setProperty("workingDir", previousDir);
        }
    }

    @Test
    // The full activation/revocation sequence must share the same token and runtime lifecycle.
    @SuppressWarnings("java:S5961")
    void whenProxyPermissionsChangeThenEnforceActualPrivateMvcAndRetireActivation() throws Exception {
        var token = tokens.createManagedToken(new ApiTokenForm("external-proxy", null, true));
        var empty = tokens.createManagedToken(new ApiTokenForm("empty-proxy", null, true));
        String read = "proxy.api.server.read";
        String control = "proxy.api.server.control";
        String destination = "proxy.api.server.destination.update";
        String path = "/plugin/proxy/server";
        String docs = "/plugin/proxy/v3/api-docs";
        try (var proxy = activate("proxy")) {
            assertEquals(Set.of(read, control, destination), catalog.keysFor(proxy.data.activationId(), "proxy"));
            assertEquals(401, request("GET", path, null).getStatus());
            assertEquals(401, request("GET", path, "invalid").getStatus());
            assertEquals(403, request("GET", path, empty.token()).getStatus());
            assertEquals(200, request("GET", docs, null).getStatus());
            assertEquals(200, request("HEAD", docs, null).getStatus());
            assertEquals(401, request("POST", docs, null).getStatus());
            assign(token.name(), read);
            var allowed = request("GET", path, token.token());
            assertEquals(200, allowed.getStatus(), allowed.getContentAsString());
            assertTrue(allowed.getContentAsString().contains("\"servers\":[]"));
            assertEquals(403, request("POST", path + "/999999/start", token.token()).getStatus());
            assertEquals(403, request("POST", path + "/999999/stop", token.token()).getStatus());
            assertEquals(403, request("PUT", path + "/999999/destination", token.token()).getStatus());
            assertEquals(404, request("GET", path + "/999999", token.token()).getStatus());
            assertEquals(404, request("GET", "/plugin/proxy/no-such-route", token.token()).getStatus());
            assign(token.name(), control);
            assertEquals(403, request("GET", path, token.token()).getStatus());
            assertEquals(404, request("POST", path + "/999999/start", token.token()).getStatus());
            assign(token.name(), destination);
            assertEquals(403, request("POST", path + "/999999/start", token.token()).getStatus());
            assertEquals(404, request("PUT", path + "/999999/destination", token.token(),
                    "{\"version\":0,\"host\":\"localhost\",\"port\":8080}").getStatus());
            assign(token.name(), read);
            proxy.data.beginWindowShutdown();
            assertEquals(503, request("GET", path, token.token()).getStatus());
            proxy.data.cancelWindowShutdown();
        }
        assertFalse(catalog.activeKeys().contains(read));
        assertEquals(1, grants.loadPermissionsConfig(token.name()).permissions().size());
        try (var replacement = activate("proxy")) {
            assertEquals(200, request("GET", path, token.token()).getStatus());
            tokens.revokeManagedToken(token.name());
            assertEquals(401, request("GET", path, token.token()).getStatus());
        }
    }

    @Test
    void whenDatabaseTokenOnlyListsConnectionsThenRejectBothSqlMethodsBeforeExecution() throws Exception {
        var token = tokens.createManagedToken(new ApiTokenForm("external-db", null, true));
        String list = "database.api.connection.read";
        String execute = "database.api.query.execute";
        try (var database = activate("database")) {
            assertEquals(Set.of(list, execute), catalog.keysFor(database.data.activationId(), "database"));
            String path = "/plugin/database";
            assertEquals(200, request("GET", path + "/v3/api-docs", null).getStatus());
            assertEquals(403, request("GET", path + "/connection", token.token()).getStatus());
            assign(token.name(), list);
            assertEquals(200, request("GET", path + "/connection", token.token()).getStatus());
            assertEquals(403, request("POST", path + "/query/select", token.token(), "SELECT 1").getStatus());
            assertEquals(403, request("POST", path + "/query/modify", token.token(), "SELECT 1").getStatus());
            assign(token.name(), execute);
            assertEquals(403, request("GET", path + "/connection", token.token()).getStatus());
            assertEquals(400, request("POST", path + "/query/select", token.token(), "SELECT 1").getStatus());
            assertEquals(400, request("POST", path + "/query/modify", token.token(), "SELECT 1").getStatus());
        }
    }

    @Test
    void whenAutomataGrantDoesNotCoverOtherPluginThenDenyCrossPluginAndExpiredToken() throws Exception {
        var token = tokens.createManagedToken(new ApiTokenForm("external-automata", null, true));
        var expired = tokens.createToken(new ApiTokenForm("expired-automata", LocalDate.now(), false));
        try (var proxy = activate("proxy"); var automata = activate("automata")) {
            assertEquals(Set.of("automata.api.health.read"), catalog.keysFor(automata.data.activationId(), "automata"));
            assertEquals(200, request("GET", "/plugin/automata/v3/api-docs", null).getStatus());
            assertEquals(403, request("GET", "/plugin/automata/alive", token.token()).getStatus());
            assign(token.name(), "automata.api.health.read");
            var result = request("GET", "/plugin/automata/alive", token.token());
            assertEquals(200, result.getStatus(), result.getContentAsString());
            assertEquals("true", result.getContentAsString());
            assertEquals(403, request("GET", "/plugin/proxy/server", token.token()).getStatus());
            assertEquals(401, request("GET", "/plugin/automata/alive", expired.token()).getStatus());
        }
    }

    @Test
    void whenPrivateMvcSelectsAliasesAndConditionsThenRejectUnclassifiedAndImproperPublicMethods() throws Exception {
        var token = tokens.createManagedToken(new ApiTokenForm("external-probe", null, true));
        try (var probe = activate("apiprobe")) {
            assign(token.name(), "apiprobe.api.read");
            String path = "/plugin/apiprobe";
            assertEquals(403, requestWithMode(path + "/read", "unclassified", token.token()).getStatus());
            assertEquals(401, request("GET", path + "/v3/api-docs", null).getStatus());
            assertEquals(403, request("GET", path + "/v3/api-docs", token.token()).getStatus());
            assertEquals(401, request("GET", path + "/incorrect-public", null).getStatus());
            assertEquals(403, request("GET", path + "/incorrect-public", token.token()).getStatus());
            assertEquals(403, request("POST", path + "/write", token.token()).getStatus());
            var result = requestWithMode(path + "/alias", "read", token.token());
            assertEquals(200, result.getStatus(), result.getContentAsString());
            assertEquals("0", result.getContentAsString());
            assign(token.name(), "apiprobe.api.read", "apiprobe.api.write");
            assertEquals(200, request("POST", path + "/write", token.token()).getStatus());
            assertEquals("1", requestWithMode(path + "/read", "read", token.token()).getContentAsString());
        }
    }

    private MockHttpServletResponse requestWithMode(String path, String mode, String token) throws Exception {
        var request = new MockHttpServletRequest("GET", path);
        request.setServletPath(path);
        request.setParameter("mode", mode);
        request.addHeader("Authorization", token);
        return dispatch(request);
    }

    @Test
    void whenLegacyProxyDispatchesThenApplySameGrantBeforeActualController() throws Exception {
        var token = tokens.createManagedToken(new ApiTokenForm("legacy-proxy", null, true));
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("proxy");
        plugin.setVersion("legacy-security-test");
        var jar = new PluginJar(plugin);
        Files.createDirectories(jar.getLibPath().getParent());
        Files.copy(Path.of(System.getProperty("pacos.test.apiSecurity.bundles")).resolve("proxy.jar"), jar.getLibPath());

        try (var web = new AnnotationConfigWebApplicationContext()) {
            web.setServletContext(new MockServletContext());
            web.setParent(context);
            web.register(MvcConfiguration.class);
            web.refresh();
            var module = new PluginRuntimeFactory(web).createContext(jar, "proxy");
            PluginDataLoader data = null;
            try {
                data = resources.add(plugin, module, jar);
                assertEquals(403, request("GET", "/plugin/proxy/server", token.token()).getStatus());
                assign(token.name(), "proxy.api.server.read");
                var allowed = request("GET", "/plugin/proxy/server", token.token());
                assertEquals(200, allowed.getStatus(), allowed.getContentAsString());
                assertTrue(allowed.getContentAsString().contains("\"servers\":[]"));
                assertEquals(403, request("POST", "/plugin/proxy/server/999999/start", token.token()).getStatus());
                assertEquals(200, request("GET", "/plugin/proxy/v3/api-docs", null).getStatus());
            } finally {
                if (data != null) {
                    data.beginWindowShutdown();
                    try {
                        data.prepareForShutdown();
                    } finally {
                        resources.remove(plugin);
                        data.close();
                    }
                } else {
                    module.close();
                    jar.closeClassLoader();
                }
            }
        }
        assertFalse(catalog.activeKeys().contains("proxy.api.server.read"));
    }

    @EnableWebMvc
    static class MvcConfiguration {
    }

    private void assign(String name, String... keys) {
        var snapshot = grants.loadPermissionsConfig(name);
        Set<String> selected = Set.of(keys);
        Set<Integer> ids = snapshot.permissions().stream().filter(p -> selected.contains(p.getKey()))
                .map(AppPermissionConfig::getId).collect(Collectors.toSet());
        assertEquals(selected.size(), ids.size());
        grants.replacePermissions(snapshot, ids);
        entityManager.flush();
        entityManager.clear();
    }

    private ActivePlugin activate(String name) throws Exception {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName(name);
        plugin.setVersion("security-test");
        var factory = new IsolatedPluginRuntimeFactory(context);
        PluginJar jar = factory.archive(plugin);
        Files.createDirectories(jar.getLibPath().getParent());
        if (!Files.exists(jar.getLibPath())) {
            Path bundles = Path.of(System.getProperty("pacos.test.apiSecurity.bundles"));
            if ("apiprobe".equals(name)) {
                buildProbeArchive(bundles.resolve("proxy.jar"), jar.getLibPath());
            } else {
                Files.copy(bundles.resolve(name + ".jar"), jar.getLibPath());
            }
        }
        var runtime = factory.open(plugin, preparer.prepare(plugin, jar), new MockServletConfig(new MockServletContext(), name));
        try {
            runtime.initialize();
            var data = resources.add(plugin, new PluginDataLoader(runtime));
            return new ActivePlugin(plugin, data, runtime);
        } catch (Exception | Error failure) {
            runtime.close();
            throw failure;
        }
    }

    private static void buildProbeArchive(Path source, Path destination) throws Exception {
        try (var inputJar = new JarFile(source.toFile());
             var output = new JarOutputStream(Files.newOutputStream(destination))) {
            for (var entry : inputJar.stream().filter(e -> !e.isDirectory()
                    && (e.getName().startsWith("META-INF/pacos/lib/")
                    || e.getName().equals("META-INF/pacos/plugin-classpath.json"))).toList()) {
                output.putNextEntry(new JarEntry(entry.getName()));
                try (var input = inputJar.getInputStream(entry)) {
                    input.transferTo(output);
                }
                output.closeEntry();
            }
            String prefix = "org/pacos/plugin/apiprobe/config/";
            int separator = prefix.indexOf('/');
            while (separator >= 0) {
                output.putNextEntry(new JarEntry(prefix.substring(0, separator + 1)));
                output.closeEntry();
                separator = prefix.indexOf('/', separator + 1);
            }
            for (Class<?> type : List.of(ApiSecurityProbe.class, ApiSecurityProbe.Permissions.class)) {
                String resource = type.getName().replace('.', '/') + ".class";
                output.putNextEntry(new JarEntry(resource));
                try (var input = type.getResourceAsStream("/" + resource)) {
                    input.transferTo(output);
                }
                output.closeEntry();
            }
        }
    }

    private MockHttpServletResponse request(String method, String path, String token) throws Exception {
        return request(method, path, token, null);
    }

    private MockHttpServletResponse request(String method, String path, String token, String content) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        if (token != null) {
            request.addHeader("Authorization", token);
        }
        if (content != null) {
            request.setContentType(content.startsWith("{") ? "application/json" : "text/plain");
            request.setContent(content.getBytes(StandardCharsets.UTF_8));
        }
        return dispatch(request);
    }

    private MockHttpServletResponse dispatch(MockHttpServletRequest request) throws Exception {
        var response = new MockHttpServletResponse();
        new PluginRequestFilter(authorization).doFilter(request, response, (incoming, outgoing) -> {
            throw new IllegalStateException("Unexpected fallback for plugin request");
        });
        return response;
    }

    private final class ActivePlugin implements AutoCloseable {

        private final PluginDTO plugin;
        private final PluginDataLoader data;
        private final InitializablePluginRuntime runtime;

        private ActivePlugin(PluginDTO plugin, PluginDataLoader data, InitializablePluginRuntime runtime) {
            this.plugin = plugin;
            this.data = data;
            this.runtime = runtime;
        }

        @Override
        public void close() {
            data.beginWindowShutdown();
            try {
                data.prepareForShutdown();
            } finally {
                resources.remove(plugin);
                runtime.close();
            }
        }
    }
}
