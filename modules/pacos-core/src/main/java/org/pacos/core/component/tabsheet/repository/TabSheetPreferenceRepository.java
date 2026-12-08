package org.pacos.core.component.tabsheet.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import org.pacos.core.component.tabsheet.domain.TabSheetPreference;

public interface TabSheetPreferenceRepository extends JpaRepository<TabSheetPreference, String> {

    Optional<TabSheetPreference> findByUserIdAndPluginIdAndTabSheetIdAndStateScope(
            int userId, String pluginId, String tabSheetId, String stateScope);
}
