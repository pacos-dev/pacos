package org.pacos.core.component.plugin.manager.isolation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.config.IntegrationTestContext;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.base.automation.AutomationExtensions;
import org.pacos.base.automation.ExecutableBlock;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.plugin.manager.data.PluginDataLoader;
import org.pacos.core.component.plugin.manager.runtime.InitializablePluginRuntime;
import org.pacos.core.component.plugin.manager.runtime.IsolatedPluginRuntimeFactory;
import org.pacos.core.component.plugin.manager.runtime.IsolatedV2RuntimePreparer;
import org.pacos.core.component.plugin.manager.runtime.V2RuntimeTestSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "pacos.test.automationSpi.bundles", matches = ".+")
@EnabledIfSystemProperty(named = "pacos.test.ideServletJar", matches = ".+")
class AutomationSpiArtifactIntegrationTest extends IntegrationTestContext {

    @TempDir
    Path temporary;
    @Autowired
    private ApplicationContext context;
    private String previousDir;
    private PluginResource resources;
    private IsolatedV2RuntimePreparer preparer;

    @BeforeEach
    void prepare() throws Exception {
        previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", temporary.toRealPath().toString());
        preparer = V2RuntimeTestSupport.createPreparer();
        resources = new PluginResource(context);
        VaadinMock.mockSystem();
    }

    @AfterEach
    void restore() throws Exception {
        if (preparer != null) {
            preparer.close();
        }
        if (previousDir == null) {
            System.clearProperty("workingDir");
        } else {
            System.setProperty("workingDir", previousDir);
        }
    }

    @Test
    void whenLoadMigratedPluginsThenDiscoverAndRegisterAcrossPrivateRuntimes() throws Exception {
        try (var api = activate("apinity"); var database = activate("database");
             var mock = activate("mockserver"); var automata = activate("automata")) {
            assertExtensions(api, Set.of("apinityRequest"), 0);
            assertExtensions(database, Set.of("updateQuery", "singleResultQuery"), 0);
            assertExtensions(mock, Set.of("startRestMockServer", "stopRestMockServer", "mockRestResponse"), 1);
            assertExtensions(automata, Set.of("exceptionBlock", "boundaryExceptionBlock"), 0);

            var listeners = automata.runtime.automationListeners();
            assertEquals(1, listeners.size());
            var listener = listeners.iterator().next();
            UUID duplicateId = UUID.randomUUID();
            var apiExtensions = api.runtime.discoverAutomationExtensions();
            var databaseExtensions = database.runtime.discoverAutomationExtensions();
            var mockExtensions = mock.runtime.discoverAutomationExtensions();

            assertThrows(IllegalArgumentException.class,
                    () -> listener.pluginInitialized(duplicateId, apiExtensions));
            assertThrows(IllegalArgumentException.class,
                    () -> listener.pluginInitialized(duplicateId, databaseExtensions));
            assertThrows(IllegalArgumentException.class,
                    () -> listener.pluginInitialized(duplicateId, mockExtensions));

            api.close();
            try (var replacement = activate("apinity")) {
                assertExtensions(replacement, Set.of("apinityRequest"), 0);
                assertNotSame(apiExtensions.blocks().getFirst().getClass(),
                        replacement.runtime.discoverAutomationExtensions().blocks().getFirst().getClass());
                var replacementExtensions = replacement.runtime.discoverAutomationExtensions();
                assertThrows(IllegalArgumentException.class,
                        () -> listener.pluginInitialized(duplicateId, replacementExtensions));
            }
        }
    }

    private void assertExtensions(ActivePlugin plugin, Set<String> expected, int cleanupCount) {
        AutomationExtensions extensions = plugin.runtime.discoverAutomationExtensions();
        assertEquals(expected, extensions.blocks().stream()
                .map(block -> block.basicData().blockType()).collect(Collectors.toSet()));
        assertEquals(expected.size(), extensions.blocks().size());
        assertEquals(cleanupCount, extensions.cleanupListeners().size());
        for (ExecutableBlock<?> block : extensions.blocks()) {
            assertNotSame(ExecutableBlock.class.getClassLoader(), block.getClass().getClassLoader());
            assertTrue(block.blockForm().beanClass().getName().startsWith("org.pacos.plugin."));
        }
    }

    private ActivePlugin activate(String name) throws Exception {
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName(name);
        plugin.setVersion("automation-spi-test");
        var factory = new IsolatedPluginRuntimeFactory(context);
        var jar = factory.archive(plugin);
        Files.createDirectories(jar.getLibPath().getParent());
        Files.copy(Path.of(System.getProperty("pacos.test.automationSpi.bundles")).resolve(name + ".jar"),
                jar.getLibPath(), StandardCopyOption.REPLACE_EXISTING);
        var runtime = factory.open(plugin, preparer.prepare(plugin, jar), new MockServletConfig(new MockServletContext(), name));
        try {
            runtime.initialize();
            var data = resources.add(plugin, new PluginDataLoader(runtime));
            return new ActivePlugin(plugin, data, runtime);
        } catch (Exception | Error failure) {
            runtime.close();
            throw failure;
        }
    }

    private final class ActivePlugin implements AutoCloseable {

        private final PluginDTO plugin;
        private final PluginDataLoader data;
        private final InitializablePluginRuntime runtime;
        private boolean closed;

        private ActivePlugin(PluginDTO plugin, PluginDataLoader data, InitializablePluginRuntime runtime) {
            this.plugin = plugin;
            this.data = data;
            this.runtime = runtime;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            data.beginWindowShutdown();
            resources.prepareDependentsForShutdown(data);
            data.prepareForShutdown();
            resources.remove(plugin);
            runtime.close();
            closed = true;
        }
    }
}
