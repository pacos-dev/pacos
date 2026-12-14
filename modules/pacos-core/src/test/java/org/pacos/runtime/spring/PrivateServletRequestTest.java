package org.pacos.runtime.spring;

import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.pacos.core.component.plugin.manager.runtime.ApiRequestAccess;
import org.pacos.core.config.api.PluginRequestWrapper;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.util.ServletRequestPathUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrivateServletRequestTest {

    @Test
    void whenDispatchPrivateRequestThenKeepSpringAttributesSeparateFromHost() {
        var host = new MockHttpServletRequest("GET", "/plugin/probe/read");
        var hostPath = ServletRequestPathUtils.parseAndCache(host);
        var privateContext = new MockServletContext();
        host.setAttribute("host-marker", "original");

        var request = new PrivateServletRequest(host, privateContext);

        assertNull(request.getAttribute(ServletRequestPathUtils.PATH_ATTRIBUTE));
        assertFalse(Collections.list(request.getAttributeNames()).contains(ServletRequestPathUtils.PATH_ATTRIBUTE));
        assertSame(privateContext, request.getServletContext());
        assertEquals("original", request.getAttribute("host-marker"));
        var privatePath = ServletRequestPathUtils.parseAndCache(request);
        assertSame(privatePath, request.getAttribute(ServletRequestPathUtils.PATH_ATTRIBUTE));
        request.setAttribute("host-marker", "changed");
        request.setAttribute("plugin-marker", new Object());
        assertTrue(Collections.list(request.getAttributeNames()).contains("plugin-marker"));
        request.setAttribute("plugin-marker", null);

        assertNull(request.getAttribute("plugin-marker"));
        assertSame(hostPath, host.getAttribute(ServletRequestPathUtils.PATH_ATTRIBUTE));
        assertEquals("original", host.getAttribute("host-marker"));
        assertNull(host.getAttribute("plugin-marker"));
        request.removeAttribute("host-marker");
        assertNull(request.getAttribute("host-marker"));
        assertEquals("original", host.getAttribute("host-marker"));
    }

    @Test
    void whenWrapAuthorizedRequestThenPreserveHostAccessWithoutAllowingReplacement() {
        var host = new MockHttpServletRequest("GET", "/plugin/probe/read");
        var access = new ApiRequestAccess(true, false, "probe.api.read"::equals);
        var wrapped = new PluginRequestWrapper(host, host.getRequestURI(), access);
        var request = new PrivateServletRequest(wrapped, new MockServletContext());

        assertSame(access, request.getAttribute(ApiRequestAccess.ATTRIBUTE));
        assertTrue(Collections.list(request.getAttributeNames()).contains(ApiRequestAccess.ATTRIBUTE));
        request.setAttribute(ApiRequestAccess.ATTRIBUTE, new ApiRequestAccess(true, false, permission -> true));
        request.removeAttribute(ApiRequestAccess.ATTRIBUTE);

        assertSame(access, request.getAttribute(ApiRequestAccess.ATTRIBUTE));
        assertEquals(200, ApiRequestAccess.status(request, "probe.api.read", false));
        assertEquals(403, ApiRequestAccess.status(request, "probe.api.write", false));
    }
}
