package org.pacos.core.component.plugin.manager.isolation;

import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.function.DeploymentConfiguration;
import com.vaadin.flow.internal.ReflectionCache;
import com.vaadin.flow.server.ServiceDestroyEvent;
import com.vaadin.flow.server.ServiceDestroyListener;
import com.vaadin.flow.server.VaadinServlet;
import com.vaadin.flow.server.VaadinServletService;
import com.vaadin.flow.shared.Registration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@Isolated("Uses actual Vaadin service metadata and temporary plugin persistence")
@EnabledIfSystemProperty(named = "pacos.test.pluginIsolation.vaadinMetadata", matches = "true")
class PluginVaadinMetadataIsolationExperimentTest {

    @TempDir
    Path tempDir;

    private Path working;
    private URL[] archive;
    private String previousDir;

    @BeforeEach
    void configureArchive() throws Exception {
        previousDir = System.getProperty("workingDir");
        working = Files.createDirectory(tempDir.resolve("working"));
        Path jar = Path.of(System.getProperty("pacos.test.pluginIsolation.proxy.jar")).toAbsolutePath();
        assertTrue(Files.isRegularFile(jar));
        archive = MultiPluginIsolationExperimentTest.archive("proxy", jar, tempDir.resolve("fixture.jar"));
        System.setProperty("workingDir", working.toString());
    }

    @AfterEach
    void restoreWorkingDirectory() {
        if (previousDir == null) {
            System.clearProperty("workingDir");
        } else {
            System.setProperty("workingDir", previousDir);
        }
    }

    @Test
    void whenEvictWindowMetadataThenServiceCallbackStillRetainsPluginUntilServiceIsReleased() throws Exception {
        var retained = verifyServiceLifetime(archive, working);
        MultiPluginIsolationExperimentTest.verifyCollected("vaadin-service-released", List.of(retained));
    }

    @Test
    void whenRemoveOwnedMetadataRegistrationThenCollectRetiredPluginsWithoutRemovingHostListeners() throws Exception {
        verifyTargetedRelease(archive, working);
    }

    private static void verifyTargetedRelease(URL[] archive, Path working) throws Exception {
        var service = new RegistrationProbeService();
        var hostDestroyed = new AtomicInteger();
        service.addServiceDestroyListener(event -> hostDestroyed.incrementAndGet());
        var hostMetadata = ComponentUtil.getDependencies(service, HostControl.class);
        int baseline = listenerCount(service);
        var retired = new ArrayList<WeakReference<ClassLoader>>();
        try {
            for (int cycle = 1; cycle <= 4; cycle++) {
                retired.add(retireWithRegistration(archive, working, cycle, service, baseline));
            }
            MultiPluginIsolationExperimentTest.verifyCollected("vaadin-owned-registration", retired);
            assertEquals(baseline, listenerCount(service));
            assertSame(hostMetadata, ComponentUtil.getDependencies(service, HostControl.class));
            assertEquals(0, hostDestroyed.get());
        } finally {
            service.destroy();
            ReflectionCache.clearAll(HostControl.class);
        }
        assertEquals(1, hostDestroyed.get());
        Reference.reachabilityFence(service);
    }

    private static WeakReference<ClassLoader> retireWithRegistration(URL[] archive, Path working, int cycle,
                                                                      RegistrationProbeService service, int baseline)
            throws Exception {
        try (var activation = MultiPluginIsolationExperimentTest.open("proxy", cycle, archive, working)) {
            var componentType = activation.discoverExtensions().windows().iterator().next().activatorClass();
            var registration = service.captureMetadataRegistration(componentType);
            try {
                assertEquals(baseline + 1, listenerCount(service));
                activation.prepareShutdown();
            } finally {
                registration.remove();
                ReflectionCache.clearAll(componentType);
            }
            assertEquals(baseline, listenerCount(service));
            return activation.reference();
        }
    }

    private static WeakReference<ClassLoader> verifyServiceLifetime(URL[] archive, Path working) throws Exception {
        var service = new VaadinServletService(new VaadinServlet(), mock(DeploymentConfiguration.class));
        try {
            int baseline = listenerCount(service);
            var control = retire(archive, working, 1, service, false);
            assertEquals(baseline, listenerCount(service));
            MultiPluginIsolationExperimentTest.verifyCollected("vaadin-metadata-control", List.of(control));
            var retained = retire(archive, working, 2, service, true);
            assertEquals(baseline + 1, listenerCount(service));
            System.gc();
            assertFalse(retained.refersTo(null));
            System.out.println("VAADIN metadata callback remains registered after targeted eviction: "
                    + listenerCount(service));
            ClassLoaderRetentionDiagnostics.dumpOnFailure("vaadin-service-metadata");
            return retained;
        } finally {
            service.destroy();
            Reference.reachabilityFence(service);
        }
    }

    private static WeakReference<ClassLoader> retire(URL[] archive, Path working, int cycle,
                                                     VaadinServletService service, boolean registerDependencies)
            throws Exception {
        try (var activation = MultiPluginIsolationExperimentTest.open("proxy", cycle, archive, working)) {
            var config = activation.discoverExtensions().windows().iterator().next();
            var componentType = config.activatorClass();
            try {
                if (registerDependencies) {
                    ComponentUtil.getDependencies(service, componentType);
                    ComponentUtil.getDependencies(service, componentType);
                }
                activation.prepareShutdown();
            } finally {
                ReflectionCache.clearAll(componentType);
            }
            return activation.reference();
        }
    }

    private static int listenerCount(VaadinServletService service) {
        return service.getEventBus().getListeners(ServiceDestroyEvent.class).size();
    }

    private static final class HostControl extends Div {
    }

    private static final class RegistrationProbeService extends VaadinServletService {

        private boolean capturing;
        private Registration captured;

        private RegistrationProbeService() {
            super(new VaadinServlet(), mock(DeploymentConfiguration.class));
        }

        private Registration captureMetadataRegistration(Class<? extends Component> type) {
            capturing = true;
            try {
                ComponentUtil.getDependencies(this, type);
                ComponentUtil.getDependencies(this, type);
                var registration = captured;
                assertNotNull(registration);
                return registration;
            } finally {
                captured = null;
                capturing = false;
            }
        }

        @Override
        public Registration addServiceDestroyListener(ServiceDestroyListener listener) {
            var registration = super.addServiceDestroyListener(listener);
            if (capturing) {
                assertNull(captured);
                captured = registration;
            }
            return registration;
        }
    }

}
