package org.pacos.base.listener;

/**
 * Optional plugin-owned resource shutdown SPI. Register a singleton bean in the
 * plugin context to participate in the platform's explicit pre-unload barrier.
 * Unlike a destruction callback, a failure here vetoes platform stop, uninstall
 * and replacement before the context or archive is irreversibly removed.
 */
@FunctionalInterface
public interface PluginShutdownPreparation {

    /**
     * Close admission of new resource operations, drain admitted work and verify
     * that owned resources have stopped. Runs on a shutdown worker, outside UI
     * session locks. The lifecycle coordinator waits for its result; a timeout
     * does not cancel the action or permit an overlapping retry. Implementations must be idempotent and
     * retryable, including after partial success. On failure throw an exception;
     * the platform retains the context for a later stop attempt, not a restart.
     * Do not assume that another preparation succeeded or runs in a fixed order.
     * Keep ordinary context destruction as a fallback for non-platform closure.
     */
    void prepareForShutdown();
}
