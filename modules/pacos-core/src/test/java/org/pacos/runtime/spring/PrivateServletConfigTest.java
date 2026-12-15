package org.pacos.runtime.spring;

import java.util.Collections;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PrivateServletConfigTest {

    private final ServletContext host = mock(ServletContext.class);
    private final ServletConfig source = mock(ServletConfig.class);
    private final ClassLoader owner = new ClassLoader() {};
    private PrivateServletConfig config;

    @BeforeEach
    void setUp() {
        when(source.getServletName()).thenReturn("probe");
        when(source.getServletContext()).thenReturn(host);
        when(host.getContextPath()).thenReturn("/host");
        when(host.getAttribute(ServletContext.TEMPDIR)).thenReturn("temp");
        config = new PrivateServletConfig(source, owner);
    }

    @Test
    void whenReadPrivateConfigThenExposeOnlyActivationMetadata() {
        var context = config.getServletContext();
        assertEquals("probe", config.getServletName());
        assertEquals("probe", context.getServletContextName());
        assertSame(owner, context.getClassLoader());
        assertNull(config.getInitParameter("secret"));
        assertFalse(config.getInitParameterNames().hasMoreElements());
        assertNull(context.getInitParameter("secret"));
        assertFalse(context.getInitParameterNames().hasMoreElements());
        assertEquals("temp", context.getAttribute(ServletContext.TEMPDIR));
    }

    @Test
    void whenManageAttributesThenKeepHostAndActivationIsolated() {
        var context = config.getServletContext();
        context.setAttribute("key", "value");
        assertEquals("value", context.getAttribute("key"));
        assertTrue(Collections.list(context.getAttributeNames()).contains("key"));
        context.setAttribute("key", null);
        assertNull(context.getAttribute("key"));
        context.setAttribute("key", "again");
        context.removeAttribute("key");
        assertNull(context.getAttribute("key"));
        config.clear();
        assertFalse(context.getAttributeNames().hasMoreElements());
        verify(host, never()).setAttribute(anyString(), any());
        verify(host, never()).removeAttribute(anyString());
    }

    @Test
    void whenResolveContextThenRejectOtherContexts() {
        var context = config.getServletContext();
        assertSame(context, context.getContext("/host"));
        assertNull(context.getContext("/other"));
        assertEquals(context, config.getServletContext());
        assertNotEquals(context, host);
        assertEquals(System.identityHashCode(context), context.hashCode());
        assertEquals("Private servlet context for probe", context.toString());
    }

    @Test
    void whenReadContainerMetadataThenDelegateToHost() {
        when(host.getMajorVersion()).thenReturn(6);
        assertEquals(6, config.getServletContext().getMajorVersion());
        assertEquals("/host", config.getServletContext().getContextPath());
    }

    @Test
    void whenMutateContainerThenRejectOperation() {
        var context = config.getServletContext();
        assertThrows(UnsupportedOperationException.class, () -> context.setSessionTimeout(10));
        verify(host, never()).setSessionTimeout(anyInt());
    }

    @Test
    void whenHostThrowsThenPropagateOriginalFailure() {
        var failure = new IllegalStateException("host unavailable");
        when(host.getServerInfo()).thenThrow(failure);
        var context = config.getServletContext();
        assertSame(failure, assertThrows(IllegalStateException.class, context::getServerInfo));
    }
}
