package org.pacos.core.component.plugin.manager;

import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.VaadinResponse;
import com.vaadin.flow.server.VaadinSession;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLClassLoader;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PluginRequestHandlerTest {

    @Test
    void whenHandlerDoNotContainsInformationAboutResourceThenReturnFalse() throws IOException {
        PluginRequestHandler handler =
                new PluginRequestHandler(Set.of("/test.css"), Mockito.mock(URLClassLoader.class));

        VaadinRequest request = Mockito.mock(VaadinRequest.class);
        when(request.getPathInfo()).thenReturn("/icon.png");
        VaadinResponse response = Mockito.mock(VaadinResponse.class);
        VaadinSession session = Mockito.mock(VaadinSession.class);

        //then
        assertFalse(handler.handleRequest(session, request, response));
    }

    @Test
    void whenHandlerContainsInformationAboutResourceThenReturnTrue() throws IOException {
        URLClassLoader classLoader = Mockito.mock(URLClassLoader.class);
        PluginRequestHandler handler = new PluginRequestHandler(Set.of("/empty_file.txt"), classLoader);

        VaadinRequest request = Mockito.mock(VaadinRequest.class);
        when(request.getPathInfo()).thenReturn("/empty_file.txt");
        VaadinResponse response = Mockito.mock(VaadinResponse.class);
        when(response.getOutputStream()).thenReturn(Mockito.mock(OutputStream.class));
        when(classLoader.getResourceAsStream("META-INF/resources/empty_file.txt")).thenReturn(Mockito.mock(InputStream.class));
        VaadinSession session = Mockito.mock(VaadinSession.class);

        //then
        assertTrue(handler.handleRequest(session, request, response));
    }

    @Test
    void whenHandlerContainsInformationAboutResourceButCantBeFoundInClasspathThenReturnFalse() throws IOException {
        URLClassLoader classLoader = Mockito.mock(URLClassLoader.class);
        PluginRequestHandler handler = new PluginRequestHandler(Set.of("/empty_file.txt"), classLoader);

        VaadinRequest request = Mockito.mock(VaadinRequest.class);
        when(request.getPathInfo()).thenReturn("/empty_file.txt");
        VaadinResponse response = Mockito.mock(VaadinResponse.class);
        when(response.getOutputStream()).thenReturn(Mockito.mock(OutputStream.class));
        VaadinSession session = Mockito.mock(VaadinSession.class);

        //then
        assertFalse(handler.handleRequest(session, request, response));
    }

    @ParameterizedTest
    @CsvSource({ "svg,image/svg+xml", "woff,font/woff", "woff2,font/woff2", "ttf,font/ttf", "css,text/css", "png,image/png", "unknownpacos,application/octet-stream" })
    void whenServingStaticResourceThenSetContentTypeAndWriteBytes(String extension, String contentType) throws IOException {
        String path = "/resource." + extension;
        byte[] bytes = { 1, 2, 3 };
        URLClassLoader loader = Mockito.mock(URLClassLoader.class);
        VaadinRequest request = Mockito.mock(VaadinRequest.class);
        VaadinResponse response = Mockito.mock(VaadinResponse.class);
        var output = new ByteArrayOutputStream();
        when(request.getPathInfo()).thenReturn(path);
        when(loader.getResourceAsStream("META-INF/resources" + path)).thenReturn(new ByteArrayInputStream(bytes));
        when(response.getOutputStream()).thenReturn(output);
        assertTrue(new PluginRequestHandler(Set.of(path), loader).handleRequest(Mockito.mock(VaadinSession.class), request, response));
        verify(response).setContentType(contentType);
        assertArrayEquals(bytes, output.toByteArray());
    }
}