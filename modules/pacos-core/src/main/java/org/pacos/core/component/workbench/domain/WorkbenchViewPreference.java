package org.pacos.core.component.workbench.domain;

import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.component.workbench.WorkbenchViewStateSnapshot;

/** Separately revisioned presentation preferences for one optional stateful view. */
@Entity
@Table(name = "PACOS_WORKBENCH_VIEW_PREF", uniqueConstraints = @UniqueConstraint(
        name = "UK_WORKBENCH_VIEW_PREF", columnNames = {"user_id", "plugin_id", "workbench_id",
                "workspace_id", "view_id", "view_scope"}))
public class WorkbenchViewPreference {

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

    @Column(name = "view_id", nullable = false, length = 255)
    private String viewId;

    @Column(name = "view_scope", nullable = false, length = 255)
    private String viewScope;

    @Column(name = "revision", nullable = false, length = 36)
    private String revision;

    @Column(name = "schema_version", nullable = false)
    private int version;

    @Lob
    @Column(name = "state_json", nullable = false)
    private String json;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected WorkbenchViewPreference() {
    }

    public WorkbenchViewPreference(int userId, WorkbenchViewStateKey key) {
        id = UUID.randomUUID().toString();
        this.userId = userId;
        pluginId = key.workbench().pluginId();
        workbenchId = key.workbench().workbenchId();
        workspaceId = key.workbench().workspaceId() == null ? "" : key.workbench().workspaceId();
        viewId = key.viewId();
        viewScope = key.scope() == null ? "" : key.scope();
    }

    /** Replaces the payload and issues a new optimistic revision. */
    public void replace(int version, String json) {
        this.version = version;
        this.json = json;
        revision = UUID.randomUUID().toString();
        updatedAt = LocalDateTime.now();
    }

    public WorkbenchViewStateSnapshot snapshot() {
        return new WorkbenchViewStateSnapshot(revision, version, json);
    }

    public String getRevision() {
        return revision;
    }
}
