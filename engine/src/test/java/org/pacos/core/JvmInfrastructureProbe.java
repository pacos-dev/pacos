package org.pacos.core;

import java.lang.ref.WeakReference;
import java.net.URL;
import java.net.URLClassLoader;

public final class JvmInfrastructureProbe {

    // Allow asynchronous GC and reference processing between bounded collection attempts.
    @SuppressWarnings("java:S2925")
    public static void main(String[] args) throws Exception {
        if (Boolean.parseBoolean(args[0])) {
            System.setProperty("io.netty.jfr.enabled", "true");
            JvmInfrastructureInitializer.initialize();
            if (!"false".equals(System.getProperty("io.netty.jfr.enabled"))) {
                throw new AssertionError("Netty JFR must be disabled");
            }
        }
        var reference = invokePlugin();
        for (int attempt = 0; attempt < 50 && reference.get() != null; attempt++) {
            System.gc();
            Thread.sleep(50);
        }
        if ((reference.get() == null) != Boolean.parseBoolean(args[0])) {
            throw new AssertionError("Unexpected plugin classloader reachability");
        }
    }

    private static WeakReference<ClassLoader> invokePlugin() throws Exception {
        URL location = JvmInfrastructureProbe.class.getProtectionDomain().getCodeSource().getLocation();
        try (var loader = new URLClassLoader(new URL[] { location }, ClassLoader.getPlatformClassLoader())) {
            loader.loadClass("org.pacos.core.JvmSchedulerPluginProbe").getMethod("initialize").invoke(null);
            return new WeakReference<>(loader);
        }
    }
}
