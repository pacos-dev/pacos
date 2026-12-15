package org.pacos.core.component.plugin.manager.isolation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.internal.CurrentInstance;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.function.DeploymentConfiguration;
import org.config.VaadinMock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.base.security.PermissionName;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.base.window.manager.WindowInitializingException;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.runtime.PluginExtensions;
import org.pacos.core.component.plugin.manager.runtime.PluginRuntime;
import org.pacos.core.component.plugin.manager.runtime.PluginHttpEndpoint;
import org.pacos.core.system.manager.WindowManagerImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Isolated("Uses test Vaadin current instances and a temporary working directory")
@EnabledIfSystemProperty(named = "pacos.test.pluginIsolation.windows", matches = "true")
class PluginWindowIsolationExperimentTest {

    @TempDir
    Path tempDir;

    @Test
    void whenOpenProxyInTwoSessionsThenCreateIndependentWindowsAndRejectNewWindowsDuringShutdown() throws Exception {
        Path working = Files.createDirectory(tempDir.resolve("working"));
        Path jar = Path.of(System.getProperty("pacos.test.pluginIsolation.proxy.jar")).toAbsolutePath();
        assertTrue(Files.isRegularFile(jar));
        String previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", working.toString());
        try {
            var archive = MultiPluginIsolationExperimentTest.archive("proxy", jar, tempDir.resolve("fixture.jar"));
            try (var activation = MultiPluginIsolationExperimentTest.open("proxy", 1, archive, working)) {
                verifyWindows(activation);
            }
        } finally {
            VaadinMock.mockSystem();
            CurrentInstance.clearAll();
            if (previousDir == null) {
                System.clearProperty("workingDir");
            } else {
                System.setProperty("workingDir", previousDir);
            }
        }
    }

    private void verifyWindows(MultiPluginIsolationExperimentTest.Activation activation) {
        var owner = new PluginDataLoader(runtime(activation));
        var configType = owner.getWindowConfigSet().iterator().next().getClass();
        try (var resources = mockStatic(PluginResource.class)) {
            resources.when(() -> PluginResource.findWindowOwner(configType)).thenReturn(Optional.of(owner));
            var first = openSession(configType, 2);
            try {
                var second = openSession(configType, 3);
                try {
                    assertNotSame(first.window(), second.window());
                    assertNotSame(first.session(), second.session());
                    assertNotSame(first.ui().getInternals(), second.ui().getInternals());
                    assertSame(activation.reference().get(), first.window().getClass().getClassLoader());
                    assertSame(activation.reference().get(), second.window().getClass().getClassLoader());
                    owner.beginWindowShutdown();
                    var manager = second.manager();
                    assertThrows(WindowInitializingException.class, () -> manager.showWindow(configType));
                    assertEquals(1, second.manager().getAllInitializedWindows().size());
                } finally {
                    second.close();
                }
                assertEquals(1, first.manager().getAllInitializedWindows().size());
            } finally {
                first.close();
            }
            owner.prepareForShutdown();
        }
    }

    private WindowSession openSession(Class<? extends WindowConfig> configType, int userId) {
        var system = VaadinMock.mockSystem(new UserDTO(userId, "probe", 0));
        var manager = new WindowManagerImpl();
        doReturn(manager).when(system).getWindowManager();
        var session = VaadinSession.getCurrent();
        var user = new UserSession(new UserDTO(userId, "probe", 0), Set.of(new PermissionName("proxy.view")));
        user.setUiSystem(system);
        when(session.getAttribute(UserSession.class)).thenReturn(user);
        CurrentInstance.set(UserSession.class, user);
        var service = mock(VaadinService.class);
        var deployment = mock(DeploymentConfiguration.class);
        when(deployment.isProductionMode()).thenReturn(true);
        when(service.getDeploymentConfiguration()).thenReturn(deployment);
        when(session.getService()).thenReturn(service);
        when(session.getConfiguration()).thenReturn(deployment);
        when(session.hasLock()).thenReturn(true);
        var ui = UI.getCurrent();
        DesktopWindow window = manager.showWindow(configType);
        assertTrue(window.isOpened());
        assertSame(ui.getInternals(), window.getUI().orElseThrow().getInternals());
        assertSame(session, window.getUI().orElseThrow().getSession());
        assertEquals(1, manager.getAllInitializedWindows().size());
        return new WindowSession(session, ui, manager, window);
    }

    private static PluginRuntime runtime(MultiPluginIsolationExperimentTest.Activation activation) {
        return new PluginRuntime() {
            @Override
            public PluginExtensions discoverExtensions() {
                return activation.discoverExtensions();
            }

            @Override
            public <T extends WindowConfig> T resolveWindowConfig(Class<T> type) {
                return activation.resolveWindowConfig(type);
            }

            @Override
            public DesktopWindow createWindow(WindowConfig config) {
                return activation.createWindow(config);
            }

            @Override
            public PluginHttpEndpoint httpEndpoint() {
                return null;
            }

            @Override
            public void prepareForShutdown() {
                activation.prepareShutdown();
            }

            @Override
            public void close() {
                try {
                    activation.close();
                } catch (Exception failure) {
                    throw new IllegalStateException("Could not close runtime", failure);
                }
            }
        };
    }

    private record WindowSession(VaadinSession session, UI ui, WindowManagerImpl manager, DesktopWindow window) {
        void close() {
            VaadinSession.setCurrent(session);
            UI.setCurrent(ui);
            manager.detachAll();
            assertTrue(manager.getAllInitializedWindows().isEmpty());
            assertTrue(window.getParent().isEmpty());
        }
    }
}
