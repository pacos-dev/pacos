package org.pacos.core.component.variable.view.user;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.VaadinSession;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.pacos.base.event.UISystem;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.core.component.variable.event.user.SaveUserVariableEvent;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.component.variable.proxy.UserVariableProxy;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.system.user.UserVariableSystem;
import org.pacos.core.component.variable.view.PanelVariable;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.pacos.core.component.variable.system.user.UserVariableEvent.OPEN_COLLECTION_VARIABLE_TAB;
import static org.pacos.core.component.variable.system.user.UserVariableEvent.REFRESH_COLLECTION_NAME;

class UserVariableTabSheetTest {

    private UISystem uiSystem;
    private UserVariableSystem variableSystem;
    @Mock
    PanelVariable panel;
    @Mock
    UserVariableCollectionProxy userVariableCollectionProxy;
    @Mock
    UserVariableProxy userVariableProxy;
    private UserVariableTabSheet tabSheet;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        this.uiSystem = VaadinMock.mockSystem();
        when(panel.getUi()).thenReturn(UI.getCurrent());
        doCallRealMethod().when(panel).executeOnOwnerUi(any());
        this.variableSystem = new UserVariableSystem(panel, uiSystem, userVariableCollectionProxy, userVariableProxy);
        this.tabSheet = new UserVariableTabSheet(variableSystem);
    }

    @Test
    void whenOpenCollectionAfterRefreshThenTabIsAdded() {
        UI previous = UI.getCurrent();
        UI replacement = mock(UI.class);
        VaadinSession session = mock(VaadinSession.class);
        when(replacement.getSession()).thenReturn(session);
        when(session.hasLock()).thenReturn(true);
        when(panel.getUi()).thenReturn(replacement);
        UI.setCurrent(replacement);
        try {
            variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB,
                    UserVariableCollectionDTO.builder().id(1).name("Collection").build());
            assertTrue(tabSheet.getSelectedTab().isPresent());
        } finally {
            UI.setCurrent(previous);
        }
    }

    @Test
    void whenOpenCollectionTabThenTabIsAdded() {
        UserVariableCollectionDTO collectionDTO = UserVariableCollectionDTO.builder().id(1).name("Collection").build();

        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, collectionDTO);

        assertFalse(tabSheet.getSelectedTab().isEmpty());
    }

    @Test
    void whenRefreshVariablesForEmptyContentThenNoException() {
        UserVariableDTO userVariableDTO = new UserVariableDTO();

        assertDoesNotThrow(() -> uiSystem.notify(UserVariableEvent.REFRESH_VARIABLE, userVariableDTO));
    }

    @Test
    void whenClipboardShortcutOutsideGridThenDoNotChangeRows() {
        UserVariableCollectionDTO collection = UserVariableCollectionDTO.builder().id(1).name("Collection").build();
        UserVariableDTO row = new UserVariableDTO();
        row.setName("name");
        when(userVariableProxy.loadVariables(1)).thenReturn(List.of(row));
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, collection);
        var grid = tabSheet.getSelectedTab().orElseThrow().getVariableGrid();
        grid.select(row);

        variableSystem.notify(UserVariableEvent.COPY_SHORTCUT_EVENT);
        variableSystem.notify(UserVariableEvent.PASTE_SHORTCUT_EVENT);
        variableSystem.notify(UserVariableEvent.DELETE_SHORTCUT_EVENT);

        assertEquals(List.of(row), grid.rows());
    }

    @Test
    void whenSaveShortcutOnCleanDocumentThenSkipSave() {

        UserVariableCollectionDTO collectionDTO = UserVariableCollectionDTO.builder().id(1).name("Collection").build();
        UserVariableDTO item = new UserVariableDTO();
        when(userVariableProxy.loadVariables(collectionDTO.getId())).thenReturn(List.of(item));
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, collectionDTO);

        tabSheet.getSelectedTab().orElseThrow().getVariableGrid().select(item);

        try (MockedStatic<SaveUserVariableEvent> mock = Mockito.mockStatic(SaveUserVariableEvent.class)) {
            variableSystem.notify(UserVariableEvent.SAVE_SHORTCUT_EVENT);

            mock.verifyNoInteractions();
        }
    }

    @Test
    void whenCloseTabThenTabIsRemoved() {

        UserVariableCollectionDTO collectionDTO = UserVariableCollectionDTO.builder().id(1).name("Collection").build();
        UserVariableDTO item = new UserVariableDTO();
        when(userVariableProxy.loadVariables(collectionDTO.getId())).thenReturn(List.of(item));
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, collectionDTO);

        tabSheet.getSelectedTab().orElseThrow().getVariableGrid().select(item);

        assertFalse(tabSheet.getSelectedTab().isEmpty());
        variableSystem.notify(UserVariableEvent.CLOSE_TAB, collectionDTO);

        assertTrue(tabSheet.getSelectedTab().isEmpty());
    }

    @Test
    void whenCloseAllThenTabIsRemoved() {

        UserVariableCollectionDTO collectionDTO = UserVariableCollectionDTO.builder().id(1).name("Collection").build();
        UserVariableDTO item = new UserVariableDTO();
        when(userVariableProxy.loadVariables(collectionDTO.getId())).thenReturn(List.of(item));
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, collectionDTO);

        tabSheet.getSelectedTab().orElseThrow().getVariableGrid().select(item);

        assertFalse(tabSheet.getSelectedTab().isEmpty());
        tabSheet.closeAll();

        assertTrue(tabSheet.getSelectedTab().isEmpty());
    }

    @Test
    void whenDeleteShortcutThenRemoveVariable() {

        UserVariableCollectionDTO collectionDTO = UserVariableCollectionDTO.builder().id(1).name("Collection").build();
        UserVariableDTO item = new UserVariableDTO();
        when(userVariableProxy.loadVariables(collectionDTO.getId())).thenReturn(List.of(item));
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, collectionDTO);

        tabSheet.getSelectedTab().orElseThrow().getVariableGrid().select(item);

        tabSheet.getSelectedTab().orElseThrow().getVariableGrid().getElement().setAttribute("data-pacos-grid-focus", "");
        variableSystem.notify(UserVariableEvent.DELETE_SHORTCUT_EVENT);

        assertTrue(tabSheet.getSelectedTab().isPresent());
        assertTrue(tabSheet.getSelectedTab().get().getVariableGrid().rows().isEmpty());
    }

    @Test
    void whenSelectTabThenSelectCorrespondingCollection() {
        UserVariableCollectionGrid grid = Mockito.mock(UserVariableCollectionGrid.class);
        variableSystem.setCollectionGrid(grid);
        UserVariableCollectionDTO first = UserVariableCollectionDTO.builder().id(1).name("First").build();
        UserVariableCollectionDTO second = UserVariableCollectionDTO.builder().id(2).name("Second").build();

        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, first);
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, second);
        tabSheet.getTabSheet().select(UserVariableDocumentKey.of(first)).toCompletableFuture().join();

        Mockito.verify(grid, Mockito.atLeastOnce()).select(first);
        Mockito.verify(grid, Mockito.atLeastOnce()).select(second);
        assertEquals(UserVariableDocumentKey.of(first), tabSheet.getTabSheet().selectedKey());
    }

    @Test
    void whenCloseAllThenDeselectCollection() {
        UserVariableCollectionGrid grid = Mockito.mock(UserVariableCollectionGrid.class);
        variableSystem.setCollectionGrid(grid);
        UserVariableCollectionDTO collection = UserVariableCollectionDTO.builder().id(1).name("Collection").build();
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, collection);

        tabSheet.closeAll();

        Mockito.verify(grid, Mockito.atLeastOnce()).deselectAll();
        assertTrue(tabSheet.getSelectedTab().isEmpty());
    }

    @Test
    void whenRefreshTabNameThenUpdateLabel() {

        UserVariableCollectionDTO collectionDTO = UserVariableCollectionDTO.builder().id(1).name("Collection").build();
        UserVariableDTO item = new UserVariableDTO();
        item.setName("test");
        when(userVariableProxy.loadVariables(collectionDTO.getId())).thenReturn(List.of(item));
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, collectionDTO);

        collectionDTO.setName("test2");
        variableSystem.notify(REFRESH_COLLECTION_NAME, collectionDTO);


        assertEquals("test2", tabSheet.getTabSheet().find(UserVariableDocumentKey.of(collectionDTO)).orElseThrow().displayName());
    }

    @Test
    void whenCollectionSelectionRejectedThenRestoreActiveCollection() {
        var first = UserVariableCollectionDTO.builder().id(1).name("First").build();
        var second = UserVariableCollectionDTO.builder().id(2).name("Second").build();
        tabSheet.dispose();
        when(userVariableCollectionProxy.loadUserCollections(2)).thenReturn(List.of(first, second));
        variableSystem = new UserVariableSystem(panel, uiSystem, userVariableCollectionProxy, userVariableProxy);
        var grid = new UserVariableCollectionGrid(variableSystem);
        tabSheet = new UserVariableTabSheet(variableSystem);
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, first);
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, second);
        tabSheet.getTabSheet().setWorkspacePrepare(() -> CompletableFuture.completedFuture(false));

        grid.select(first);

        assertEquals(UserVariableDocumentKey.of(second), tabSheet.getTabSheet().selectedKey());
        assertEquals(second, grid.getSelectedCollection().orElseThrow());
    }

    @Test
    void whenCollectionDeletedDuringPendingSelectionThenRemoveTabAfterCompletion() {
        var first = UserVariableCollectionDTO.builder().id(1).name("First").build();
        var second = UserVariableCollectionDTO.builder().id(2).name("Second").build();
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, first);
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, second);
        var pending = new CompletableFuture<Boolean>();
        tabSheet.getTabSheet().setSelectionCommit((previous, next) -> pending);

        var selection = tabSheet.getTabSheet().select(UserVariableDocumentKey.of(first));
        variableSystem.notify(UserVariableEvent.CLOSE_TAB, first);
        pending.complete(true);

        assertFalse(selection.toCompletableFuture().join());
        assertEquals(List.of(UserVariableDocumentKey.of(second)), tabSheet.getTabSheet().keys());
        assertEquals(UserVariableDocumentKey.of(second), tabSheet.getTabSheet().selectedKey());
    }

    @Test
    void whenCollectionDraftChangesThenPublishModifiedKeysToNavigationGrid() {
        tabSheet.dispose();
        variableSystem = new UserVariableSystem(panel, uiSystem, userVariableCollectionProxy, userVariableProxy);
        var grid = mock(UserVariableCollectionGrid.class);
        when(grid.addSelectionListener(any())).thenReturn(() -> {});
        variableSystem.setCollectionGrid(grid);
        tabSheet = new UserVariableTabSheet(variableSystem);
        var collection = UserVariableCollectionDTO.builder().id(1).name("Collection").build();
        variableSystem.notify(OPEN_COLLECTION_VARIABLE_TAB, collection);
        clearInvocations(grid);

        tabSheet.getSelectedTab().orElseThrow().getVariableGrid().addRow();

        verify(grid).setModifiedCollections(List.of(UserVariableDocumentKey.of(collection)));
        variableSystem.notify(UserVariableEvent.CLOSE_TAB, collection);
        verify(grid).setModifiedCollections(List.of());
    }
}
