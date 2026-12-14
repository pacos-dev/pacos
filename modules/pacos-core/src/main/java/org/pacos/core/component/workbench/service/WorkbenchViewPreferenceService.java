package org.pacos.core.component.workbench.service;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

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
    private final ObjectMapper mapper;

    WorkbenchViewPreferenceService(WorkbenchViewPreferenceRepository viewRepository,
            WorkbenchPreferenceAccess access, @Qualifier("pacosObjectMapper") ObjectMapper mapper) {
        this.viewRepository = viewRepository;
        this.access = access;
        this.mapper = mapper;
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
        validatePayload(json);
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

    @Transactional("coreTransactionManager")
    public void resetView(WorkbenchViewStateKey key, String expectedRevision) {
        UserSession session = access.requireSession();
        WorkbenchPreferenceAccess.validateViewKey(key);
        if (session.getUser().isGuestSession()) {
            return;
        }
        int userId = session.getUserId();
        access.lockOwner(userId);
        Optional<WorkbenchViewPreference> current = findView(userId, key);
        WorkbenchPreferenceAccess.verifyRevision(
                current.map(WorkbenchViewPreference::getRevision).orElse(null), expectedRevision);
        current.ifPresent(viewRepository::delete);
        viewRepository.flush();
    }

    /**
     * Preferences are presentation data, not a document store. The generous limit
     * bounds accidental large captures and parsing cost before a transaction writes.
     */
    private void validatePayload(String json) {
        if (json.length() > 262_144) {
            throw new IllegalArgumentException("View preferences must not exceed 256 Ki characters");
        }
        try {
            var value = mapper.readTree(json);
            if (value == null || value.isMissingNode() || value.isNull()) {
                throw new IllegalArgumentException("View preferences must contain a JSON value");
            }
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Invalid view preference JSON", exception);
        }
    }

    private Optional<WorkbenchViewPreference> findView(int userId, WorkbenchViewStateKey key) {
        WorkbenchKey workbench = key.workbench();
        return viewRepository.findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceIdAndViewIdAndViewScope(
                userId, workbench.pluginId(), workbench.workbenchId(),
                workbench.workspaceId() == null ? "" : workbench.workspaceId(),
                key.viewId(), key.scope() == null ? "" : key.scope());
    }

}
