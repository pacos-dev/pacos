package org.pacos.core.component.workbench.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import org.pacos.core.component.workbench.domain.WorkbenchViewPreference;

/** Repository for independently revisioned view preferences. */
public interface WorkbenchViewPreferenceRepository extends JpaRepository<WorkbenchViewPreference, String> {

    Optional<WorkbenchViewPreference> findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceIdAndViewIdAndViewScope(
            int userId, String pluginId, String workbenchId, String workspaceId, String viewId, String viewScope);
}
