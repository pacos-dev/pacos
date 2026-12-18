package org.pacos.core.component.variable.view.user;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.internal.CurrentInstance;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.config.IntegrationTestContext;
import org.config.VaadinMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.session.UserDTO;
import org.pacos.base.utils.ObjectMapperUtils;
import org.pacos.core.component.user.domain.User;
import org.pacos.core.component.user.repository.UserRepository;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.component.variable.proxy.UserVariableProxy;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.system.user.UserVariableSystem;
import org.pacos.core.component.variable.view.PanelVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Transactional(value = "coreTransactionManager", propagation = Propagation.NOT_SUPPORTED)
class UserVariableTabPersistenceIntegrationTest extends IntegrationTestContext {

    private static final TabSheetStateKey KEY = new TabSheetStateKey("pacos-core", "user-variables");

    @Autowired
    private TabSheetStateStore store;
    @Autowired
    private UserRepository users;
    @Autowired
    private UserVariableCollectionProxy collections;
    @Autowired
    private UserVariableProxy variables;

    private final List<UserVariableCollectionDTO> createdCollections = new ArrayList<>();
    private final List<Integer> createdUsers = new ArrayList<>();
    private final List<UserVariableTabSheet> openedWorkspaces = new ArrayList<>();
    private UserDTO owner;
    private UserVariableCollectionDTO first;
    private UserVariableCollectionDTO second;
    private UserVariableSystem system;

    @BeforeEach
    void prepare() {
        owner = createOwner();
        createdCollections.add(collections.createGlobalCollection(owner.getId()));
        first = collections.createNewCollection(owner.getId(), "First collection");
        createdCollections.add(first);
        second = collections.createNewCollection(owner.getId(), "Second collection");
        createdCollections.add(second);
    }

    @AfterEach
    void release() {
        try {
            openedWorkspaces.forEach(UserVariableTabSheet::dispose);
            if (owner != null) {
                VaadinMock.mockSystem(owner);
                store.load(KEY).ifPresent(snapshot -> store.reset(KEY, snapshot.revision()));
                createdCollections.forEach(collections::removeCollection);
            }
            createdUsers.forEach(users::deleteById);
        } finally {
            CurrentInstance.clearAll();
        }
    }

    @Test
    void whenCloseWorkspaceAndCreateNewSessionThenRestoreOrderAndSelectionFromDatabase() {
        var original = openWorkspace();
        openCollection(first);
        openCollection(second);
        original.getTabSheet().select(UserVariableDocumentKey.of(first)).toCompletableFuture().join();

        assertTrue(original.requestClose().toCompletableFuture().join().isCommittedClose());
        original.dispose();

        var stored = ObjectMapperUtils.getMapper(UserVariableTabPersistenceIntegrationTest.class).readTree(store.load(KEY).orElseThrow().json());
        assertEquals(2, stored.get("tabs").size());
        assertEquals(first.getId().intValue(), stored.get("tabs").get(0).get("data").get("collectionId").asInt());
        assertEquals(stored.get("tabs").get(0).get("tabId"), stored.get("selectedTabId"));

        var restored = openWorkspace();
        try {
            assertEquals(List.of(UserVariableDocumentKey.of(first), UserVariableDocumentKey.of(second)),
                    restored.getTabSheet().keys());
            assertEquals(UserVariableDocumentKey.of(first), restored.getTabSheet().selectedKey());
        } finally {
            restored.dispose();
        }
    }

    @Test
    void whenCollectionDeletedBetweenSessionsThenSkipItAndSelectAvailableCollection() {
        var original = openWorkspace();
        openCollection(first);
        openCollection(second);
        original.getTabSheet().select(UserVariableDocumentKey.of(first)).toCompletableFuture().join();
        original.dispose();
        collections.removeCollection(first);
        createdCollections.remove(first);

        var restored = openWorkspace();
        try {
            assertEquals(List.of(UserVariableDocumentKey.of(second)), restored.getTabSheet().keys());
            assertEquals(UserVariableDocumentKey.of(second), restored.getTabSheet().selectedKey());
        } finally {
            restored.dispose();
        }
    }

    @Test
    void whenCloseAllAndReopenInNewSessionThenRestoreEmptyWorkspace() {
        var original = openWorkspace();
        openCollection(first);
        original.getTabSheet().checkpointState();
        original.closeAll();
        original.dispose();

        var restored = openWorkspace();
        try {
            assertTrue(restored.getTabSheet().keys().isEmpty());
            assertTrue(store.load(KEY).isPresent());
        } finally {
            restored.dispose();
        }
    }

    @Test
    void whenRestoreSeveralCollectionsThenLoadTheirRowsInOneBatch() {
        UserVariableDTO row = new UserVariableDTO();
        row.setCollectionId(first.getId());
        row.setName("example");
        row.setInitialValue("initial");
        row.setCurrentValue("current");
        variables.saveVariable(row);

        var original = openWorkspace();
        openCollection(first);
        openCollection(second);
        original.dispose();

        UserVariableProxy tracked = spy(variables);
        var restored = openWorkspace(tracked);
        try {
            verify(tracked).loadVariablesForCollections(eq(owner.getId()),
                    argThat(ids -> Set.copyOf(ids).equals(Set.of(first.getId(), second.getId()))));
            verify(tracked, never()).loadVariables(any());
            var document = (UserVariableDocument) restored.getTabSheet().find(UserVariableDocumentKey.of(first))
                    .orElseThrow();
            assertEquals("current", document.form().getVariables().getFirst().getCurrentValue());
            assertEquals(2, restored.getTabSheet().keys().size());
        } finally {
            restored.dispose();
        }
    }

    private UserVariableTabSheet openWorkspace() {
        return openWorkspace(variables);
    }

    private UserVariableTabSheet openWorkspace(UserVariableProxy variableProxy) {
        var uiSystem = VaadinMock.mockSystem(owner);
        PanelVariable panel = mock(PanelVariable.class);
        when(panel.getUi()).thenReturn(UI.getCurrent());
        doCallRealMethod().when(panel).executeOnOwnerUi(any());
        system = new UserVariableSystem(panel, uiSystem, collections, variableProxy);
        new UserVariableCollectionGrid(system);
        UserVariableTabSheet workspace = new UserVariableTabSheet(system, store);
        openedWorkspaces.add(workspace);
        return workspace;
    }

    private void openCollection(UserVariableCollectionDTO collection) {
        system.notify(UserVariableEvent.OPEN_COLLECTION_VARIABLE_TAB, collection);
    }

    private UserDTO createOwner() {
        User user = new User();
        user.setLogin("tabsheet-variables-" + UUID.randomUUID());
        user.setPasswordHash("test");
        user = users.saveAndFlush(user);
        createdUsers.add(user.getId());
        if (user.getId() == UserDTO.GUEST_ID) {
            return createOwner();
        }
        return new UserDTO(user.getId(), user.getLogin(), null);
    }
}
