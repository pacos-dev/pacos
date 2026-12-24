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
        runProbe(true);
    }

    @Test
    void whenCallPluginBeforeInitializeThenClassLoaderIsRetained() throws Exception {
        runProbe(false);
    }

    @Test
    void whenCallInitializeThenNettyJfrIsDisabled() {
        var previous = System.getProperty("io.netty.jfr.enabled");
        try {
            System.setProperty("io.netty.jfr.enabled", "true");
            JvmInfrastructureInitializer.initialize();
            assertEquals("false", System.getProperty("io.netty.jfr.enabled"));
        } finally {
            if (previous == null) {
                System.clearProperty("io.netty.jfr.enabled");
            } else {
                System.setProperty("io.netty.jfr.enabled", previous);
            }
        }
    }

    private void runProbe(boolean initialize) throws Exception {
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var process = new ProcessBuilder(java, "-Xmx128m", "-cp",
                System.getProperty("java.class.path"), JvmInfrastructureProbe.class.getName(),
                Boolean.toString(initialize)).redirectErrorStream(true).start();
        try {
            assertTrue(process.waitFor(20, TimeUnit.SECONDS));
            var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(0, process.exitValue(), output);
        } finally {
            process.destroyForcibly();
        }
    }
}
