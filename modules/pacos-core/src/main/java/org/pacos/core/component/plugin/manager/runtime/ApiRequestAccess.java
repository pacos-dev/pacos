package org.pacos.core.component.plugin.manager.runtime;

import java.util.function.Predicate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Host policy for a single dispatch; never stored in a runtime or a worker ThreadLocal. */
public record ApiRequestAccess(boolean authenticated, boolean documentationRequest,
                               Predicate<String> allowedPermission) {

    public static final String ATTRIBUTE = ApiRequestAccess.class.getName();

    public static int status(HttpServletRequest request, String permission, boolean publicDocumentation) {
        if (!(request.getAttribute(ATTRIBUTE) instanceof ApiRequestAccess access)) {
            return HttpServletResponse.SC_UNAUTHORIZED;
        }
        if (publicDocumentation && access.documentationRequest() && permission == null) {
            return HttpServletResponse.SC_OK;
        }
        if (!access.authenticated()) {
            return HttpServletResponse.SC_UNAUTHORIZED;
        }
        return !publicDocumentation && permission != null && access.allowedPermission().test(permission)
                ? HttpServletResponse.SC_OK : HttpServletResponse.SC_FORBIDDEN;
    }
}
