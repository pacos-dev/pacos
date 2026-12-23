package org.pacos.core;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JvmInfrastructureInitializerTest {

    @Test
    void whenCallInitializeBeforePluginThenClassLoaderIsCollected() throws Exception {
        assertTrue(runProbe(true).contains("PLUGIN_COLLECTED"));
    }

    @Test
    void whenCallPluginBeforeInitializeThenClassLoaderIsRetained() throws Exception {
        assertTrue(runProbe(false).contains("PLUGIN_RETAINED"));
    }

    private String runProbe(boolean initialize) throws Exception {
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var process = new ProcessBuilder(java, "-Xmx128m", "-cp",
                System.getProperty("java.class.path"), JvmInfrastructureProbe.class.getName(),
                Boolean.toString(initialize)).redirectErrorStream(true).start();
        try {
            assertTrue(process.waitFor(20, TimeUnit.SECONDS));
            var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(0, process.exitValue(), output);
            return output;
        } finally {
            process.destroyForcibly();
        }
    }
}
