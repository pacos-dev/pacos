package org.pacos.core.component.plugin.manager.runtime;

/** An owned runtime whose initialization has not yet been attempted. */
public interface InitializablePluginRuntime extends PluginRuntime {

    void initialize() throws Exception;
}
