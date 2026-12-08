package org.pacos.core.component.workbench.service;

import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.vaadin.flow.server.VaadinSession;
import org.config.IntegrationTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchSplitter;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.component.workbench.WorkbenchTopology;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;
import org.pacos.base.component.workbench.WorkbenchViewStateKey;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.user.domain.User;
import org.pacos.core.component.user.repository.UserRepository;
import org.pacos.core.component.workbench.domain.WorkbenchPreference;
import org.pacos.core.component.workbench.repository.WorkbenchPreferenceRepository;
import org.pacos.core.component.workbench.repository.WorkbenchViewPreferenceRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class WorkbenchPreferenceServiceIntegrationTest extends IntegrationTestContext {

    @Autowired
    private WorkbenchStateStore store;
    @Autowired
    private WorkbenchPreferenceRepository repository;
    @Autowired
    private WorkbenchViewPreferenceRepository viewRepository;
    @Autowired
    private UserRepository users;

    private final WorkbenchKey key = new WorkbenchKey("database", "main");
    private final WorkbenchState original = WorkbenchState.defaults(new WorkbenchDefinition(key,
            WorkbenchTopology.STANDARD, List.of(new WorkbenchViewDefinition("editor",
                    WorkbenchPosition.RIGHT_TOP, Set.of(WorkbenchPosition.RIGHT_TOP), true))));
    private final WorkbenchState changed = new WorkbenchState(original.positions(), original.orders(),
            original.activeViews(), Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, 45.0));
    private VaadinSession vaadin;
    private MockedStatic<VaadinSession> vaadinStatic;
    private UserDTO first;
    private UserDTO second;

    @BeforeEach
    void prepare() {
        first = createUser("workbench-first");
        second = createUser("workbench-second");
        vaadin = mock(VaadinSession.class);
        vaadinStatic = mockStatic(VaadinSession.class);
        vaadinStatic.when(VaadinSession::getCurrent).thenReturn(vaadin);
        switchUser(first);
    }

    @AfterEach
    void release() {
        if (vaadinStatic != null) {
            vaadinStatic.close();
        }
    }

    @Test
    void whenSaveAndReloadThenPreserveLayoutAndRevision() {
        assertTrue(store.load(key).isEmpty());

        String revision = store.save(key, original, null);
        var snapshot = store.load(key).orElseThrow();

        assertEquals(original, snapshot.state());
        assertEquals(revision, snapshot.revision());
        String updated = store.save(key, changed, revision);
        assertNotEquals(revision, updated);
        assertEquals(changed, store.load(key).orElseThrow().state());
    }

    @Test
    void whenUsersPluginsAndWorkspacesDifferThenKeepPreferencesIndependent() {
        var otherPlugin = new WorkbenchKey("apinity", "main");
        var otherWorkbench = new WorkbenchKey("database", "secondary");
        var workspace = new WorkbenchKey("database", "main", "workspace-one");

        store.save(key, original, null);
        store.save(otherPlugin, changed, null);
        store.save(otherWorkbench, changed, null);
        store.save(workspace, changed, null);

        switchUser(second);
        assertTrue(store.load(key).isEmpty());
        store.save(key, changed, null);
        assertTrue(store.load(workspace).isEmpty());

        switchUser(first);
        assertEquals(original, store.load(key).orElseThrow().state());
        assertEquals(changed, store.load(otherPlugin).orElseThrow().state());
        assertEquals(changed, store.load(otherWorkbench).orElseThrow().state());
        assertEquals(changed, store.load(workspace).orElseThrow().state());
    }

    @Test
    void whenStaleWindowSavesThenRejectOverwrite() {
        String revision = store.save(key, original, null);
        store.save(key, changed, revision);

        assertThrows(ConcurrentModificationException.class, () -> store.save(key, original, revision));
        assertEquals(changed, store.load(key).orElseThrow().state());
    }

    @Test
    void whenSecondWindowAttemptsInitialInsertThenRejectOverwrite() {
        store.save(key, original, null);

        assertThrows(ConcurrentModificationException.class, () -> store.save(key, changed, null));
        assertEquals(original, store.load(key).orElseThrow().state());
    }

    @Test
    void whenResetWithCurrentRevisionThenRemoveOnlySelectedLayout() {
        var other = new WorkbenchKey("database", "other");
        String revision = store.save(key, original, null);
        store.save(other, changed, null);

        store.reset(key, revision);

        assertTrue(store.load(key).isEmpty());
        assertEquals(changed, store.load(other).orElseThrow().state());
    }

    @Test
    void whenResetWithStaleRevisionThenPreserveNewerLayout() {
        String revision = store.save(key, original, null);
        store.save(key, changed, revision);

        assertThrows(ConcurrentModificationException.class, () -> store.reset(key, revision));
        assertEquals(changed, store.load(key).orElseThrow().state());
    }

    @Test
    void whenStoredJsonIsMalformedThenReturnRevisionWithoutLayout() {
        var preference = new WorkbenchPreference(first.getId(), key);
        preference.replace("not-json", 1);
        repository.saveAndFlush(preference);

        var snapshot = store.load(key).orElseThrow();

        assertNull(snapshot.state());
        assertEquals(preference.getRevision(), snapshot.revision());
        store.save(key, original, snapshot.revision());
        assertEquals(original, store.load(key).orElseThrow().state());
    }

    @Test
    void whenStoredSchemaIsUnsupportedThenReturnRevisionWithoutLayout() {
        var preference = new WorkbenchPreference(first.getId(), key);
        preference.replace("{}", 99);
        repository.saveAndFlush(preference);

        var snapshot = store.load(key).orElseThrow();

        assertNull(snapshot.state());
        assertEquals(preference.getRevision(), snapshot.revision());
    }

    @Test
    void whenGuestUsesWorkbenchThenDoNotStoreSharedPreferences() {
        switchUser(new UserDTO("guest"));
        String revision = store.save(key, original, null);
        assertFalse(revision.isBlank());
        assertTrue(store.load(key).isEmpty());
        assertTrue(repository.findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceId(
                UserDTO.GUEST_ID, key.pluginId(), key.workbenchId(), "").isEmpty());

        store.reset(key, revision);

        assertTrue(repository.findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceId(
                UserDTO.GUEST_ID, key.pluginId(), key.workbenchId(), "").isEmpty());
    }

    @Test
    void whenGuestUsesViewPreferencesThenDoNotStoreSharedState() {
        var view = new WorkbenchViewStateKey(key, "editor", null);
        switchUser(new UserDTO("guest"));
        String revision = store.saveView(view, 1, "{}", null);

        assertTrue(store.loadView(view).isEmpty());
        assertTrue(viewRepository.findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceIdAndViewIdAndViewScope(
                UserDTO.GUEST_ID, key.pluginId(), key.workbenchId(), "", view.viewId(), "").isEmpty());

        store.resetView(view, revision);

        assertTrue(viewRepository.findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceIdAndViewIdAndViewScope(
                UserDTO.GUEST_ID, key.pluginId(), key.workbenchId(), "", view.viewId(), "").isEmpty());
    }

    @Test
    void whenNoSessionThenRejectPreferenceAccess() {
        vaadinStatic.when(VaadinSession::getCurrent).thenReturn(null);

        assertThrows(IllegalStateException.class, () -> store.load(key));
    }

    @Test
    void whenViewPreferencesAreSavedThenKeepThemIndependentOfLayoutReset() {
        var view = new WorkbenchViewStateKey(key, "editor", null);
        String layoutRevision = store.save(key, original, null);
        String viewRevision = store.saveView(view, 1, "{\"selected\":2}", null);

        store.reset(key, layoutRevision);

        assertTrue(store.load(key).isEmpty());
        var snapshot = store.loadView(view).orElseThrow();
        assertEquals(viewRevision, snapshot.revision());
        assertEquals(1, snapshot.version());
        assertEquals("{\"selected\":2}", snapshot.json());
    }

    @Test
    void whenViewScopesOrUsersDifferThenKeepPreferencesIndependent() {
        var firstScope = new WorkbenchViewStateKey(key, "editor", "one");
        var secondScope = new WorkbenchViewStateKey(key, "editor", "two");
        var otherView = new WorkbenchViewStateKey(key, "explorer", "one");
        store.saveView(firstScope, 1, "1", null);
        store.saveView(secondScope, 2, "2", null);
        store.saveView(otherView, 1, "3", null);

        switchUser(second);
        assertTrue(store.loadView(firstScope).isEmpty());
        store.saveView(firstScope, 1, "4", null);

        switchUser(first);
        assertEquals("1", store.loadView(firstScope).orElseThrow().json());
        assertEquals("2", store.loadView(secondScope).orElseThrow().json());
        assertEquals("3", store.loadView(otherView).orElseThrow().json());
    }

    @Test
    void whenViewRevisionIsStaleThenRejectOverwrite() {
        var view = new WorkbenchViewStateKey(key, "editor", null);
        String revision = store.saveView(view, 1, "1", null);
        store.saveView(view, 1, "2", revision);

        assertThrows(ConcurrentModificationException.class, () -> store.saveView(view, 1, "3", revision));
        assertEquals("2", store.loadView(view).orElseThrow().json());
    }

    @Test
    void whenViewPayloadIsInvalidThenRejectWithoutPersisting() {
        var view = new WorkbenchViewStateKey(key, "editor", null);

        assertThrows(IllegalArgumentException.class, () -> store.saveView(view, 1, "not-json", null));
        assertTrue(store.loadView(view).isEmpty());
    }

    @Test
    void whenViewPayloadIsTooLargeThenRejectWithoutPersisting() {
        var view = new WorkbenchViewStateKey(key, "editor", null);
        String payload = "\"" + "x".repeat(262_144) + "\"";

        assertThrows(IllegalArgumentException.class, () -> store.saveView(view, 1, payload, null));
        assertTrue(store.loadView(view).isEmpty());
    }

    @Test
    void whenViewStateVersionIsInvalidThenRejectWithoutPersisting() {
        var view = new WorkbenchViewStateKey(key, "editor", null);

        assertThrows(IllegalArgumentException.class, () -> store.saveView(view, 0, "{}", null));
        assertTrue(store.loadView(view).isEmpty());
    }


    @Test
    void whenResetViewStateThenPreserveLayoutAndOtherViewScopes() {
        var selected = new WorkbenchViewStateKey(key, "editor", "one");
        var other = new WorkbenchViewStateKey(key, "editor", "two");
        String revision = store.saveView(selected, 1, "1", null);
        store.saveView(other, 1, "2", null);
        store.save(key, original, null);

        store.resetView(selected, revision);

        assertTrue(store.loadView(selected).isEmpty());
        assertEquals("2", store.loadView(other).orElseThrow().json());
        assertEquals(original, store.load(key).orElseThrow().state());
    }

    @Test
    void whenResetViewUsesStaleRevisionThenKeepNewerPreferences() {
        var view = new WorkbenchViewStateKey(key, "editor", null);
        String revision = store.saveView(view, 1, "1", null);
        store.saveView(view, 1, "2", revision);

        assertThrows(ConcurrentModificationException.class, () -> store.resetView(view, revision));
        assertEquals("2", store.loadView(view).orElseThrow().json());
    }

    private UserDTO createUser(String login) {
        User user = new User();
        user.setLogin(login);
        user.setPasswordHash("test");
        user = users.saveAndFlush(user);
        if (user.getId() == UserDTO.GUEST_ID) {
            return createUser(login + "-authenticated");
        }
        return new UserDTO(user.getId(), user.getLogin(), null);
    }

    private void switchUser(UserDTO user) {
        when(vaadin.getAttribute(UserSession.class)).thenReturn(new UserSession(user));
    }
}
