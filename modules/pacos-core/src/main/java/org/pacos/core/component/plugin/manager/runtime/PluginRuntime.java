package org.pacos.core.component.plugin.manager.runtime;

/**
 * Internal lifecycle boundary for one plugin activation. A failed operation
 * retains ownership so the lifecycle coordinator can retry.
 */
public interface PluginRuntime {

    void prepareForShutdown();

    void close();
}
