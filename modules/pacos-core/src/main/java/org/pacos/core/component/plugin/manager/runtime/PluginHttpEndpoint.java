package org.pacos.core.component.plugin.manager.runtime;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * HTTP boundary using only shared Servlet API types.
 */
public interface PluginHttpEndpoint {

    default UUID activationId() {
        return null;
    }

    boolean configured();

    boolean exposesDocumentation(String path);

    boolean dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception;
}
