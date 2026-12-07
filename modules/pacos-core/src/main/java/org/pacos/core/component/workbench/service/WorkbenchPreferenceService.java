package org.pacos.core.component.workbench.service;

import java.util.ConcurrentModificationException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.vaadin.flow.server.VaadinSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchStateSnapshot;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.component.workbench.WorkbenchViewStateSnapshot;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.ObjectMapperUtils;
import org.pacos.core.component.user.repository.UserRepository;
import org.pacos.core.component.workbench.domain.WorkbenchPreference;
import org.pacos.core.component.workbench.domain.WorkbenchViewPreference;
import org.pacos.core.component.workbench.repository.WorkbenchPreferenceRepository;
import org.pacos.core.component.workbench.repository.WorkbenchViewPreferenceRepository;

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
    private final UserRepository users;
    private final WorkbenchViewPreferenceRepository viewRepository;

    public WorkbenchPreferenceService(WorkbenchPreferenceRepository repository, UserRepository users,
            WorkbenchViewPreferenceRepository viewRepository) {
        this.repository = repository;
        this.users = users;
        this.viewRepository = viewRepository;
    }

    @Override
    @Transactional(value = "coreTransactionManager", readOnly = true)
    public Optional<WorkbenchStateSnapshot> load(WorkbenchKey key) {
        UserSession session = requireSession();
        validateKey(key);
        if (session.getUser().isGuestSession()) {
            return Optional.empty();
        }
        return find(session.getUserId(), key).map(this::snapshot);
    }

    @Override
    @Transactional("coreTransactionManager")
    public String save(WorkbenchKey key, WorkbenchState state, String expectedRevision) {
        UserSession session = requireSession();
        validateKey(key);
        Objects.requireNonNull(state, "state");
        if (session.getUser().isGuestSession()) {
            return UUID.randomUUID().toString();
        }
        String json = ObjectMapperUtils.getMapper().writeValueAsString(state);
        int userId = session.getUserId();
        lockOwner(userId);
        Optional<WorkbenchPreference> current = find(userId, key);
        verifyRevision(current, expectedRevision);
        WorkbenchPreference preference = current.orElseGet(() -> new WorkbenchPreference(userId, key));
        preference.replace(json, SCHEMA_VERSION);
        repository.saveAndFlush(preference);
        return preference.getRevision();
    }

    @Override
    @Transactional("coreTransactionManager")
    public void reset(WorkbenchKey key, String expectedRevision) {
        UserSession session = requireSession();
        validateKey(key);
        if (session.getUser().isGuestSession()) {
            return;
        }
        int userId = session.getUserId();
        lockOwner(userId);
        Optional<WorkbenchPreference> current = find(userId, key);
        verifyRevision(current, expectedRevision);
        current.ifPresent(repository::delete);
        repository.flush();
    }

    @Override
    @Transactional(value = "coreTransactionManager", readOnly = true)
    public Optional<WorkbenchViewStateSnapshot> loadView(WorkbenchViewStateKey key) {
        UserSession session = requireSession();
        validateViewKey(key);
        if (session.getUser().isGuestSession()) {
            return Optional.empty();
        }
        return findView(session.getUserId(), key).map(WorkbenchViewPreference::snapshot);
    }

    @Override
    @Transactional("coreTransactionManager")
    public String saveView(WorkbenchViewStateKey key, int version, String json, String expectedRevision) {
        UserSession session = requireSession();
        validateViewKey(key);
        Objects.requireNonNull(json, "json");
        if (version < 1) {
            throw new IllegalArgumentException("View state version must be positive");
        }
        if (session.getUser().isGuestSession()) {
            return UUID.randomUUID().toString();
        }
        int userId = session.getUserId();
        lockOwner(userId);
        Optional<WorkbenchViewPreference> current = findView(userId, key);
        String actualRevision = current.map(WorkbenchViewPreference::getRevision).orElse(null);
        if (!Objects.equals(actualRevision, expectedRevision)) {
            throw new ConcurrentModificationException("View preferences changed in another window");
        }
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

    private static void validateViewKey(WorkbenchViewStateKey key) {
        Objects.requireNonNull(key, "key");
        validateKey(key.workbench());
        if (key.viewId().length() > 255 || (key.scope() != null && key.scope().length() > 255)) {
            throw new IllegalArgumentException("View identifiers must not exceed 255 characters");
        }
    }

    private Optional<WorkbenchPreference> find(int userId, WorkbenchKey key) {
        return repository.findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceId(userId,
                key.pluginId(), key.workbenchId(), key.workspaceId() == null ? "" : key.workspaceId());
    }

    private WorkbenchStateSnapshot snapshot(WorkbenchPreference preference) {
        WorkbenchState state = null;
        if (preference.getSchemaVersion() == SCHEMA_VERSION) {
            try {
                state = ObjectMapperUtils.getMapper().readValue(preference.getLayoutJson(), WorkbenchState.class);
            } catch (RuntimeException exception) {
                LOG.warn("Could not decode workbench preferences; using defaults", exception);
            }
        }
        return new WorkbenchStateSnapshot(preference.getRevision(), state);
    }

    private void lockOwner(int userId) {
        if (users.findForWorkbenchUpdate(userId).isEmpty()) {
            throw new IllegalStateException("Workbench preference owner does not exist");
        }
    }

    private static void verifyRevision(Optional<WorkbenchPreference> current, String expectedRevision) {
        String actualRevision = current.map(WorkbenchPreference::getRevision).orElse(null);
        if (!Objects.equals(actualRevision, expectedRevision)) {
            throw new ConcurrentModificationException("Workbench preferences changed in another window");
        }
    }

    private static UserSession requireSession() {
        UserSession session = VaadinSession.getCurrent() == null ? null : UserSession.getCurrent();
        if (session == null || session.getUser() == null) {
            throw new IllegalStateException("A user session is required for workbench preferences");
        }
        return session;
    }

    private static void validateKey(WorkbenchKey key) {
        Objects.requireNonNull(key, "key");
        if (key.pluginId().length() > 255 || key.workbenchId().length() > 255
                || (key.workspaceId() != null && key.workspaceId().length() > 255)) {
            throw new IllegalArgumentException("Workbench identifiers must not exceed 255 characters");
        }
    }
}
