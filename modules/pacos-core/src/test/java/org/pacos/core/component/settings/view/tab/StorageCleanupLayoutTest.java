package org.pacos.core.component.settings.view.tab;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.function.SerializableRunnable;
import org.config.VaadinMock;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.core.component.security.SystemPermissions;
import org.mockito.ArgumentCaptor;
import org.pacos.base.window.event.OnConfirmEvent;
import org.pacos.base.window.WindowState;
import org.pacos.base.utils.notification.NotificationUtils;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mockStatic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.core.system.service.StorageCleanupService;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

class StorageCleanupLayoutTest {

    private final StorageCleanupService service = mock(StorageCleanupService.class);
    private StorageCleanupLayout layout;

    @BeforeEach
    void setUp() {
        VaadinMock.mockSystem();
        when(UserSession.getCurrent().hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE)).thenReturn(true);
        UI ui = UI.getCurrent();
        doAnswer(invocation -> (SerializableRunnable) invocation.getArgument(0))
                .when(ui).accessLater(any(SerializableRunnable.class), any(SerializableRunnable.class));
        layout = spy(new StorageCleanupLayout(service));
        doReturn(Optional.of(ui)).when(layout).getUI();
    }

    @Test
    void whenRefreshInventoryThenDisplayReclaimableSpace() {
        when(service.inspect()).thenReturn(CompletableFuture.completedFuture(new StorageCleanupService.Inventory(2, 1048576, 2097152)));
        layout.refreshInventory();
        assertTrue(status().contains("2 obsolete artifacts"));
        assertTrue(status().contains("1.00 MiB reclaimable"));
    }

    @Test
    void whenRefreshFailsThenDisplayRetryMessage() {
        when(service.inspect()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));
        layout.refreshInventory();
        assertTrue(status().contains("Refresh to retry"));
    }

    @Test
    void whenRefreshPendingThenDisplayProgress() {
        when(service.inspect()).thenReturn(new CompletableFuture<>());
        layout.refreshInventory();
        assertTrue(status().contains("Processing"));
    }

    @Test
    void whenConfirmWithoutInventoryThenIgnoreRequest() {
        layout.confirmCleanup();
    }

    @Test
    void whenConfirmCleanupThenRemoveApprovedArtifactsAndRefresh() throws Exception {
        var approved = new StorageCleanupService.Inventory(2, 1048576, 2097152);
        when(service.inspect()).thenReturn(CompletableFuture.completedFuture(approved),
                CompletableFuture.completedFuture(new StorageCleanupService.Inventory(0, 0, 1048576)));
        when(service.clean(approved)).thenReturn(CompletableFuture.completedFuture(1048576L));
        layout.refreshInventory();
        layout.confirmCleanup();
        var captor = ArgumentCaptor.forClass(ConfirmationWindowConfig.class);
        verify(UISystem.getCurrent().getWindowManager()).showModalWindow(captor.capture());
        var field = WindowState.class.getDeclaredField("confirmEvent");
        field.setAccessible(true);
        var confirm = (OnConfirmEvent) field.get(captor.getValue().getWindowState());
        try (var notification = mockStatic(NotificationUtils.class)) {
            assertTrue(confirm.confirm());
            notification.verify(() -> NotificationUtils.success("Reclaimed 1.00 MiB"));
        }
        verify(service).clean(approved);
        assertTrue(status().contains("0 obsolete artifacts"));
    }

    @Test
    void whenRefreshWithoutAttachedUiThenIgnoreResult() {
        doReturn(Optional.empty()).when(layout).getUI();
        when(service.inspect()).thenReturn(CompletableFuture.completedFuture(new StorageCleanupService.Inventory(0, 0, 0)));
        layout.refreshInventory();
        assertTrue(status().contains("Scan to calculate"));
    }

    @Test
    void whenDetachDuringRefreshThenIgnoreCompletion() {
        var result = new CompletableFuture<StorageCleanupService.Inventory>();
        when(service.inspect()).thenReturn(result);
        layout.refreshInventory();
        doReturn(Optional.empty()).when(layout).getUI();
        result.complete(new StorageCleanupService.Inventory(0, 0, 0));
        assertTrue(status().contains("Processing"));
    }

    private String status() {
        return layout.getChildren().filter(Span.class::isInstance).map(Span.class::cast).findFirst().orElseThrow().getText();
    }
}
