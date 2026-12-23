package org.pacos.core.component.plugin.manager.runtime;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginJar;
import org.pacos.core.component.plugin.manager.isolation.ArtifactLifecycleProbe;
import org.pacos.core.component.plugin.manager.runtime.artifact.SharedHostContractIndex;

/** Creates V2 fixtures whose contract archives share the preparer's cleanup lifecycle. */
public final class V2RuntimeTestSupport {

    private V2RuntimeTestSupport() {
    }

    public static IsolatedV2RuntimePreparer createPreparer() throws Exception {
        Path servlet = Path.of(System.getProperty("pacos.test.ideServletJar"));
        Path directory = Files.createTempDirectory("pacos-test-contract-");
        Path fixture = directory.resolve("artifact-lifecycle-probe.jar");
        HostContractRuntimeIndex host = null;
        try {
            String entry = ArtifactLifecycleProbe.class.getName().replace('.', '/') + ".class";
            try (var output = new JarOutputStream(Files.newOutputStream(fixture));
                 var input = ArtifactLifecycleProbe.class.getClassLoader().getResourceAsStream(entry)) {
                output.putNextEntry(new JarEntry(entry));
                input.transferTo(output);
                output.closeEntry();
            }
            try (var loader = new URLClassLoader(new URL[] { servlet.toUri().toURL() },
                    V2RuntimeTestSupport.class.getClassLoader())) {
                var artifact = new SharedHostContractIndex.Artifact("test:artifact-lifecycle-probe", fixture);
                host = HostContractRuntimeIndex.create(loader, artifact);
                return new IsolatedV2RuntimePreparer(V2RuntimeTestSupport.class.getClassLoader(), host);
            }
        } catch (Exception | Error failure) {
            if (host != null) {
                try {
                    host.close();
                } catch (Exception cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            try {
                Files.deleteIfExists(fixture);
                Files.deleteIfExists(directory);
            } catch (Exception cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    public static URLClassLoader prepareFixture(IsolatedV2RuntimePreparer preparer, String plugin, URL[] urls)
            throws Exception {
        var dto = new PluginDTO();
        dto.setGroupId("org.pacos.plugin");
        dto.setArtifactName(plugin);
        dto.setVersion("v2-fixture");
        var archive = new PluginJar(dto);
        Path destination = archive.getLibPath();
        Files.createDirectories(destination.getParent());
        try (var output = new JarOutputStream(Files.newOutputStream(destination))) {
            for (URL url : urls) {
                try (var input = new JarFile(Path.of(url.toURI()).toFile())) {
                    for (var entry : input.stream().toList()) {
                        output.putNextEntry(new JarEntry(entry.getName()));
                        try (var data = input.getInputStream(entry)) {
                            data.transferTo(output);
                        }
                        output.closeEntry();
                    }
                }
            }
        }
        return preparer.prepare(dto, archive).getPluginClassLoader();
    }
}
