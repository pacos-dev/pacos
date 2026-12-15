package org.pacos.core.config.api;

import java.util.Optional;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.api.PublicApiDocumentation;
import org.pacos.base.api.RequiresApiPermission;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.data.RequestMapping;
import org.pacos.core.component.token.dto.ApiPrincipal;
import org.pacos.core.component.token.service.ApiAuthorizationService;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PluginRequestFilterTest {

    private static final String API = "/plugin/test/read";
    private static final String DOCS = "/plugin/test/v3/api-docs";
    private static final String READ = "test.api.read";
    private final ApiAuthorizationService auth = mock(ApiAuthorizationService.class);
    private final RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
    private final RequestMappingHandlerAdapter adapter = mock(RequestMappingHandlerAdapter.class);
    private final PluginRequestFilter filter = new PluginRequestFilter(auth);
    private final RequestMapping endpoint = new RequestMapping(mapping, adapter);
    private final ApiPrincipal principal = new ApiPrincipal("test", Set.of(READ));
    private final FilterChain next = mock(FilterChain.class);

    @BeforeEach
    void prepare() {
        when(auth.authenticate("valid")).thenReturn(Optional.of(principal));
    }

    @Test
    void whenCredentialMissingOrInvalidThenRejectBeforeHandlerLookup() throws Exception {
        assertEquals(401, request("GET", API, null).getStatus());
        assertEquals(401, request("GET", API, "invalid").getStatus());
        verifyNoInteractions(mapping, adapter);
    }

    @Test
    void whenPermissionGrantedThenInvokeSelectedMethodWithoutAsync() throws Exception {
        var handler = select("read");
        when(auth.isAuthorized(principal, null, "test", READ)).thenReturn(true);
        doAnswer(call -> {
            assertFalse(call.<HttpServletRequest>getArgument(0).isAsyncSupported());
            call.<HttpServletResponse>getArgument(1).setStatus(204);
            return null;
        }).when(adapter).handle(any(), any(), eq(handler));

        assertEquals(204, request("GET", API, "valid").getStatus());
        verify(adapter).handle(any(), any(), eq(handler));
    }

    @Test
    void whenGrantMissingThenDoNotInvokeHandler() throws Exception {
        select("read");

        assertEquals(403, request("GET", API, "valid").getStatus());
        verifyNoInteractions(adapter);
    }

    @Test
    void whenHandlerUnclassifiedThenDenyEvenAuthenticatedClient() throws Exception {
        select("unclassified");

        assertEquals(403, request("GET", API, "valid").getStatus());
        verifyNoInteractions(adapter);
    }

    @Test
    void whenExactDocumentationGetOrHeadThenAllowAnonymousMarkedMethod() throws Exception {
        var handler = select("documentation");

        assertEquals(200, request("GET", DOCS, null).getStatus());
        assertEquals(200, request("HEAD", DOCS, null).getStatus());
        verify(adapter, times(2)).handle(any(), any(), eq(handler));
    }

    @Test
    void whenDocumentationSuffixOrMethodDiffersThenRequireAuthentication() throws Exception {
        assertEquals(401, request("GET", "/plugin/test/other/v3/api-docs", null).getStatus());
        assertEquals(401, request("POST", DOCS, null).getStatus());
        verifyNoInteractions(adapter);
    }

    @Test
    void whenExactDocumentationPathMapsProtectedHandlerThenDoNotBypass() throws Exception {
        select("read");

        assertEquals(401, request("GET", DOCS, null).getStatus());
        assertEquals(403, request("GET", DOCS, "valid").getStatus());
        verifyNoInteractions(adapter);
    }

    @Test
    void whenHandlerMissingThenReturn404WithoutFallback() throws Exception {
        assertEquals(404, request("GET", API, "valid").getStatus());
        verifyNoInteractions(adapter, next);
    }

    @Test
    void whenPluginMissingThenReturn404WithoutFallback() throws Exception {
        var request = new MockHttpServletRequest("GET", "/plugin/unknown/read");
        var response = new MockHttpServletResponse();
        try (var resources = mockStatic(PluginResource.class)) {
            resources.when(() -> PluginResource.loadHttpEndpointForDispatch("unknown")).thenReturn(Optional.empty());

            filter.doFilter(request, response, next);

            assertEquals(404, response.getStatus());
            verifyNoInteractions(next, adapter);
        }
    }

    @Test
    void whenHandlerFailsThenReturnGenericError() throws Exception {
        var handler = select("read");
        when(auth.isAuthorized(principal, null, "test", READ)).thenReturn(true);
        doThrow(new IllegalStateException("private credential")).when(adapter).handle(any(), any(), eq(handler));

        var response = request("GET", API, "valid");

        assertEquals(500, response.getStatus());
        assertFalse(String.valueOf(response.getErrorMessage()).contains("private credential"));
    }

    private HandlerMethod select(String method) throws Exception {
        var handler = new HandlerMethod(new Controller(), Controller.class.getMethod(method));
        when(mapping.getHandler(any())).thenReturn(new HandlerExecutionChain(handler));
        return handler;
    }

    private MockHttpServletResponse request(String method, String path, String token) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        if (token != null) {
            request.addHeader("Authorization", token);
        }
        var response = new MockHttpServletResponse();
        try (var resources = mockStatic(PluginResource.class)) {
            resources.when(() -> PluginResource.loadHttpEndpointForDispatch("test")).thenReturn(Optional.of(endpoint));
            filter.doFilter(request, response, next);
        }
        return response;
    }

    public static class Controller {

        @RequiresApiPermission(READ)
        // Handler bodies are not exercised: this fixture verifies permission annotations only.
        @SuppressWarnings("java:S1186")
        public void read() {
        }

        // This fixture intentionally has no permission annotation or handler behavior.
        @SuppressWarnings("java:S1186")
        public void unclassified() {
        }

        @PublicApiDocumentation
        // Only the documentation annotation is inspected by the authorization filter.
        @SuppressWarnings("java:S1186")
        public void documentation() {
        }
    }
}
