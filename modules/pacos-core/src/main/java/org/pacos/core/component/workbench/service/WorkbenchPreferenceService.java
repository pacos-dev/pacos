package org.pacos.core.component.workbench.service;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchStateSnapshot;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.component.workbench.WorkbenchViewStateSnapshot;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.workbench.domain.WorkbenchPreference;
import org.pacos.core.component.workbench.repository.WorkbenchPreferenceRepository;

/**
 * Persists only neutral layout data. Ownership comes from the current Vaadin session,
 * never from a caller-supplied user id. The user row serializes short writes, including
 * concurrent first inserts; revisions prevent stale windows overwriting newer layouts.
 */
@Service
public class WorkbenchPreferenceService implements WorkbenchStateStore {

    private static final Logger LOG = LoggerFactory.getLogger(WorkbenchPreferenceService.class);
    private static final int SCHEMA_VERSION = 1;

    private final WorkbenchPreferenceRepository repository;
    private final WorkbenchPreferenceAccess access;
    private final ObjectMapper mapper;
    private final WorkbenchViewPreferenceService viewPreferences;

    public WorkbenchPreferenceService(WorkbenchPreferenceRepository repository, WorkbenchPreferenceAccess access,
            WorkbenchViewPreferenceService viewPreferences,
            @Qualifier("pacosObjectMapper") ObjectMapper mapper) {
        this.repository = repository;
        this.access = access;
        this.mapper = mapper;
        this.viewPreferences = viewPreferences;
    }

    @Override
    @Transactional(value = "coreTransactionManager", readOnly = true)
    public Optional<WorkbenchStateSnapshot> load(WorkbenchKey key) {
        UserSession session = access.requireSession();
        WorkbenchPreferenceAccess.validateKey(key);
        if (session.getUser().isGuestSession()) {
            return Optional.empty();
        }
        return find(session.getUserId(), key).map(this::snapshot);
    }

    @Override
    @Transactional("coreTransactionManager")
    public String save(WorkbenchKey key, WorkbenchState state, String expectedRevision) {
        UserSession session = access.requireSession();
        WorkbenchPreferenceAccess.validateKey(key);
        Objects.requireNonNull(state, "state");
        if (session.getUser().isGuestSession()) {
            return UUID.randomUUID().toString();
        }
        String json = mapper.writeValueAsString(state);
        int userId = session.getUserId();
        access.lockOwner(userId);
        Optional<WorkbenchPreference> current = find(userId, key);
        WorkbenchPreferenceAccess.verifyRevision(current.map(WorkbenchPreference::getRevision).orElse(null), expectedRevision);
        WorkbenchPreference preference = current.orElseGet(() -> new WorkbenchPreference(userId, key));
        preference.replace(json, SCHEMA_VERSION);
        repository.saveAndFlush(preference);
        return preference.getRevision();
    }

    @Override
    @Transactional("coreTransactionManager")
    public void reset(WorkbenchKey key, String expectedRevision) {
        UserSession session = access.requireSession();
        WorkbenchPreferenceAccess.validateKey(key);
        if (session.getUser().isGuestSession()) {
            return;
        }
        int userId = session.getUserId();
        access.lockOwner(userId);
        Optional<WorkbenchPreference> current = find(userId, key);
        WorkbenchPreferenceAccess.verifyRevision(current.map(WorkbenchPreference::getRevision).orElse(null), expectedRevision);
        current.ifPresent(repository::delete);
        repository.flush();
    }

    @Override
    public Optional<WorkbenchViewStateSnapshot> loadView(WorkbenchViewStateKey key) {
        return viewPreferences.loadView(key);
    }

    @Override
    public String saveView(WorkbenchViewStateKey key, int version, String json, String expectedRevision) {
        return viewPreferences.saveView(key, version, json, expectedRevision);
    }

    @Override
    public void resetView(WorkbenchViewStateKey key, String expectedRevision) {
        viewPreferences.resetView(key, expectedRevision);
    }

    private Optional<WorkbenchPreference> find(int userId, WorkbenchKey key) {
        return repository.findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceId(userId,
                key.pluginId(), key.workbenchId(), key.workspaceId() == null ? "" : key.workspaceId());
    }

    private WorkbenchStateSnapshot snapshot(WorkbenchPreference preference) {
        WorkbenchState state = null;
        if (preference.getSchemaVersion() == SCHEMA_VERSION) {
            try {
                state = mapper.readValue(preference.getLayoutJson(), WorkbenchState.class);
            } catch (RuntimeException exception) {
                LOG.warn("Could not decode workbench preferences; using defaults", exception);
            }
        }
        return new WorkbenchStateSnapshot(preference.getRevision(), state);
    }

}
