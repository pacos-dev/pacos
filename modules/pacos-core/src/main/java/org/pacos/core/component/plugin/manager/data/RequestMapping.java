package org.pacos.core.component.plugin.manager.data;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

/**
 * Legacy shared-Spring MVC adapter.
 */
public record RequestMapping(RequestMappingInfoHandlerMapping requestMappingInfoHandlerMapping,
                             RequestMappingHandlerAdapter requestMappingHandlerAdapter) implements PluginHttpEndpoint {

    @Override
    public boolean configured() {
        return requestMappingInfoHandlerMapping != null && requestMappingHandlerAdapter != null;
    }

    @Override
    public boolean exposesDocumentation(String path) {
        return requestMappingInfoHandlerMapping != null
                && requestMappingInfoHandlerMapping.getHandlerMethods().keySet().stream()
                .filter(info -> info.getPathPatternsCondition() != null)
                .filter(info -> !info.getPathPatternsCondition().getPatterns().isEmpty())
                .anyMatch(info -> info.getPathPatternsCondition().getFirstPattern().getPatternString().equals(path));
    }

    @Override
    public boolean dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
        var chain = requestMappingInfoHandlerMapping.getHandler(request);
        if (chain == null) {
            return false;
        }
        requestMappingHandlerAdapter.handle(request, response, chain.getHandler());
        return true;
    }
}
