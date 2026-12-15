package org.pacos.core.config.api;

import java.io.IOException;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.runtime.ApiRequestAccess;
import org.pacos.core.component.token.service.ApiAuthorizationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The filter is responsible for redirecting traffic to the appropriate plugin
 */
@WebFilter(urlPatterns = "/plugin/*")
public class PluginRequestFilter implements Filter {

    private static final Logger logger = LoggerFactory.getLogger(PluginRequestFilter.class);
    private final ApiAuthorizationService authorization;

    public PluginRequestFilter(ApiAuthorizationService authorization) {
        this.authorization = authorization;
    }

    @Override
    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain filterChain)
            throws IOException, ServletException {

        HttpServletRequest request = (HttpServletRequest) servletRequest;
        HttpServletResponse response = (HttpServletResponse) servletResponse;

        String originalPath = request.getRequestURI();
        String[] parts = originalPath.split("/");
        if (parts.length < 3) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        String pluginName = parts[2];
        var endpoint = PluginResource.loadHttpEndpointForDispatch(pluginName);
        if (endpoint.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        if (!endpoint.get().configured()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND,
                    "Plugin does not have configured API: '" + pluginName + "'");
            return;
        }
        try {
            boolean documentation = originalPath.equals("/plugin/" + pluginName + "/v3/api-docs")
                    && ("GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod()));
            var principal = authorization.authenticate(request.getHeader("Authorization")).orElse(null);
            if (principal == null && !documentation) {
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
            var access = new ApiRequestAccess(principal != null, documentation,
                    permission -> authorization.isAuthorized(principal, endpoint.get().activationId(), pluginName, permission));
            var wrappedRequest = new PluginRequestWrapper(request, originalPath, access);
            logger.trace("Forwarding request to plugin API {}", pluginName);
            if (!endpoint.get().dispatch(wrappedRequest, response)) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        } catch (Exception e) {
            logger.error("Plugin API dispatch failed for {} ({})", pluginName, e.getClass().getName());
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
    }

}