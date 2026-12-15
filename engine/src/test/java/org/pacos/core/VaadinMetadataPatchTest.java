package org.pacos.core;

import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.internal.ComponentMetaData;
import com.vaadin.flow.function.DeploymentConfiguration;
import com.vaadin.flow.internal.ReflectionCache;
import com.vaadin.flow.server.ServiceDestroyEvent;
import com.vaadin.flow.server.VaadinServlet;
import com.vaadin.flow.server.VaadinServletService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.runtime.PluginClassLoader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@Isolated("Uses a temporary plugin working directory")
// Classloader collection is nondeterministic; the bounded GC polling loop is part of the regression check.
@SuppressWarnings("java:S2925")
class VaadinMetadataPatchTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearFixtureMetadata() {
        ReflectionCache.clearAll(MetadataProbeComponent.class);
    }

    @Test
    void whenLoadComponentMetadataThenUseEnginePatchForReviewedFlowVersion() {
        assertEquals("25.4.0", ComponentUtil.class.getPackage().getImplementationVersion(),
                "Review or remove the engine ComponentMetaData patch when Flow changes");
        assertEquals(Application.class.getProtectionDomain().getCodeSource().getLocation(),
                ComponentMetaData.class.getProtectionDomain().getCodeSource().getLocation());
    }

    @Test
    void whenReadDependenciesForDifferentServicesThenReuseMetadataWithoutRegisteringCallbacks() {
        var first = newService();
        var second = newService();
        var destroyed = new AtomicInteger();
        first.addServiceDestroyListener(event -> destroyed.incrementAndGet());
        try {
            var dependencies = ComponentUtil.getDependencies(first, MetadataProbeComponent.class);
            assertFalse(dependencies.isEmpty());
            assertSame(dependencies, ComponentUtil.getDependencies(first, MetadataProbeComponent.class));
            assertSame(dependencies, ComponentUtil.getDependencies(second, MetadataProbeComponent.class));
            assertEquals(1, first.getEventBus().getListeners(ServiceDestroyEvent.class).size());
            assertEquals(0, second.getEventBus().getListeners(ServiceDestroyEvent.class).size());

            ReflectionCache.clearAll(MetadataProbeComponent.class);
            var replacement = ComponentUtil.getDependencies(first, MetadataProbeComponent.class);
            assertNotSame(dependencies, replacement);
            assertFalse(replacement.isEmpty());
            assertEquals(1, first.getEventBus().getListeners(ServiceDestroyEvent.class).size());
        } finally {
            first.destroy();
            second.destroy();
        }
        assertEquals(1, destroyed.get());
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.vaadinMetadata.gc", matches = "true")
    void whenRetireComponentClassesThenCollectLoadersWhileServiceRemainsAlive() throws Exception {
        var service = newService();
        var retired = new ArrayList<WeakReference<ClassLoader>>();
        try {
            for (int cycle = 0; cycle < 4; cycle++) {
                retired.add(retireComponent(service));
            }
            verifyCollected(retired);
            assertEquals(0, service.getEventBus().getListeners(ServiceDestroyEvent.class).size());
        } finally {
            service.destroy();
            Reference.reachabilityFence(service);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pacos.test.pluginIsolation.proxy.jar", matches = ".+")
    void whenRetireProxyWindowMetadataThenCollectLoadersWhileServiceRemainsAlive() throws Exception {
        Path jar = Path.of(System.getProperty("pacos.test.pluginIsolation.proxy.jar")).toAbsolutePath();
        assertTrue(Files.isRegularFile(jar));
        var plugin = new PluginDTO();
        plugin.setGroupId("org.pacos.plugin");
        plugin.setArtifactName("proxy");
        plugin.setVersion("0.1.0-SNAPSHOT");
        var service = newService();
        var retired = new ArrayList<WeakReference<ClassLoader>>();
        String previousDir = System.getProperty("workingDir");
        System.setProperty("workingDir", tempDir.toString());
        try {
            Path archive = new PluginJar(plugin).getLibPath();
            Files.createDirectories(archive.getParent());
            Files.copy(jar, archive);
            for (int cycle = 0; cycle < 4; cycle++) {
                retired.add(retireProxyWindow(service, plugin));
            }
            verifyCollected(retired);
            assertEquals(0, service.getEventBus().getListeners(ServiceDestroyEvent.class).size());
        } finally {
            if (previousDir == null) {
                System.clearProperty("workingDir");
            } else {
                System.setProperty("workingDir", previousDir);
            }
            service.destroy();
            Reference.reachabilityFence(service);
        }
    }

    private static WeakReference<ClassLoader> retireProxyWindow(VaadinServletService service, PluginDTO plugin)
            throws Exception {
        var jar = new PluginJar(plugin);
        try {
            var loader = assertInstanceOf(PluginClassLoader.class, jar.getPluginClassLoader());
            var component = loader.loadClass("org.pacos.plugin.proxy.view.PanelProxy").asSubclass(Component.class);
            assertSame(loader, component.getClassLoader());
            ComponentUtil.getDependencies(service, component);
            return new WeakReference<>(loader);
        } finally {
            jar.closeClassLoader();
        }
    }

    private static void verifyCollected(List<WeakReference<ClassLoader>> retired) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (retired.stream().anyMatch(reference -> !reference.refersTo(null))
                && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(100);
        }
        long remaining = retired.stream().filter(reference -> !reference.refersTo(null)).count();
        assertEquals(0, remaining, "Retained component classloaders");
    }

    private static WeakReference<ClassLoader> retireComponent(VaadinServletService service) throws Exception {
        String name = MetadataProbeComponent.class.getName();
        URL source = MetadataProbeComponent.class.getProtectionDomain().getCodeSource().getLocation();
        try (var loader = new URLClassLoader(new URL[]{source}, MetadataProbeComponent.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String className, boolean resolve) throws ClassNotFoundException {
                if (!name.equals(className)) {
                    return super.loadClass(className, resolve);
                }
                synchronized (getClassLoadingLock(className)) {
                    Class<?> type = findLoadedClass(className);
                    if (type == null) {
                        type = findClass(className);
                    }
                    if (resolve) {
                        resolveClass(type);
                    }
                    return type;
                }
            }
        }) {
            var component = loader.loadClass(name).asSubclass(Component.class);
            assertSame(loader, component.getClassLoader());
            assertFalse(ComponentUtil.getDependencies(service, component).isEmpty());
            ReflectionCache.clearAll(component);
            return new WeakReference<>(loader);
        }
    }

    private static VaadinServletService newService() {
        return new VaadinServletService(new VaadinServlet(), mock(DeploymentConfiguration.class));
    }

}
