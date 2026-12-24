package org.pacos.core;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Initializes shared JVM infrastructure before the Spring host context starts.
 * The Java 21 CompletableFuture delay scheduler otherwise inherits the access
 * control context of its first caller, potentially retaining a plugin classloader
 * after the plugin is uninstalled. Netty JFR integration is disabled before
 * plugin activation because its global recorder listeners can retain isolated
 * classloaders and their callers' access control contexts.
 */
final class JvmInfrastructureInitializer {

    private static final Logger LOG = LoggerFactory.getLogger(JvmInfrastructureInitializer.class);

    private JvmInfrastructureInitializer() {
    }

    static void initialize() {
        // Enforce this platform lifecycle requirement regardless of user configuration.
        // Netty JFR listeners can retain isolated plugin classloaders and their callers'
        // access control contexts after uninstall. Set this before Netty first initializes,
        // because changing the property later does not remove existing listeners.
        LOG.info("Initializing JVM infrastructure");
        System.setProperty("io.netty.jfr.enabled", "false");
        LOG.info("io.netty.jfr.enabled is set to false");
        CompletableFuture.runAsync(() -> {},
                CompletableFuture.delayedExecutor(1, TimeUnit.MILLISECONDS, Runnable::run)).join();
        LOG.info("JVM CompletableFuture delay scheduler initialized and Netty JFR disabled before plugin activation");
    }
}
