package org.pacos.testsupport.api;

import jakarta.servlet.http.HttpServletResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginLifecycle;
import org.pacos.core.component.plugin.manager.PluginManager;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.config.api.PluginRequestFilter;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class SwaggerContractTest {

    private static final String WORKING_DIR = "workingDir";
    private static final String OPEN_API = """
            {"openapi":"3.1.0","paths":{"/ping":{"get":{}}}}
            """;

    @TempDir
    Path directory;

    @Test
    void acceptsOpenApiJsonAndClearsTemporaryWorkingDirectory() throws Exception {
        checkResponse(200, "application/json;charset=UTF-8", OPEN_API, null);
    }

    @ParameterizedTest
    @MethodSource("invalidResponses")
    void rejectsInvalidResponsesAndRestoresWorkingDirectory(
            int status, String contentType, String body, String message) throws Exception {
        checkResponse(status, contentType, body, message);
    }

    private static Stream<Arguments> invalidResponses() {
        return Stream.of(
                Arguments.of(404, "application/json", OPEN_API, "Swagger HTTP 404"),
                Arguments.of(200, null, OPEN_API, "Swagger response is missing Content-Type"),
                Arguments.of(200, "text/plain", OPEN_API, "Expected JSON content type, got text/plain"),
                Arguments.of(200, "application/json", "{}", "Missing OpenAPI version"),
                Arguments.of(200, "application/json", "{\"openapi\":\"3.1.0\",\"paths\":{}}", "Missing API paths"),
                Arguments.of(200, "application/json", "{\"openapi\":\"3.1.0\",\"paths\":[]}", "Missing API paths"));
    }

    private void checkResponse(int status, String contentType, String body, String error) throws Exception {
        Path artifact = createArtifact();
        Path workingDirectory = directory.resolve("working");
        String originalProperty = System.getProperty(WORKING_DIR);
        String previousProperty = error == null ? null : directory.resolve("previous").toString();
        try (var lifecycle = mockConstruction(PluginLifecycle.class);
             var manager = mockConstruction(PluginManager.class, (mock, context) ->
                     when(mock.startPlugin(any())).thenAnswer(invocation -> {
                         PluginDTO plugin = invocation.getArgument(0);
                         assertEquals("example", plugin.getGroupId());
                         assertEquals("contract-test", plugin.getArtifactName());
                         assertEquals("1.0", plugin.getVersion());
                         assertEquals(-1, Files.mismatch(artifact, new PluginJar(plugin).getLibPath()));
                         return CompletableFuture.completedFuture(true);
                     }));
             var filter = mockConstruction(PluginRequestFilter.class, (mock, context) ->
                     doAnswer(invocation -> {
                         MockHttpServletRequest request = invocation.getArgument(0);
                         assertEquals("GET", request.getMethod());
                         assertEquals("/plugin/contract-test/v3/api-docs", request.getRequestURI());
                         HttpServletResponse response = invocation.getArgument(1);
                         response.setStatus(status);
                         response.setContentType(contentType);
                         response.getWriter().write(body);
                         return null;
                     }).when(mock).doFilter(any(), any(), any()))) {
            restoreWorkingDirectory(previousProperty);
            if (error == null) {
                SwaggerContract.verify(artifact, workingDirectory);
                assertNull(System.getProperty(WORKING_DIR));
            } else {
                var failure = assertThrows(AssertionError.class,
                        () -> SwaggerContract.verify(artifact, workingDirectory));
                assertEquals(error, failure.getMessage());
                assertEquals(previousProperty, System.getProperty(WORKING_DIR));
            }
            verify(manager.constructed().getFirst()).initializePluginsOnApplicationReadyEvent();
            verify(lifecycle.constructed().getFirst()).onPlatformClosing(any(ContextClosedEvent.class));
            assertEquals(1, filter.constructed().size());
        } finally {
            restoreWorkingDirectory(originalProperty);
        }
    }

    private Path createArtifact() throws Exception {
        Path artifact = directory.resolve("fixture.jar");
        Manifest manifest = new Manifest();
        var attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("Implementation-Group", "example");
        attributes.putValue("Implementation-Title", "contract-test");
        attributes.putValue("Implementation-Version", "1.0");
        try (var jar = new JarOutputStream(Files.newOutputStream(artifact))) {
            jar.putNextEntry(new java.util.jar.JarEntry("META-INF/MANIFEST.MF"));
            manifest.write(jar);
        }
        return artifact;
    }

    private static void restoreWorkingDirectory(String value) {
        if (value == null) {
            System.clearProperty(WORKING_DIR);
        } else {
            System.setProperty(WORKING_DIR, value);
        }
    }
}
