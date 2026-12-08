package org.pacos.core.component.plugin.manager.data;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs plugin-owned shutdown barriers with a bounded wait. The worker is
 * daemon-only so a plugin that ignores interruption cannot keep the JVM alive.
 */
public final class PluginShutdownTimeout {

    private static final String TIMEOUT_PROPERTY = "pacos.plugin.shutdown-timeout-ms";
    private static final long DEFAULT_TIMEOUT_MILLIS = 30_000L;
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(
            Thread.ofPlatform().daemon().name("pacos-plugin-shutdown-", 0).factory());

    private PluginShutdownTimeout() {
    }

    public static void run(String operation, Runnable action) {
        Future<?> future = EXECUTOR.submit(action);
        try {
            future.get(timeoutMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException failure) {
            future.cancel(true);
            throw new IllegalStateException("Timed out while waiting for " + operation, failure);
        } catch (InterruptedException failure) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for " + operation, failure);
        } catch (ExecutionException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Shutdown operation failed: " + operation, cause);
        }
    }

    private static long timeoutMillis() {
        String configured = System.getProperty(TIMEOUT_PROPERTY);
        if (configured == null) {
            return DEFAULT_TIMEOUT_MILLIS;
        }
        try {
            long timeout = Long.parseLong(configured);
            if (timeout <= 0) {
                throw new NumberFormatException("must be positive");
            }
            return timeout;
        } catch (NumberFormatException failure) {
            throw new IllegalStateException("Invalid " + TIMEOUT_PROPERTY + ": " + configured, failure);
        }
    }
}
