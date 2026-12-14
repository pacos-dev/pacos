package org.pacos.core.system.listener;

import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.HashSet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.pacos.base.security.Permission;
import org.pacos.core.component.security.service.PermissionService;
import org.pacos.core.component.token.service.ApiPermissionCatalog;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;
import org.pacos.core.component.plugin.manager.runtime.PluginPermissionDiscovery;
import java.util.UUID;
import org.springframework.context.ApplicationContext;

import lombok.Getter;

class PluginAppPermissionListenersTest {

    ApplicationContext context;
    PermissionService permissionService;
    ClassLoader classLoader;

    @Getter
    enum TestPermission implements Permission {

        A("test", "test", "test", ""),
        B("test1", "test", "test", "");

        private final String key;
        private final String label;
        private final String category;
        private final String description;

        TestPermission(String key, String label, String category, String description) {
            this.key = key;
            this.label = label;
            this.category = category;
            this.description = description;
        }

        @Override
        public String getDescription() {
            return description;
        }

    }

    @BeforeEach
    void setup() {
        context = mock(ApplicationContext.class);
        permissionService = mock(PermissionService.class);
        classLoader = mock(ClassLoader.class);
        when(context.getClassLoader()).thenReturn(classLoader);
    }

    @Test
    void whenCallPluginInitializedThenPermissionsResolved() {
        try (MockedStatic<PluginPermissionDiscovery> mocked = mockStatic(PluginPermissionDiscovery.class,
                CALLS_REAL_METHODS)) {
            Set<PermissionDefinition> perms = Set.of(PermissionDefinition.copyOf(TestPermission.A), PermissionDefinition.copyOf(TestPermission.B));
            mocked.when(() -> PluginPermissionDiscovery.scan(classLoader)).thenReturn(perms);

            var listener = new PluginPermissionsListeners(context, permissionService, new ApiPermissionCatalog());
            var activation = new PluginActivation(UUID.randomUUID(), "org.pacos.plugin", "test", "1");
            listener.initialized(activation, Set.of(PermissionDefinition.copyOf(TestPermission.A)));
            verify(permissionService).resolvePermissionDefinition(Set.of(PermissionDefinition.copyOf(TestPermission.A)));

            verify(permissionService).resolvePermissionDefinition(new HashSet<>(perms));
        }
    }
}