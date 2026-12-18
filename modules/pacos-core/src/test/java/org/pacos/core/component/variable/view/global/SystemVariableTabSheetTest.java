package org.pacos.core.component.variable.view.global;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.server.VaadinSession;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.component.NoContent;
import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.session.UserDTO;
import org.pacos.base.utils.component.TextFieldUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.common.view.tab.PacosEditorTabSheet;
import org.pacos.core.component.variable.dto.SystemVariableDTO;
import org.pacos.core.component.variable.proxy.SystemVariableProxy;
import org.pacos.core.component.variable.system.global.GlobalVariableEvent;
import org.pacos.core.component.variable.system.global.GlobalVariableSystem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemVariableTabSheetTest {

    private GlobalVariableSystem system;
    private SystemVariableProxy proxy;
    private SystemVariableTabSheet layout;
    private PacosEditorTabSheet<Integer> tabs;

    @BeforeEach
    void init() {
        initialize(new UserDTO(2, "admin", 0));
    }

    private void initialize(UserDTO user) {
        VaadinMock.mockSystem(user);
        proxy = mock(SystemVariableProxy.class);
        when(proxy.isUnique(nullable(Integer.class), anyString())).thenReturn(true);
        system = new GlobalVariableSystem(proxy);
        layout = new SystemVariableTabSheet(system);
        tabs = layout.getTabSheet();
    }

    @Test
    void whenOpenVariableAfterRefreshThenSelectDocument() {
        UI previous = UI.getCurrent();
        UI replacement = mock(UI.class);
        VaadinSession session = mock(VaadinSession.class);
        when(replacement.getSession()).thenReturn(session);
        when(session.hasLock()).thenReturn(true);
        DesktopWindow owner = mock(DesktopWindow.class);
        when(owner.getUi()).thenReturn(replacement);
        doCallRealMethod().when(owner).executeOnOwnerUi(any());
        layout.setOwner(owner);
        UI.setCurrent(replacement);
        try {
            open(variable(1, "$environment"));
            assertEquals(1, tabs.selectedKey());
        } finally {
            UI.setCurrent(previous);
        }
    }

    @Test
    void whenInitializedThenEmptyStateDisplaysVariableEditorHint() {
        NoContent emptyState = tabs.getChildren().flatMap(Component::getChildren)
                .filter(NoContent.class::isInstance).map(NoContent.class::cast)
                .findFirst().orElseThrow();
        Image illustration = emptyState.getChildren().filter(Image.class::isInstance)
                .map(Image.class::cast).findFirst().orElseThrow();

        assertTrue(tabs.keys().isEmpty());
        assertNull(tabs.selectedKey());
        assertEquals("/img/icon/variable-empty-state.svg", illustration.getSrc());
        assertEquals("120px", illustration.getWidth());
        assertEquals("120px", illustration.getHeight());
        assertEquals(List.of("No variable selected",
                        "Select a variable from the list to open its editor, or create a new one."),
                emptyState.getChildren().filter(Span.class::isInstance)
                        .map(Span.class::cast).map(Span::getText).toList());
    }

    @Test
    void whenSameVariableIdOpenedTwiceThenReuseDocument() {
        open(variable(1, "$environment"));
        var document = tabs.find(1).orElseThrow();

        open(variable(1, "$environment"));

        assertEquals(List.of(1), tabs.keys());
        assertSame(document, tabs.find(1).orElseThrow());
        assertEquals(1, tabs.selectedKey());
    }

    @Test
    void whenVariableRemovedThenCloseDocument() {
        var variable = variable(1, "$environment");
        open(variable);

        system.notify(GlobalVariableEvent.REMOVED_ENTRY, variable);

        assertTrue(tabs.keys().isEmpty());
        assertNull(tabs.selectedKey());
    }

    @Test
    void whenSaveWithoutSelectedDocumentThenNothingPersisted() {
        layout.save();

        verify(proxy, never()).save(any(SystemVariableDTO.class));
    }

    @Test
    void whenSaveSucceedsThenUpdateOriginalAndClearDirtyState() {
        var variable = variable(1, "$original");
        open(variable);
        nameField(1).setValue("$updated");

        var result = tabs.save(1).toCompletableFuture().join();

        assertEquals(BatchResult.Status.COMPLETED, result.status());
        assertEquals("$updated", variable.getName());
        assertEquals("$updated", tabs.find(1).orElseThrow().displayName());
        assertFalse(tabs.find(1).orElseThrow().state().dirty());
        verify(proxy).save(any(SystemVariableDTO.class));
    }

    @Test
    void whenSaveFailsThenPreserveDraftAndOriginal() {
        var variable = variable(1, "$original");
        open(variable);
        nameField(1).setValue("$updated");
        doThrow(new IllegalStateException("Save failed")).when(proxy).save(any(SystemVariableDTO.class));

        var result = tabs.save(1).toCompletableFuture().join();

        assertEquals(BatchResult.Status.FAILED, result.status());
        assertEquals("$original", variable.getName());
        assertEquals("$updated", nameField(1).getValue());
        assertTrue(tabs.find(1).orElseThrow().state().dirty());
    }

    @Test
    void whenEditPermissionDeniedThenSaveDeniedAndCloseAllowed() {
        initialize(new UserDTO("guest"));
        open(variable(1, "$original"));

        assertFalse(tabs.find(1).orElseThrow().canSave());
        assertTrue(nameField(1).isReadOnly());
        assertEquals(BatchResult.Status.COMPLETED, tabs.close(1).toCompletableFuture().join().status());
        verify(proxy, never()).save(any(SystemVariableDTO.class));
    }

    @Test
    void whenRefreshUnopenedVariableThenDoNotCreateDocument() {
        system.notify(GlobalVariableEvent.REFRESH_ENTRY, variable(9, "$unopened"));

        assertTrue(tabs.keys().isEmpty());
    }

    @Test
    void whenExternalRefreshArrivesThenUpdateCleanDocument() {
        open(variable(1, "$original"));

        system.notify(GlobalVariableEvent.REFRESH_ENTRY, variable(1, "$external"));

        assertEquals("$external", nameField(1).getValue());
        assertEquals("$external", tabs.find(1).orElseThrow().displayName());
        assertFalse(tabs.find(1).orElseThrow().state().dirty());
    }

    @Test
    void whenRemovalArrivesDuringPendingSelectionThenReconcileAfterCompletion() {
        var first = variable(1, "$first");
        open(first);
        open(variable(2, "$second"));
        var pending = new CompletableFuture<Boolean>();
        tabs.setSelectionCommit((previous, next) -> pending);

        var operation = tabs.select(1);
        system.notify(GlobalVariableEvent.REMOVED_ENTRY, first);
        pending.complete(true);

        assertFalse(operation.toCompletableFuture().join());
        assertEquals(List.of(2), tabs.keys());
        assertEquals(2, tabs.selectedKey());
    }

    @Test
    void whenDisposedThenIgnoreSubsequentOpenEvents() {
        layout.dispose();
        open(variable(1, "$original"));

        assertTrue(tabs.keys().isEmpty());
    }

    private void open(SystemVariableDTO variable) {
        system.notify(GlobalVariableEvent.OPEN_GLOBAL_VARIABLE_TAB, variable);
    }

    private TextFieldUtils nameField(int id) {
        var form = tabs.find(id).orElseThrow().content();
        var fields = (FormLayout) form.getChildren().findFirst().orElseThrow();
        return (TextFieldUtils) fields.getChildren().findFirst().orElseThrow();
    }

    private static SystemVariableDTO variable(Integer id, String name) {
        var variable = new SystemVariableDTO();
        variable.setId(id);
        variable.setName(name);
        return variable;
    }
}
