package org.pacos.core;

import java.lang.ref.WeakReference;
import java.net.URL;
import java.net.URLClassLoader;

public final class JvmInfrastructureProbe {

    // Allow asynchronous GC and reference processing between bounded collection attempts.
    @SuppressWarnings("java:S2925")
    public static void main(String[] args) throws Exception {
        if (Boolean.parseBoolean(args[0])) {
            JvmInfrastructureInitializer.initialize();
        }
        var reference = invokePlugin();
        for (int attempt = 0; attempt < 50 && reference.get() != null; attempt++) {
            System.gc();
            Thread.sleep(50);
        }
        System.out.println(reference.get() == null ? "PLUGIN_COLLECTED" : "PLUGIN_RETAINED");
    }

    private static WeakReference<ClassLoader> invokePlugin() throws Exception {
        URL location = JvmInfrastructureProbe.class.getProtectionDomain().getCodeSource().getLocation();
        try (var loader = new URLClassLoader(new URL[] { location }, ClassLoader.getPlatformClassLoader())) {
            loader.loadClass("org.pacos.core.JvmSchedulerPluginProbe").getMethod("initialize").invoke(null);
            return new WeakReference<>(loader);
        }
    }
}
