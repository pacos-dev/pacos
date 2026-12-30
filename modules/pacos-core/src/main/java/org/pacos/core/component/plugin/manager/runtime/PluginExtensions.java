package org.pacos.core.component.plugin.manager.runtime;

import com.vaadin.flow.server.RequestHandler;
import java.util.Set;

import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.statusbar.StatusBarExtension;
import org.pacos.base.window.config.WindowConfig;
import org.vaadin.addons.variablefield.provider.VariableProvider;

/**
 * Snapshot of explicitly exported, shared extension types for one activation.
 * The registry must release this snapshot during unload.
 */
public record PluginExtensions(Set<WindowConfig> windows,
                               Set<SettingTab> settings,
                               Set<VariableProvider> variables,
                               Set<RequestHandler> requestHandlers,
                               Set<StatusBarExtension> statusBarExtensions) {

    /** Compatibility constructor for runtimes without status bar extensions. */
    public PluginExtensions(Set<WindowConfig> windows, Set<SettingTab> settings,
                            Set<VariableProvider> variables, Set<RequestHandler> requestHandlers) {
        this(windows, settings, variables, requestHandlers, Set.of());
    }

    public PluginExtensions {
        windows = Set.copyOf(windows);
        settings = Set.copyOf(settings);
        variables = Set.copyOf(variables);
        requestHandlers = Set.copyOf(requestHandlers);
        statusBarExtensions = Set.copyOf(statusBarExtensions);
    }
}
