package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

import org.pacos.base.exception.PacosException;
import org.pacos.base.security.Permission;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

public final class PluginPermissionDiscovery {

    private static final Logger LOG = LoggerFactory.getLogger(PluginPermissionDiscovery.class);

    private PluginPermissionDiscovery() {
    }

    public static Set<PermissionDefinition> scan(ClassLoader cl) {
        Set<PermissionDefinition> permissions = new HashSet<>();

        if (cl == null) {
            throw new PacosException("Class loader is null");
        }
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(cl);

        try {
            Resource[] resources = resolver.getResources("classpath*:org/pacos/**/*.class");

            for (Resource resource : resources) {
                collectPermissions(resource, cl, permissions);
            }

        } catch (IOException e) {
            throw new PacosException("Cannot scan permissions", e);
        }

        return Set.copyOf(permissions);
    }

    private static void collectPermissions(Resource resource, ClassLoader classLoader, Set<PermissionDefinition> permissions)
            throws IOException {
        Class<?> candidate;
        try {
            candidate = classLoader.loadClass(toClassName(resource));
        } catch (ClassNotFoundException e) {
            return;
        } catch (LinkageError e) {
            // An optional plugin may have been built against an older PacOS API.
            // Its broken class must not prevent the host or another plugin from starting.
            LOG.warn("Skipping permission scan for incompatible class {}", resource.getDescription(), e);
            return;
        }

        if (candidate.isEnum() && Permission.class.isAssignableFrom(candidate)) {
            for (Object enumValue : candidate.getEnumConstants()) {
                permissions.add(PermissionDefinition.copyOf((Permission) enumValue));
            }
        }
    }

    private static String toClassName(Resource resource) throws IOException {
        String path = resource.getURL().getPath();

        // load parts for.../classes/ lub z JAR-a
        if (path.contains("!")) {
            // for JAR: file:/.../module.jar!/org/pacos/X.class
            path = path.substring(path.indexOf("!") + 2);
        } else {
            // for directory
            path = path.substring(path.indexOf("classes/") + "classes/".length());
        }

        return path.replace("/", ".").replace(".class", "");
    }

}
