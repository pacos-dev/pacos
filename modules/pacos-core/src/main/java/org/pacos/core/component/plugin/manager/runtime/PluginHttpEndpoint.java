package org.pacos.core.component.plugin.manager.runtime;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * HTTP boundary using only shared Servlet API types.
 */
public interface PluginHttpEndpoint {

    boolean configured();

    boolean exposesDocumentation(String path);

    boolean dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception;
}
