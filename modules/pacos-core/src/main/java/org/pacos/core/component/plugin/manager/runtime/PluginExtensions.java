package org.pacos.core.component.plugin.manager.runtime;

import java.util.Set;

import com.vaadin.flow.server.RequestHandler;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.window.config.WindowConfig;
import org.vaadin.addons.variablefield.provider.VariableProvider;

/**
 * Snapshot of explicitly exported, shared extension types for one activation.
 * The registry must release this snapshot during unload.
 */
public record PluginExtensions(Set<WindowConfig> windows,
                               Set<SettingTab> settings,
                               Set<VariableProvider> variables,
                               Set<RequestHandler> requestHandlers) {

    public PluginExtensions {
        windows = Set.copyOf(windows);
        settings = Set.copyOf(settings);
        variables = Set.copyOf(variables);
        requestHandlers = Set.copyOf(requestHandlers);
    }
}
