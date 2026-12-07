package org.pacos.core.component.workbench.service;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.component.workbench.WorkbenchViewStateSnapshot;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.workbench.domain.WorkbenchViewPreference;
import org.pacos.core.component.workbench.repository.WorkbenchViewPreferenceRepository;

/** Stores opaque plugin presentation preferences without resolving plugin types in core. */
@Service
class WorkbenchViewPreferenceService {

    private final WorkbenchViewPreferenceRepository viewRepository;
    private final WorkbenchPreferenceAccess access;

    WorkbenchViewPreferenceService(WorkbenchViewPreferenceRepository viewRepository,
            WorkbenchPreferenceAccess access) {
        this.viewRepository = viewRepository;
        this.access = access;
    }

    @Transactional(value = "coreTransactionManager", readOnly = true)
    public Optional<WorkbenchViewStateSnapshot> loadView(WorkbenchViewStateKey key) {
        UserSession session = access.requireSession();
        WorkbenchPreferenceAccess.validateViewKey(key);
        if (session.getUser().isGuestSession()) {
            return Optional.empty();
        }
        return findView(session.getUserId(), key).map(WorkbenchViewPreference::snapshot);
    }

    @Transactional("coreTransactionManager")
    public String saveView(WorkbenchViewStateKey key, int version, String json, String expectedRevision) {
        UserSession session = access.requireSession();
        WorkbenchPreferenceAccess.validateViewKey(key);
        Objects.requireNonNull(json, "json");
        if (version < 1) {
            throw new IllegalArgumentException("View state version must be positive");
        }
        if (session.getUser().isGuestSession()) {
            return UUID.randomUUID().toString();
        }
        int userId = session.getUserId();
        access.lockOwner(userId);
        Optional<WorkbenchViewPreference> current = findView(userId, key);
        String actualRevision = current.map(WorkbenchViewPreference::getRevision).orElse(null);
        WorkbenchPreferenceAccess.verifyRevision(actualRevision, expectedRevision);
        WorkbenchViewPreference preference = current.orElseGet(() -> new WorkbenchViewPreference(userId, key));
        preference.replace(version, json);
        viewRepository.saveAndFlush(preference);
        return preference.getRevision();
    }

    private Optional<WorkbenchViewPreference> findView(int userId, WorkbenchViewStateKey key) {
        WorkbenchKey workbench = key.workbench();
        return viewRepository.findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceIdAndViewIdAndViewScope(
                userId, workbench.pluginId(), workbench.workbenchId(),
                workbench.workspaceId() == null ? "" : workbench.workspaceId(),
                key.viewId(), key.scope() == null ? "" : key.scope());
    }

}
