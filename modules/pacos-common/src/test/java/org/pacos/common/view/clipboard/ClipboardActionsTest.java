package org.pacos.common.view.clipboard;

import java.util.concurrent.CompletableFuture;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.UIDetachedException;
import com.vaadin.flow.server.Command;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.event.UISystem;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.manager.ClipboardManager;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClipboardActionsTest {

    private final UI ui = mock(UI.class);
    private final UISystem system = mock(UISystem.class);
    private final ClipboardManager manager = mock(ClipboardManager.class);

    @BeforeEach
    void setUp() {
        UI.setCurrent(ui);
        when(system.getClipboardManager()).thenReturn(manager);
        doAnswer(invocation -> {
            invocation.<Command>getArgument(0).execute();
            return null;
        }).when(ui).access(any(Command.class));
    }

    @AfterEach
    void clearUi() {
        UI.setCurrent(null);
    }

    @Test
    void whenClipboardWriteIsPendingThenShowSuccessOnlyAfterConfirmation() {
        var pending = new CompletableFuture<Void>();
        when(manager.writeClipboard("literal")).thenReturn(pending);
        try (var systems = mockStatic(UISystem.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            systems.when(UISystem::getCurrent).thenReturn(system);

            ClipboardActions.copy("literal", "Copied");

            verify(manager).writeClipboard("literal");
            notifications.verifyNoInteractions();
            pending.complete(null);
            notifications.verify(() -> NotificationUtils.success("Copied"));
        }
    }

    @Test
    void whenClipboardWriteFailsThenShowOnlyError() {
        when(manager.writeClipboard("literal")).thenReturn(
                CompletableFuture.failedFuture(new IllegalStateException("denied")));
        try (var systems = mockStatic(UISystem.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            systems.when(UISystem::getCurrent).thenReturn(system);

            ClipboardActions.copy("literal", "Copied");

            notifications.verify(() -> NotificationUtils.error("Could not copy to clipboard"));
            notifications.verifyNoMoreInteractions();
        }
    }

    @Test
    void whenClipboardManagerThrowsThenShowGenericError() {
        when(manager.writeClipboard("secret")).thenThrow(new IllegalStateException("secret"));
        try (var systems = mockStatic(UISystem.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            systems.when(UISystem::getCurrent).thenReturn(system);

            ClipboardActions.copy("secret", "Copied");

            notifications.verify(() -> NotificationUtils.error("Could not copy to clipboard"));
            notifications.verifyNoMoreInteractions();
        }
    }

    @Test
    void whenUiDetachesBeforeConfirmationThenDoNotNotify() {
        var pending = new CompletableFuture<Void>();
        when(manager.writeClipboard("literal")).thenReturn(pending);
        doThrow(new UIDetachedException()).when(ui).access(any(Command.class));
        try (var systems = mockStatic(UISystem.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            systems.when(UISystem::getCurrent).thenReturn(system);

            ClipboardActions.copy("literal", "Copied");
            pending.complete(null);

            notifications.verifyNoInteractions();
        }
    }

    @Test
    void whenNoCurrentUiThenDoNotRequestClipboard() {
        UI.setCurrent(null);
        try (var systems = mockStatic(UISystem.class)) {
            ClipboardActions.copy("literal", "Copied");

            systems.verifyNoInteractions();
        }
    }
}
