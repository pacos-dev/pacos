package org.pacos.core.component.tabsheet.service;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.UUID;

import com.vaadin.flow.internal.CurrentInstance;
import com.vaadin.flow.server.VaadinSession;
import org.config.IntegrationTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.tabsheet.repository.TabSheetPreferenceRepository;
import org.pacos.core.component.user.domain.User;
import org.pacos.core.component.user.repository.UserRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Transactional(value = "coreTransactionManager", propagation = Propagation.NOT_SUPPORTED)
class TabSheetStateServiceIntegrationTest extends IntegrationTestContext {

    private static final String OPEN = """
            {"tabs":[{"tabId":"one","data":"/logs"},{"tabId":"two","data":"/logs"}],"selectedTabId":"two"}
            """;
    private static final String EMPTY = """
            {"tabs":[],"selectedTabId":null}
            """;
    private static final TabSheetStateKey KEY = new TabSheetStateKey("explorer", "files");

    @Autowired
    private TabSheetStateStore store;
    @Autowired
    private UserRepository users;
    @Autowired
    private TabSheetPreferenceRepository preferences;
    private final List<Integer> createdUsers = new ArrayList<>();
    private VaadinSession vaadin;
    private UserDTO first;
    private UserDTO second;

    @BeforeEach
    void prepare() {
        CurrentInstance.clearAll();
        first = createUser("tabsheet-first");
        second = createUser("tabsheet-second");
        switchUser(first);
    }

    @AfterEach
    void release() {
        CurrentInstance.clearAll();
        for (int userId : createdUsers) {
            for (TabSheetStateKey key : List.of(KEY, new TabSheetStateKey("explorer", "files", "other"),
                    new TabSheetStateKey("glogg", "files"))) {
                preferences.findByUserIdAndPluginIdAndTabSheetIdAndStateScope(userId, key.pluginId(),
                        key.tabSheetId(), key.scope() == null ? "" : key.scope()).ifPresent(preferences::delete);
            }
            users.deleteById(userId);
        }
    }

    @Test
    void whenSaveAndLoadInNewSessionThenPreserveOrderedSnapshot() {
        String revision = store.save(KEY, 1, OPEN, null);
        switchUser(first);
        var snapshot = store.load(KEY).orElseThrow();

        assertEquals(OPEN, snapshot.json());
        assertEquals(1, snapshot.schemaVersion());
        assertEquals(revision, snapshot.revision());
    }

    @Test
    void whenSaveEmptyStateThenDistinguishItFromAbsentState() {
        assertTrue(store.load(KEY).isEmpty());
        String revision = store.save(KEY, 1, OPEN, null);
        String changed = store.save(KEY, 1, EMPTY, revision);

        assertNotEquals(revision, changed);
        assertEquals(EMPTY, store.load(KEY).orElseThrow().json());
    }

    @Test
    void whenUserAndNamespaceDifferThenIsolateState() {
        var other = new TabSheetStateKey("explorer", "files", "other");
        var plugin = new TabSheetStateKey("glogg", "files");
        store.save(KEY, 1, OPEN, null);
        store.save(other, 1, EMPTY, null);
        store.save(plugin, 1, EMPTY, null);
        switchUser(second);

        assertTrue(store.load(KEY).isEmpty());
        store.save(KEY, 1, EMPTY, null);
        switchUser(first);

        assertEquals(OPEN, store.load(KEY).orElseThrow().json());
        assertEquals(EMPTY, store.load(other).orElseThrow().json());
        assertEquals(EMPTY, store.load(plugin).orElseThrow().json());
    }

    @Test
    void whenSaveWithStaleRevisionThenRejectOverwrite() {
        String revision = store.save(KEY, 1, OPEN, null);
        store.save(KEY, 1, EMPTY, revision);

        assertThrows(ConcurrentModificationException.class, () -> store.save(KEY, 1, OPEN, revision));
        assertEquals(EMPTY, store.load(KEY).orElseThrow().json());
    }

    @Test
    void whenSecondInitialInsertThenRejectOverwrite() {
        store.save(KEY, 1, OPEN, null);

        assertThrows(ConcurrentModificationException.class, () -> store.save(KEY, 1, EMPTY, null));
    }

    @Test
    void whenResetWithCurrentRevisionThenRemoveState() {
        String revision = store.save(KEY, 1, OPEN, null);
        store.reset(KEY, revision);

        assertTrue(store.load(KEY).isEmpty());
    }

    @Test
    void whenSaveAccessOrderThenPreserveItInStoredSnapshot() {
        String json = """
                {"tabs":[{"tabId":"one","data":"a"},{"tabId":"two","data":"b"}],
                "selectedTabId":"one","accessOrder":["two","one"]}
                """;

        store.save(KEY, 1, json, null);

        assertEquals(json, store.load(KEY).orElseThrow().json());
    }

    @Test
    void whenSaveInvalidAccessOrderThenRejectWithoutPersisting() {
        String json = """
                {"tabs":[{"tabId":"one","data":"a"},{"tabId":"two","data":"b"}],
                "selectedTabId":"one","accessOrder":["one","one"]}
                """;

        assertThrows(IllegalArgumentException.class, () -> store.save(KEY, 1, json, null));
        assertTrue(store.load(KEY).isEmpty());
    }

    @Test
    void whenSaveInvalidEnvelopeThenReject() {
        assertThrows(IllegalArgumentException.class, () -> store.save(KEY, 1, "{}", null));
        assertTrue(store.load(KEY).isEmpty());
    }

    @Test
    void whenResetWithStaleRevisionThenPreserveNewerSnapshot() {
        String revision = store.save(KEY, 1, OPEN, null);
        store.save(KEY, 1, EMPTY, revision);

        assertThrows(ConcurrentModificationException.class, () -> store.reset(KEY, revision));
        assertEquals(EMPTY, store.load(KEY).orElseThrow().json());
    }

    @Test
    void whenGuestSavesThenDoNotPersist() {
        switchUser(new UserDTO("guest"));
        String revision = store.save(KEY, 1, OPEN, null);
        assertTrue(preferences.findByUserIdAndPluginIdAndTabSheetIdAndStateScope(
                UserDTO.GUEST_ID, KEY.pluginId(), KEY.tabSheetId(), "").isEmpty());
        assertTrue(store.load(KEY).isEmpty());

        store.reset(KEY, revision);

        assertTrue(preferences.findByUserIdAndPluginIdAndTabSheetIdAndStateScope(
                UserDTO.GUEST_ID, KEY.pluginId(), KEY.tabSheetId(), "").isEmpty());
    }

    @Test
    void whenNoSessionThenRejectAccess() {
        CurrentInstance.clearAll();

        assertThrows(IllegalStateException.class, () -> store.load(KEY));
    }

    @Test
    void whenPluginAccessesForeignNamespaceThenReject() {
        var scoped = new PluginTabSheetStateStore(store, "glogg");

        assertThrows(IllegalArgumentException.class, () -> scoped.load(KEY));
        assertThrows(IllegalArgumentException.class, () -> scoped.save(KEY, 1, OPEN, null));
        assertThrows(IllegalArgumentException.class, () -> scoped.reset(KEY, null));
    }

    private UserDTO createUser(String login) {
        User user = new User();
        user.setLogin(login + "-" + UUID.randomUUID());
        user.setPasswordHash("test");
        user = users.saveAndFlush(user);
        createdUsers.add(user.getId());
        if (user.getId() == UserDTO.GUEST_ID || user.getId() == UserDTO.ADMIN_ID) {
            return createUser(login + "-authenticated");
        }
        return new UserDTO(user.getId(), user.getLogin(), null);
    }

    private void switchUser(UserDTO user) {
        vaadin = mock(VaadinSession.class);
        when(vaadin.getAttribute(UserSession.class)).thenReturn(new UserSession(user));
        CurrentInstance.set(VaadinSession.class, vaadin);
    }
}
