package org.pacos.core.component.plugin.manager.isolation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;
import org.pacos.core.component.plugin.manager.runtime.PluginRuntime;
import org.pacos.core.component.token.service.ApiTokenService;
import org.pacos.core.config.api.PluginRequestFilter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Isolated("Uses a temporary plugin working directory")
@EnabledIfSystemProperty(named = "pacos.test.pluginIsolation.http", matches = "true")
class PluginHttpIsolationExperimentTest {

    private static final String API = "/plugin/proxy/server";
    private static final String DOCUMENTATION = "/plugin/proxy/v3/api-docs";

    @TempDir
    Path tempDir;

    @Test
    void whenDispatchThroughHostFilterThenPrivateMvcPreservesAuthorizationAndRouting() throws Exception {
        Path working = Files.createDirectory(tempDir.resolve("working"));
        Path jar = Path.of(System.getProperty("pacos.test.pluginIsolation.proxy.jar")).toAbsolutePath();
        assertTrue(Files.isRegularFile(jar));
        String previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", working.toString());
        try {
            var archive = MultiPluginIsolationExperimentTest.archive("proxy", jar, tempDir.resolve("fixture.jar"));
            try (var activation = MultiPluginIsolationExperimentTest.open("proxy", 1, archive, working)) {
                verifyHttp(activation);
            }
        } finally {
            if (previousDir == null) {
                System.clearProperty("workingDir");
            } else {
                System.setProperty("workingDir", previousDir);
            }
        }
    }

    private static void verifyHttp(MultiPluginIsolationExperimentTest.Activation activation) throws Exception {
        var owner = new PluginDataLoader(runtime(activation));
        var tokens = mock(ApiTokenService.class);
        when(tokens.isValidToken("valid-token")).thenReturn(true);
        var filter = new PluginRequestFilter(tokens);
        try (var resources = mockStatic(PluginResource.class)) {
            resources.when(() -> PluginResource.loadHttpEndpointForPluginName("proxy"))
                    .thenReturn(Optional.of(owner));
            assertTrue(owner.configured());
            assertTrue(owner.exposesDocumentation(DOCUMENTATION));
            assertEquals(401, request(filter, API, null).getStatus());
            assertEquals(401, request(filter, API, "invalid-token").getStatus());
            var response = request(filter, API, "valid-token");
            assertEquals(200, response.getStatus(), response.getContentAsString());
            assertTrue(response.getContentAsString().contains("\"servers\":[]"), response.getContentAsString());
            assertEquals(404, request(filter, API + "/999999", "valid-token").getStatus());
            assertEquals(200, request(filter, DOCUMENTATION, null).getStatus());
            assertEquals(418, request(filter, "/plugin/proxy/no-such-route", "valid-token").getStatus());

            owner.beginWindowShutdown();
            assertEquals(503, request(filter, API, "valid-token").getStatus());
            owner.prepareForShutdown();
        }
    }

    private static MockHttpServletResponse request(PluginRequestFilter filter, String path, String token)
            throws Exception {
        var request = new MockHttpServletRequest("GET", path);
        request.setServletPath(path);
        if (token != null) {
            request.addHeader("Authorization", token);
        }
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (incoming, outgoing) ->
                ((HttpServletResponse) outgoing).setStatus(418));
        return response;
    }

    private static PluginRuntime runtime(MultiPluginIsolationExperimentTest.Activation activation) {
        return new PluginRuntime() {
            @Override
            public PluginExtensions discoverExtensions() {
                return activation.discoverExtensions();
            }

            @Override
            public <T extends WindowConfig> T resolveWindowConfig(Class<T> type) {
                return activation.resolveWindowConfig(type);
            }

            @Override
            public DesktopWindow createWindow(WindowConfig config) {
                return activation.createWindow(config);
            }

            @Override
            public PluginHttpEndpoint httpEndpoint() {
                return new PluginHttpEndpoint() {
                    @Override
                    public boolean configured() {
                        return activation.httpConfigured();
                    }

                    @Override
                    public boolean exposesDocumentation(String path) {
                        return activation.exposesDocumentation(path);
                    }

                    @Override
                    public boolean dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
                        return activation.dispatch(request, response);
                    }
                };
            }

            @Override
            public void prepareForShutdown() {
                activation.prepareShutdown();
            }

            @Override
            public void close() {
                try {
                    activation.close();
                } catch (Exception failure) {
                    throw new IllegalStateException("Could not close runtime", failure);
                }
            }
        };
    }
}
