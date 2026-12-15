package org.pacos.runtime.spring;

import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.pacos.core.component.plugin.manager.runtime.ApiRequestAccess;

/** Keeps framework request metadata inside the private Spring dispatch. */
final class PrivateServletRequest extends HttpServletRequestWrapper {

    private static final String SPRING_ATTRIBUTE_PREFIX = "org.springframework.";

    private final ServletContext context;
    private final Map<String, Object> attributes = new HashMap<>();

    PrivateServletRequest(HttpServletRequest request, ServletContext context) {
        super(request);
        this.context = context;
        for (String name : Collections.list(request.getAttributeNames())) {
            if (!name.startsWith(SPRING_ATTRIBUTE_PREFIX)) {
                Object value = request.getAttribute(name);
                if (value != null) {
                    attributes.put(name, value);
                }
            }
        }
        // The host authorization wrapper exposes this attribute without enumerating it.
        Object access = request.getAttribute(ApiRequestAccess.ATTRIBUTE);
        if (access != null) {
            attributes.put(ApiRequestAccess.ATTRIBUTE, access);
        }
    }

    @Override
    public ServletContext getServletContext() {
        return context;
    }

    @Override
    public Object getAttribute(String name) {
        return attributes.get(name);
    }

    @Override
    public Enumeration<String> getAttributeNames() {
        return Collections.enumeration(Set.copyOf(attributes.keySet()));
    }

    @Override
    public void setAttribute(String name, Object value) {
        if (ApiRequestAccess.ATTRIBUTE.equals(name)) {
            return;
        }
        if (value == null) {
            attributes.remove(name);
        } else {
            attributes.put(name, value);
        }
    }

    @Override
    public void removeAttribute(String name) {
        if (!ApiRequestAccess.ATTRIBUTE.equals(name)) {
            attributes.remove(name);
        }
    }
}
