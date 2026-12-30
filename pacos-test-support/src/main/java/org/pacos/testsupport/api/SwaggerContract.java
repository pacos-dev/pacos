package org.pacos.testsupport.api;

import tools.jackson.databind.json.JsonMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;

import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginLifecycle;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.PluginState;
import org.pacos.core.component.plugin.manager.SwaggerUIConfigReload;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.repository.PacosPluginRepository;
import org.pacos.core.component.plugin.service.PluginService;
import org.pacos.core.component.token.service.ApiAuthorizationService;
import org.pacos.core.config.api.PluginRequestFilter;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

import static org.mockito.Mockito.mock;

public final class SwaggerContract {
    private static final String WORKING_DIR_PROPERTY = "workingDir";

    private SwaggerContract() {}

    // Let file, servlet and runtime failures propagate directly to the calling JUnit test.
    @SuppressWarnings("java:S112")
    public static void verify(Path artifact, Path workingDirectory) throws Exception {
        String previous = System.getProperty(WORKING_DIR_PROPERTY);
        System.setProperty(WORKING_DIR_PROPERTY, workingDirectory.toString());
        try (var host = new GenericWebApplicationContext(); var jar = new JarFile(artifact.toFile())) {
            var manifest = jar.getManifest().getMainAttributes();
            var plugin = new PluginDTO();
            plugin.setGroupId(manifest.getValue("Implementation-Group"));
            plugin.setArtifactName(manifest.getValue("Implementation-Title"));
            plugin.setVersion(manifest.getValue("Implementation-Version"));
            Path installed = new PluginJar(plugin).getLibPath();
            Files.createDirectories(installed.getParent());
            Files.copy(artifact, installed);
            var servlet = new MockServletContext();
            host.setServletContext(servlet);
            host.registerBean(RequestMappingHandlerAdapter.class);
            host.getEnvironment().setActiveProfiles("prod");
            host.registerBean(org.pacos.base.variable.VariableProcessor.class, () -> mock(org.pacos.base.variable.VariableProcessor.class));
            host.registerBean(org.pacos.base.session.UserContextProvider.class, () -> mock(org.pacos.base.session.UserContextProvider.class));
            host.refresh();
            servlet.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, host);
            var state = new PluginState();
            var lifecycle = new PluginLifecycle(new SwaggerUIConfigReload(new SwaggerUiConfigProperties(), state), host, state);
            var manager = new PluginManager(new PluginService(mock(PacosPluginRepository.class), state), state, lifecycle);
            try {
                manager.initializePluginsOnApplicationReadyEvent();
                manager.addPlugin(plugin);
                require(manager.startPlugin(plugin).join(), "Plugin activation failed");
                String path = "/plugin/" + plugin.getArtifactName() + "/v3/api-docs";
                var request = new MockHttpServletRequest(servlet, "GET", path);
                var response = new MockHttpServletResponse();
                new PluginRequestFilter(mock(ApiAuthorizationService.class)).doFilter(request, response, new MockFilterChain());
                require(response.getStatus() == 200, "Swagger HTTP " + response.getStatus());
                String contentType = response.getContentType();
                if (contentType == null) {
                    throw new AssertionError("Swagger response is missing Content-Type");
                }
                require(contentType.startsWith("application/json"), "Expected JSON content type, got " + contentType);
                var document = JsonMapper.builder().build().readTree(response.getContentAsString());
                require(document.path("openapi").asString("").startsWith("3."), "Missing OpenAPI version");
                require(document.path("paths").isObject() && !document.path("paths").isEmpty(), "Missing API paths");
            } finally {
                lifecycle.onPlatformClosing(new ContextClosedEvent(host));
            }
        } finally {
            if (previous == null) {
                System.clearProperty(WORKING_DIR_PROPERTY);
            } else {
                System.setProperty(WORKING_DIR_PROPERTY, previous);
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
