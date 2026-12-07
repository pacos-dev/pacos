package org.pacos.core.component.workbench.domain;

import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.pacos.base.component.workbench.WorkbenchKey;

/** One user's layout preferences, isolated by plugin, workbench and workspace. */
@Entity
@Table(name = "PACOS_WORKBENCH_PREFERENCE", uniqueConstraints = @UniqueConstraint(
        name = "UK_WORKBENCH_PREFERENCE", columnNames = {"user_id", "plugin_id", "workbench_id", "workspace_id"}))
public class WorkbenchPreference {

    @Id
    @Column(name = "id", length = 36)
    private String id;

    @Column(name = "user_id", nullable = false)
    private int userId;

    @Column(name = "plugin_id", nullable = false, length = 255)
    private String pluginId;

    @Column(name = "workbench_id", nullable = false, length = 255)
    private String workbenchId;

    @Column(name = "workspace_id", nullable = false, length = 255)
    private String workspaceId;

    @Column(name = "revision", nullable = false, length = 36)
    private String revision;

    @Column(name = "schema_version", nullable = false)
    private int schemaVersion;

    @Lob
    @Column(name = "layout_json", nullable = false)
    private String layoutJson;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected WorkbenchPreference() {
    }

    public WorkbenchPreference(int userId, WorkbenchKey key) {
        this.id = UUID.randomUUID().toString();
        this.userId = userId;
        this.pluginId = key.pluginId();
        this.workbenchId = key.workbenchId();
        this.workspaceId = key.workspaceId() == null ? "" : key.workspaceId();
    }

    public void replace(String json, int version) {
        layoutJson = json;
        schemaVersion = version;
        revision = UUID.randomUUID().toString();
        updatedAt = LocalDateTime.now();
    }

    public String getRevision() {
        return revision;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public String getLayoutJson() {
        return layoutJson;
    }
}
