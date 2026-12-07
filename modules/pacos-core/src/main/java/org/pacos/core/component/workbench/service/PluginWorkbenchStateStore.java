package org.pacos.core.component.workbench.service;

import java.util.Objects;
import java.util.Optional;

import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchStateSnapshot;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.component.workbench.WorkbenchViewStateSnapshot;

/**
 * Plugin-context facade that prevents accidental access to another plugin's preferences.
 * The runtime supplies the plugin identifier; the backing service resolves the user.
 */
public final class PluginWorkbenchStateStore implements WorkbenchStateStore {

    private final WorkbenchStateStore delegate;
    private final String pluginId;

    public PluginWorkbenchStateStore(WorkbenchStateStore delegate, String pluginId) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.pluginId = Objects.requireNonNull(pluginId, "pluginId");
    }

    @Override
    public Optional<WorkbenchStateSnapshot> load(WorkbenchKey key) {
        return delegate.load(owned(key));
    }

    @Override
    public String save(WorkbenchKey key, WorkbenchState state, String expectedRevision) {
        return delegate.save(owned(key), state, expectedRevision);
    }

    @Override
    public void reset(WorkbenchKey key, String expectedRevision) {
        delegate.reset(owned(key), expectedRevision);
    }

    @Override
    public Optional<WorkbenchViewStateSnapshot> loadView(WorkbenchViewStateKey key) {
        owned(key.workbench());
        return delegate.loadView(key);
    }

    @Override
    public String saveView(WorkbenchViewStateKey key, int version, String json, String expectedRevision) {
        owned(key.workbench());
        return delegate.saveView(key, version, json, expectedRevision);
    }

    @Override
    public void resetView(WorkbenchViewStateKey key, String expectedRevision) {
        owned(key.workbench());
        delegate.resetView(key, expectedRevision);
    }

    private WorkbenchKey owned(WorkbenchKey key) {
        Objects.requireNonNull(key, "key");
        if (!pluginId.equals(key.pluginId())) {
            throw new IllegalArgumentException("Workbench key must belong to the owning plugin");
        }
        return key;
    }
}
