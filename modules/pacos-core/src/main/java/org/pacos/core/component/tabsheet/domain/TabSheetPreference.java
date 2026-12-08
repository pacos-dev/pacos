package org.pacos.core.component.tabsheet.domain;

import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateSnapshot;

@Entity
@Table(name = "PACOS_TAB_SHEET_STATE", uniqueConstraints = @UniqueConstraint(
        name = "UK_TAB_SHEET_STATE", columnNames = {"user_id", "plugin_id", "tab_sheet_id", "state_scope"}))
public class TabSheetPreference {

    @Id
    @Column(name = "id", length = 36)
    private String id;

    @Column(name = "user_id", nullable = false)
    private int userId;

    @Column(name = "plugin_id", nullable = false, length = 255)
    private String pluginId;

    @Column(name = "tab_sheet_id", nullable = false, length = 255)
    private String tabSheetId;

    @Column(name = "state_scope", nullable = false, length = 255)
    private String stateScope;

    @Column(name = "revision", nullable = false, length = 36)
    private String revision;

    @Column(name = "schema_version", nullable = false)
    private int schemaVersion;

    @Lob
    @Column(name = "state_json", nullable = false)
    private String json;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected TabSheetPreference() {
    }

    public TabSheetPreference(int userId, TabSheetStateKey key) {
        id = UUID.randomUUID().toString();
        this.userId = userId;
        pluginId = key.pluginId();
        tabSheetId = key.tabSheetId();
        stateScope = key.scope() == null ? "" : key.scope();
    }

    public void replace(int version, String payload) {
        schemaVersion = version;
        json = payload;
        revision = UUID.randomUUID().toString();
        updatedAt = LocalDateTime.now();
    }

    public TabSheetStateSnapshot snapshot() {
        return new TabSheetStateSnapshot(revision, schemaVersion, json);
    }

    public String getRevision() {
        return revision;
    }
}
