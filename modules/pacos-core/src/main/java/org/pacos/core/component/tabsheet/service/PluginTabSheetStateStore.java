package org.pacos.core.component.tabsheet.service;

import java.util.Objects;
import java.util.Optional;

import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateSnapshot;
import org.pacos.base.component.tab.TabSheetStateStore;

/** Binds the independent store to the plugin namespace supplied by runtime. */
public final class PluginTabSheetStateStore implements TabSheetStateStore {

    private final TabSheetStateStore delegate;
    private final String pluginId;

    public PluginTabSheetStateStore(TabSheetStateStore delegate, String pluginId) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.pluginId = Objects.requireNonNull(pluginId, "pluginId");
    }

    @Override
    public Optional<TabSheetStateSnapshot> load(TabSheetStateKey key) {
        return delegate.load(owned(key));
    }

    @Override
    public String save(TabSheetStateKey key, int schemaVersion, String json, String expectedRevision) {
        return delegate.save(owned(key), schemaVersion, json, expectedRevision);
    }

    @Override
    public void reset(TabSheetStateKey key, String expectedRevision) {
        delegate.reset(owned(key), expectedRevision);
    }

    private TabSheetStateKey owned(TabSheetStateKey key) {
        Objects.requireNonNull(key, "key");
        if (!pluginId.equals(key.pluginId())) {
            throw new IllegalArgumentException("Tab sheet key must belong to the owning plugin");
        }
        return key;
    }
}
