package org.pacos.core;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Initializes shared JVM infrastructure before the Spring host context starts.
 * The Java 21 CompletableFuture delay scheduler otherwise inherits the access
 * control context of its first caller, potentially retaining a plugin classloader
 * after the plugin is uninstalled.
 */
final class JvmInfrastructureInitializer {

    private static final Logger LOG = LoggerFactory.getLogger(JvmInfrastructureInitializer.class);

    private JvmInfrastructureInitializer() {
    }

    static void initialize() {
        CompletableFuture.runAsync(() -> {},
                CompletableFuture.delayedExecutor(1, TimeUnit.MILLISECONDS, Runnable::run)).join();
        LOG.info("JVM CompletableFuture delay scheduler initialized before plugin activation");
    }
}
