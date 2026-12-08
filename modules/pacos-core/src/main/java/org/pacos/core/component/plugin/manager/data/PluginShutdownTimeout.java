package org.pacos.core.component.plugin.manager.data;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;

/**
 * Owns one pending shutdown action for a runtime teardown cursor. The caller
 * serializes access with the artifact lifecycle lock. A timeout ends the wait,
 * not the action: only a completed future allows the caller to advance or retry.
 */
public final class PluginShutdownTimeout {

    private static final String TIMEOUT_PROPERTY = "pacos.plugin.shutdown-timeout-ms";
    private static final long DEFAULT_TIMEOUT_MILLIS = 30_000L;
    private static final int MAX_WORKERS = 8;
    private static final ExecutorService SHUTDOWN_WORKERS = new ThreadPoolExecutor(
            0, MAX_WORKERS, 60, TimeUnit.SECONDS, new SynchronousQueue<>(),
            Thread.ofPlatform().daemon().inheritInheritableThreadLocals(false)
                    .name("pacos-plugin-shutdown-", 0).factory());

    private final ExecutorService executor;
    private final LongSupplier timeout;
    private Future<?> pending;

    public PluginShutdownTimeout() {
        this(SHUTDOWN_WORKERS, PluginShutdownTimeout::timeoutMillis);
    }

    PluginShutdownTimeout(ExecutorService executor, LongSupplier timeout) {
        this.executor = executor;
        this.timeout = timeout;
    }

    /**
     * Starts the action only when no earlier attempt is pending. A retry of
     * the same phase consumes its late result, even if it already completed.
     * Failed completed actions can be submitted again on a subsequent call.
     * Neither timeout nor caller interruption cancels plugin-owned work.
     */
    public void run(String operation, Runnable action) {
        long waitMillis = timeout.getAsLong();
        if (pending == null) {
            pending = executor.submit(action);
        }
        try {
            pending.get(waitMillis, TimeUnit.MILLISECONDS);
            pending = null;
        } catch (TimeoutException failure) {
            throw new IllegalStateException("Timed out while waiting for " + operation, failure);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for " + operation, failure);
        } catch (ExecutionException failure) {
            pending = null;
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IllegalStateException("Shutdown operation failed: " + operation, cause);
        }
    }

    private static long timeoutMillis() {
        return parseTimeoutMillis(System.getProperty(TIMEOUT_PROPERTY));
    }

    static long parseTimeoutMillis(String configured) {
        if (configured == null) {
            return DEFAULT_TIMEOUT_MILLIS;
        }
        try {
            long value = Long.parseLong(configured);
            if (value <= 0) {
                throw new NumberFormatException("must be positive");
            }
            return value;
        } catch (NumberFormatException failure) {
            throw new IllegalStateException("Invalid " + TIMEOUT_PROPERTY + ": " + configured, failure);
        }
    }
}
