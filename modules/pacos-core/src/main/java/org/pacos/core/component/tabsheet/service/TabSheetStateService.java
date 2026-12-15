package org.pacos.core.component.tabsheet.service;

import java.util.ConcurrentModificationException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.vaadin.flow.server.VaadinSession;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateSnapshot;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.tabsheet.domain.TabSheetPreference;
import org.pacos.core.component.tabsheet.repository.TabSheetPreferenceRepository;
import org.pacos.core.component.user.repository.UserRepository;

/** Persists neutral restoration metadata for the authenticated session owner. */
@Service
public class TabSheetStateService implements TabSheetStateStore {

    private final TabSheetPreferenceRepository repository;
    private final UserRepository users;
    private final ObjectMapper mapper;

    public TabSheetStateService(TabSheetPreferenceRepository repository, UserRepository users,
            @Qualifier("pacosObjectMapper") ObjectMapper mapper) {
        this.repository = repository;
        this.users = users;
        this.mapper = mapper;
    }

    @Override
    @Transactional(value = "coreTransactionManager", readOnly = true)
    public Optional<TabSheetStateSnapshot> load(TabSheetStateKey key) {
        UserSession session = requireSession();
        Objects.requireNonNull(key, "key");
        if (session.getUser().isGuestSession()) {
            return Optional.empty();
        }
        return find(session.getUserId(), key).map(TabSheetPreference::snapshot);
    }

    @Override
    @Transactional("coreTransactionManager")
    public String save(TabSheetStateKey key, int schemaVersion, String json, String expectedRevision) {
        UserSession session = requireSession();
        Objects.requireNonNull(key, "key");
        TabSheetPayloadValidator.validate(schemaVersion, json, mapper);
        if (session.getUser().isGuestSession()) {
            return UUID.randomUUID().toString();
        }
        int userId = session.getUserId();
        Optional<TabSheetPreference> current = lockAndFind(userId, key, expectedRevision);
        TabSheetPreference preference = current.orElseGet(() -> new TabSheetPreference(userId, key));
        preference.replace(schemaVersion, json);
        repository.saveAndFlush(preference);
        return preference.getRevision();
    }

    @Override
    @Transactional("coreTransactionManager")
    public void reset(TabSheetStateKey key, String expectedRevision) {
        UserSession session = requireSession();
        Objects.requireNonNull(key, "key");
        if (session.getUser().isGuestSession()) {
            return;
        }
        lockAndFind(session.getUserId(), key, expectedRevision).ifPresent(repository::delete);
        repository.flush();
    }

    private Optional<TabSheetPreference> lockAndFind(int userId, TabSheetStateKey key, String expectedRevision) {
        if (users.findForTabSheetUpdate(userId).isEmpty()) {
            throw new IllegalStateException("Tab sheet state owner does not exist");
        }
        Optional<TabSheetPreference> current = find(userId, key);
        if (!Objects.equals(current.map(TabSheetPreference::getRevision).orElse(null), expectedRevision)) {
            throw new ConcurrentModificationException("Tab sheet state changed in another window");
        }
        return current;
    }

    private Optional<TabSheetPreference> find(int userId, TabSheetStateKey key) {
        return repository.findByUserIdAndPluginIdAndTabSheetIdAndStateScope(userId,
                key.pluginId(), key.tabSheetId(), key.scope() == null ? "" : key.scope());
    }

    private static UserSession requireSession() {
        UserSession session = VaadinSession.getCurrent() == null ? null : UserSession.getCurrent();
        if (session == null || session.getUser() == null) {
            throw new IllegalStateException("A user session is required for tab sheet state");
        }
        return session;
    }
}
