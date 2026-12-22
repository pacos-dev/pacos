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
import org.springframework.test.util.ReflectionTestUtils;

public final class V2RuntimeTestSupport {

    private V2RuntimeTestSupport() {
    }

    public static IsolatedV2RuntimePreparer createPreparer() throws Exception {
        var preparer = new IsolatedV2RuntimePreparer();
        Path servlet = Path.of(System.getProperty("pacos.test.ideServletJar"));
        try (var loader = new URLClassLoader(new URL[] { servlet.toUri().toURL() },
                V2RuntimeTestSupport.class.getClassLoader())) {
            ReflectionTestUtils.setField(preparer, "host", HostContractRuntimeIndex.create(loader));
        }
        return preparer;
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
