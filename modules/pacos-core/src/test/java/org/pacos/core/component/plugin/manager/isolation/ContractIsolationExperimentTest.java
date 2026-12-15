package org.pacos.core.component.plugin.manager.isolation;

import java.lang.ref.WeakReference;
import java.net.URL;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.internal.ReflectionCache;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.base.automation.ExecutableBlock;
import org.pacos.base.automation.ProcessVariableManager;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateSnapshot;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.listener.PluginListener;
import org.pacos.core.component.plugin.manager.isolation.contracts.ContractRuntimeFixture;
import org.pacos.core.component.tabsheet.service.PluginTabSheetStateStore;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "pacos.test.contractIsolation", matches = "true")
// The bounded GC polling loop verifies classloader reclamation rather than assuming a fixed completion time.
@SuppressWarnings("java:S2925")
class ContractIsolationExperimentTest {

    @TempDir
    Path tempDir;

    private URL[] urls;

    @BeforeEach
    void createArchive() throws Exception {
        urls = ContractRuntimeArchive.create(tempDir.resolve("contracts.jar"));
    }

    @Test
    void whenLoadIndependentContextsThenSharedContractsAndVaadinRemainCompatible() throws Exception {
        runCycle("functional", true);
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.persistenceIsolation.gc", matches = "true")
    void whenRepeatIndependentContextsThenAllClassLoadersBecomeCollectible() throws Exception {
        verifyCycles(true);
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.contractIsolation.baseline", matches = "true")
    void whenRepeatWithoutVaadinEvictionThenAllClassLoadersBecomeCollectible() throws Exception {
        verifyCycles(false);
    }

    private void verifyCycles(boolean evictUiMetadata) throws Exception {
        List<WeakReference<ClassLoader>> references = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            references.addAll(runCycle("cycle-" + i, evictUiMetadata));
        }
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (references.stream().anyMatch(reference -> !reference.refersTo(null))
                && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(100);
        }
        var result = ClassLoaderRetentionDiagnostics.capture("contract-isolation", List.of(), references);
        System.out.println(result.summary());
        if (!result.privateCycles().isEmpty()) {
            ClassLoaderRetentionDiagnostics.dumpOnFailure("contract-isolation");
        }
        assertTrue(result.privateCycles().isEmpty(), result.summary());
    }

    private List<WeakReference<ClassLoader>> runCycle(String name, boolean evictUiMetadata) throws Exception {
        var hostStore = new StateStoreProbe();
        var key = new TabSheetStateKey("provider", "probe");
        var busy = new AtomicBoolean(true);
        var variables = new VariableProbe();
        try (var providerLoader = loader(name + "-provider");
             var consumerLoader = loader(name + "-consumer");
             var provider = open(providerLoader, new PluginTabSheetStateStore(hostStore, "provider"), busy);
             var consumer = open(consumerLoader, new PluginTabSheetStateStore(hostStore, "consumer"), new AtomicBoolean())) {
            verifyIdentity(providerLoader, consumerLoader);
            assertEquals("revision", provider.saveState("provider"));
            assertEquals(key, hostStore.savedKey);
            assertThrows(IllegalArgumentException.class, () -> provider.saveState("consumer"));
            var settings = provider.settings().getFirst();
            assertSame(providerLoader, settings.getClass().getClassLoader());
            var page = settings.generateContent();
            assertSame(providerLoader, page.getClass().getClassLoader());
            assertNotSame(page, settings.generateContent());
            page.dispose();
            Class<?> pageType = page.getClass();
            var registration = new ContractRuntimeRegistration(provider);
            try (var use = registration.acquireBlock()) {
                use.invoke(consumer, variables);
                assertEquals("result", variables.name);
                assertEquals("executed", variables.value);
                assertThrows(IllegalStateException.class, registration::stop);
                assertTrue(registration.registered());
                assertTrue(provider.active());
            }
            assertThrows(IllegalStateException.class, registration::acquireBlock);
            assertThrows(IllegalStateException.class, registration::stop);
            assertTrue(provider.active());
            busy.set(false);
            registration.stop();
            assertFalse(registration.registered());
            assertFalse(provider.active());
            assertTrue(consumer.active());
            registration.stop();
            if (evictUiMetadata) {
                evictOwnedMetadata(pageType);
            }
            return List.of(new WeakReference<>(providerLoader), new WeakReference<>(consumerLoader));
        }
    }

    private static void evictOwnedMetadata(Class<?> pageType) {
        var controlCache = new ReflectionCache<Object, String>(Class::getName);
        controlCache.get(String.class);
        controlCache.get(pageType);
        ReflectionCache.clearAll(pageType);
        assertFalse(controlCache.contains(pageType));
        assertTrue(controlCache.contains(String.class));
    }

    private static final class StateStoreProbe implements TabSheetStateStore {

        private TabSheetStateKey savedKey;

        @Override
        public Optional<TabSheetStateSnapshot> load(TabSheetStateKey key) {
            return Optional.empty();
        }

        @Override
        public String save(TabSheetStateKey key, int schemaVersion, String json, String expectedRevision) {
            savedKey = key;
            return "revision";
        }

        @Override
        public void reset(TabSheetStateKey key, String expectedRevision) {
            savedKey = null;
        }
    }

    private static final class VariableProbe implements ProcessVariableManager {

        private String name;
        private Object value;

        @Override
        public Object getVariable(String name) {
            return name.equals(this.name) ? value : null;
        }

        @Override
        public void setVariable(String name, Object value) {
            this.name = name;
            this.value = value;
        }
    }

    private SelectivePluginClassLoader loader(String name) {
        return new SelectivePluginClassLoader(name, urls, getClass().getClassLoader(),
                Set.of(ContractRuntimeFixture.class.getPackageName() + ".", "org.springframework.", "org.aopalliance."),
                Set.of("META-INF/spring.", "META-INF/spring/"));
    }

    private static ContractRuntimeProbe open(ClassLoader loader, TabSheetStateStore store, AtomicBoolean busy)
            throws Exception {
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);
        try {
            var type = loader.loadClass(ContractRuntimeFixture.class.getName());
            return (ContractRuntimeProbe) type.getConstructor(TabSheetStateStore.class, AtomicBoolean.class)
                    .newInstance(store, busy);
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    private static void verifyIdentity(ClassLoader provider, ClassLoader consumer) throws Exception {
        for (Class<?> contract : List.of(TabSheetStateStore.class, SettingTab.class, ExecutableBlock.class,
                Component.class, ContractRuntimeProbe.class)) {
            assertSame(contract, provider.loadClass(contract.getName()));
            assertSame(contract, consumer.loadClass(contract.getName()));
        }
        Class<?> privateContext = provider.loadClass(ApplicationContext.class.getName());
        assertNotSame(ApplicationContext.class, privateContext);
        assertNotSame(privateContext, consumer.loadClass(ApplicationContext.class.getName()));
        assertSame(ApplicationContext.class, PluginListener.class.getMethod("pluginInitialized", ApplicationContext.class)
                .getParameterTypes()[0]);
    }
}
