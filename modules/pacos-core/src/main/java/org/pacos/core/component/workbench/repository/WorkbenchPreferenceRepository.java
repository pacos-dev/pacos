package org.pacos.core.component.workbench.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import org.pacos.core.component.workbench.domain.WorkbenchPreference;

/** Repository for user-owned workbench preference rows. */
public interface WorkbenchPreferenceRepository extends JpaRepository<WorkbenchPreference, String> {

    Optional<WorkbenchPreference> findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceId(
            int userId, String pluginId, String workbenchId, String workspaceId);
}
