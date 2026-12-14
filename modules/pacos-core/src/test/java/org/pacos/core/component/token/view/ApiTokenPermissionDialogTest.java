package org.pacos.core.component.token.view;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.textfield.TextField;
import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.exception.PacosException;
import org.pacos.base.event.UISystem;
import org.pacos.base.window.ModalWindow;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.core.component.security.dto.AppPermissionConfig;
import org.pacos.core.component.token.dto.ApiTokenPermissionSnapshot;
import org.pacos.core.component.token.service.ApiTokenPermissionService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ApiTokenPermissionDialogTest {

    private final ApiTokenPermissionService service = mock(ApiTokenPermissionService.class);
    private final Runnable refreshed = mock(Runnable.class);
    private ApiTokenPermissionSnapshot snapshot;

    @BeforeEach
    void prepare() {
        VaadinMock.mockSystem();
        snapshot = new ApiTokenPermissionSnapshot("Jenkins", LocalDateTime.now(), Set.of(1), List.of(
                new AppPermissionConfig(1, "database.api.connections", "List connections", "Database", "Read connections", true),
                new AppPermissionConfig(2, "proxy.api.control", "Control proxy", "Proxy", "Start and stop servers", false)));
        when(service.loadPermissionsConfig("Jenkins")).thenReturn(snapshot);
    }

    @Test
    void whenOpenEditorThenShowExistingGrantsWithoutPersisting() {
        var dialog = new ApiTokenPermissionDialog(service, "Jenkins", refreshed);
        var config = dialog.toWindowConfig();

        assertEquals("API permissions — Jenkins", config.title());
        assertSame(dialog, config.getContent());
        assertTrue(checkbox(dialog, "List connections").getValue());
        assertFalse(checkbox(dialog, "Control proxy").getValue());
        verify(service, never()).replacePermissions(snapshot, Set.of(1));
        verifyNoInteractions(refreshed);
    }

    @Test
    void whenFilterAndEditThenSaveAllSelectedPermissions() {
        var dialog = new ApiTokenPermissionDialog(service, "Jenkins", refreshed);
        checkbox(dialog, "Control proxy").setValue(true);
        var search = descendants(dialog).filter(TextField.class::isInstance)
                .map(TextField.class::cast).findFirst().orElseThrow();
        search.setValue("database");

        assertFalse(checkbox(dialog, "Control proxy").getParent().orElseThrow().isVisible());
        assertTrue(dialog.save());

        verify(service).replacePermissions(snapshot, Set.of(1, 2));
        verify(refreshed).run();
    }

    @Test
    void whenUnselectAllThenSaveEmptyGrants() {
        var dialog = new ApiTokenPermissionDialog(service, "Jenkins", refreshed);
        checkbox(dialog, "List connections").setValue(false);

        assertTrue(dialog.save());

        verify(service).replacePermissions(snapshot, Set.of());
    }

    @Test
    void whenEditWithoutSavingThenDoNotPersistDraft() {
        var dialog = new ApiTokenPermissionDialog(service, "Jenkins", refreshed);
        checkbox(dialog, "List connections").setValue(false);
        checkbox(dialog, "Control proxy").setValue(true);

        verify(service, never()).replacePermissions(snapshot, Set.of(2));
        verifyNoInteractions(refreshed);
    }

    @Test
    void whenSaveRejectedThenRetainSelectionAndDoNotRefresh() {
        var dialog = new ApiTokenPermissionDialog(service, "Jenkins", refreshed);
        checkbox(dialog, "Control proxy").setValue(true);
        doThrow(new PacosException("Token permissions changed")).when(service)
                .replacePermissions(snapshot, Set.of(1, 2));

        try (var notifications = mockStatic(NotificationUtils.class)) {
            assertFalse(dialog.save());
            notifications.verify(() -> NotificationUtils.error("Token permissions changed"));
        }

        assertTrue(checkbox(dialog, "Control proxy").getValue());
        verifyNoInteractions(refreshed);
    }

    @Test
    void whenCatalogEmptyThenSaveEmptySelection() {
        var empty = new ApiTokenPermissionSnapshot("Jenkins", LocalDateTime.now(), Set.of(), List.of());
        when(service.loadPermissionsConfig("Jenkins")).thenReturn(empty);

        var dialog = new ApiTokenPermissionDialog(service, "Jenkins", refreshed);

        assertEquals(0, descendants(dialog).filter(Checkbox.class::isInstance).count());
        assertTrue(dialog.save());
        verify(service).replacePermissions(empty, Set.of());
    }

    @Test
    void whenCloseDirtyEditorThenRequestDiscardWithoutSaving() {
        var dialog = new ApiTokenPermissionDialog(service, "Jenkins", refreshed);
        var window = new ModalWindow(dialog.toWindowConfig());
        var manager = UISystem.getCurrent().getWindowManager();
        when(manager.showModalWindow(any(ConfirmationWindowConfig.class))).thenAnswer(invocation ->
                new ModalWindow(invocation.getArgument(0)));
        dialog.bindWindow(window);
        checkbox(dialog, "Control proxy").setValue(true);

        window.getWindowHeader().getCloseBtn().click();
        dialog.requestClose();

        verify(manager).showModalWindow(any(ConfirmationWindowConfig.class));
        verify(service, never()).replacePermissions(snapshot, Set.of(1, 2));
        verifyNoInteractions(refreshed);
    }

    private static Checkbox checkbox(Component root, String label) {
        return descendants(root).filter(Checkbox.class::isInstance).map(Checkbox.class::cast)
                .filter(box -> label.equals(box.getLabel())).findFirst().orElseThrow();
    }

    private static Stream<Component> descendants(Component component) {
        return Stream.concat(Stream.of(component), component.getChildren().flatMap(ApiTokenPermissionDialogTest::descendants));
    }
}
