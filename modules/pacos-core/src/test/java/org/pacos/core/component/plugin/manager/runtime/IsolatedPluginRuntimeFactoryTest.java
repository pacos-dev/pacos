package org.pacos.core.component.plugin.manager.runtime;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.credential.CredentialService;
import org.pacos.base.diagnostics.ClassLoaderDiagnostics;
import org.pacos.base.security.SecretEncryptionService;
import org.pacos.base.session.UserContextProvider;
import org.pacos.base.session.UserDTO;
import org.pacos.base.variable.VariableProcessor;
import org.pacos.core.component.credential.service.CredentialVaultService;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.config.PacosJsonConfiguration;
import org.pacos.runtime.spring.IsolatedSpringRuntime;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.GenericWebApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Isolated("Uses a temporary plugin working directory")
class IsolatedPluginRuntimeFactoryTest {

    @TempDir
    Path tempDir;

    private String previousDir;

    @BeforeEach
    void prepareDirectory() {
        previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", tempDir.toString());
    }

    @AfterEach
    void restoreDirectory() {
        if (previousDir == null) {
            System.clearProperty("workingDir");
        } else {
            System.setProperty("workingDir", previousDir);
        }
    }

    @Test
    void whenExportHostServicesThenExposeOnlyExplicitScopedContracts() {
        try (var host = new GenericApplicationContext()) {
            var tabs = mock(TabSheetStateStore.class);
            var workbench = mock(WorkbenchStateStore.class);
            host.getBeanFactory().registerSingleton("tabs", tabs);
            host.getBeanFactory().registerSingleton("workbench", workbench);
            host.getBeanFactory().registerSingleton("internal", new StringBuilder("internal"));
            host.getBeanFactory().registerSingleton("pacosObjectMapper", new PacosJsonConfiguration().pacosObjectMapper());
            host.refresh();
            var factory = new IsolatedPluginRuntimeFactory(host);

            var exports = factory.exports("proxy");

            assertEquals(Set.of(TabSheetStateStore.class, WorkbenchStateStore.class), exports.keySet());
            var tabStore = TabSheetStateStore.class.cast(exports.get(TabSheetStateStore.class));
            var workbenchStore = WorkbenchStateStore.class.cast(exports.get(WorkbenchStateStore.class));
            var tabKey = new TabSheetStateKey("proxy", "tabs");
            var workbenchKey = new WorkbenchKey("proxy", "layout");
            when(tabs.load(tabKey)).thenReturn(Optional.empty());
            when(workbench.load(workbenchKey)).thenReturn(Optional.empty());
            assertEquals(Optional.empty(), tabStore.load(tabKey));
            assertEquals(Optional.empty(), workbenchStore.load(workbenchKey));
            var foreignTab = new TabSheetStateKey("other", "tabs");
            var foreignWorkbench = new WorkbenchKey("other", "layout");
            assertThrows(IllegalArgumentException.class, () -> tabStore.load(foreignTab));
            assertThrows(IllegalArgumentException.class, () -> workbenchStore.load(foreignWorkbench));
            assertThrows(UnsupportedOperationException.class, exports::clear);
        }
    }

    @Test
    void whenOpenWithoutServletContextThenRejectBeforeLoadingArchive() {
        try (var host = new GenericApplicationContext()) {
            host.refresh();
            var factory = new IsolatedPluginRuntimeFactory(host);
            var plugin = plugin();
            var jar = mock(PluginJar.class);
            assertThrows(IllegalStateException.class, () -> factory.open(plugin, jar));
            verifyNoInteractions(jar);
        }
    }

    @Test
    void whenOpenFromParentLoaderThenRejectUnisolatedBridge() throws Exception {
        try (var host = new GenericWebApplicationContext();
             var loader = new URLClassLoader(new URL[0], getClass().getClassLoader())) {
            host.setServletContext(new MockServletContext());
            host.refresh();
            var factory = new IsolatedPluginRuntimeFactory(host);
            var plugin = plugin();
            var jar = mock(PluginJar.class);
            when(jar.getPluginClassLoader()).thenReturn(loader);
            assertThrows(IllegalStateException.class, () -> factory.open(plugin, jar));
        }
    }

    @Test
    void whenOpenFromPlatformSourceThenRestoreCallerClassLoader() throws Exception {
        var original = Thread.currentThread().getContextClassLoader();
        URL source = IsolatedSpringRuntime.class.getProtectionDomain().getCodeSource().getLocation();
        try (var host = new GenericWebApplicationContext();
             var loader = new RuntimeBridgeLoader(source, getClass().getClassLoader())) {
            host.setServletContext(new MockServletContext());
            host.refresh();
            var factory = new IsolatedPluginRuntimeFactory(host);
            var plugin = plugin();
            var jar = mock(PluginJar.class);
            when(jar.getPluginClassLoader()).thenReturn(loader);
            var runtime = factory.open(plugin, jar);
            try {
                assertTrue(runtime instanceof IsolatedPluginRuntime);
                assertSame(original, Thread.currentThread().getContextClassLoader());
            } finally {
                runtime.close();
            }
            assertSame(original, Thread.currentThread().getContextClassLoader());
            verify(jar).closeClassLoader();
        }
    }

    @Test
    void whenExportAdditionalServicesThenReturnOnlySharedFacades() {
        try (var host = new GenericApplicationContext()) {
            var credentials = mock(CredentialVaultService.class);
            var variables = mock(VariableProcessor.class);
            UserContextProvider userContexts = mock(UserContextProvider.class);
            UserDTO user = new UserDTO(1, "owner", 3);
            when(userContexts.findUserContext(1)).thenReturn(Optional.of(user));
            host.getBeanFactory().registerSingleton("userContexts", userContexts);
            var encryption = mock(SecretEncryptionService.class);
            var diagnostics = mock(ClassLoaderDiagnostics.class);
            host.getBeanFactory().registerSingleton("diagnostics", diagnostics);
            host.getBeanFactory().registerSingleton("credentials", credentials);
            host.getBeanFactory().registerSingleton("variables", variables);
            host.getBeanFactory().registerSingleton("encryption", encryption);
            host.refresh();
            var exports = new IsolatedPluginRuntimeFactory(host).exports("probe");
            assertEquals(Set.of(CredentialService.class, VariableProcessor.class, UserContextProvider.class, SecretEncryptionService.class, ClassLoaderDiagnostics.class),
                    exports.keySet());
            assertNotSame(credentials, exports.get(CredentialService.class));
            assertNotSame(variables, exports.get(VariableProcessor.class));
            assertNotSame(userContexts, exports.get(UserContextProvider.class));
            UserContextProvider exported = (UserContextProvider) exports.get(UserContextProvider.class);
            assertEquals(Optional.of(user), exported.findUserContext(1));
            verify(userContexts).findUserContext(1);
            assertNotSame(encryption, exports.get(SecretEncryptionService.class));
            assertNotSame(diagnostics, exports.get(ClassLoaderDiagnostics.class));
            ((ClassLoaderDiagnostics) exports.get(ClassLoaderDiagnostics.class)).snapshot();
            verify(diagnostics).snapshot();
        }
    }

    private static PluginDTO plugin() {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("coverageempty");
        plugin.setVersion("1.0");
        return plugin;
    }

    private static final class RuntimeBridgeLoader extends URLClassLoader {
        private RuntimeBridgeLoader(URL source, ClassLoader parent) {
            super(new URL[]{source}, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("org.pacos.runtime.spring.")) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> type = findLoadedClass(name);
                if (type == null) {
                    type = findClass(name);
                }
                if (resolve) {
                    resolveClass(type);
                }
                return type;
            }
        }
    }

}
