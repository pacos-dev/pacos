package org.pacos.core.config.api;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.pacos.core.component.plugin.manager.runtime.ApiRequestAccess;
import jakarta.servlet.http.HttpServletRequestWrapper;

/**
 * A class wrapping the original request that allows override the original url to handle it correctly on the plugin side
 * eg. /plugin/plugin_name/api will be overridden by /api
 */
public class PluginRequestWrapper extends HttpServletRequestWrapper {
    private final String newPath;
    private final ApiRequestAccess access;

    public PluginRequestWrapper(HttpServletRequest request, String newPath) {
        this(request, newPath, null);
    }

    public PluginRequestWrapper(HttpServletRequest request, String newPath, ApiRequestAccess access) {
        super(request);
        this.access = access;
        this.newPath = newPath;
    }

    @Override
    public String getRequestURI() {
        return newPath;
    }

    @Override
    public String getServletPath() {
        return getRewrittenServletPath();
    }

    @Override
    public Object getAttribute(String name) {
        return ApiRequestAccess.ATTRIBUTE.equals(name) ? access : super.getAttribute(name);
    }

    @Override
    public boolean isAsyncSupported() {
        return false;
    }

    @Override
    public AsyncContext startAsync() {
        throw new IllegalStateException("Plugin API requests must complete synchronously");
    }

    @Override
    public AsyncContext startAsync(ServletRequest request, ServletResponse response) {
        throw new IllegalStateException("Plugin API requests must complete synchronously");
    }

    private String getRewrittenServletPath() {
        return newPath;
    }
}