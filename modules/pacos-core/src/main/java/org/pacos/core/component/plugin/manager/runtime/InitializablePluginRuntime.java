package org.pacos.core.component.plugin.manager.runtime;

/** An owned runtime whose initialization has not yet been attempted. */
public interface InitializablePluginRuntime extends PluginRuntime {

    // Plugin initialization may propagate checked exceptions from the private runtime.
    @SuppressWarnings("java:S112")
    void initialize() throws Exception;
}
