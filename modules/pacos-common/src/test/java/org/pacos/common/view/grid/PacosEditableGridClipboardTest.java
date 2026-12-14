package org.pacos.common.view.grid;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.Command;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.event.UISystem;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.manager.ClipboardManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PacosEditableGridClipboardTest {

    private final UI ui = mock(UI.class);
    private final UISystem system = mock(UISystem.class);
    private final ClipboardManager manager = mock(ClipboardManager.class);
    private PacosEditableGrid<Row, Integer> grid;

    @BeforeEach
    void setUp() {
        UI.setCurrent(ui);
        grid = spy(new PacosEditableGrid<Row, Integer>(Row::id, () -> new Row(100, "")));
        doReturn(true).when(grid).isAttached();
        doReturn(Optional.of(ui)).when(grid).getUI();
        when(system.getClipboardManager()).thenReturn(manager);
        doAnswer(invocation -> {
            invocation.<Command>getArgument(0).execute();
            return null;
        }).when(ui).access(any(Command.class));
        grid.setClipboardCodec(new GridClipboardCodec<Row>() {
            @Override
            public String encode(List<Row> rows) {
                return rows.getFirst().value();
            }

            @Override
            public List<Row> decode(String text) {
                return List.of(new Row(99, text));
            }
        });
    }

    @AfterEach
    void clearUi() {
        UI.setCurrent(null);
    }

    @Test
    void whenCopySelectedRowThenUseSharedManagerAndWaitForConfirmation() {
        var row = new Row(1, "literal");
        grid.loadRows(List.of(row));
        grid.select(row);
        var pending = new CompletableFuture<Void>();
        when(manager.writeClipboard("literal")).thenReturn(pending);

        try (var systems = mockStatic(UISystem.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            systems.when(UISystem::getCurrent).thenReturn(system);

            assertTrue(grid.copySelectedRows(true));
            verify(manager).writeClipboard("literal");
            notifications.verifyNoInteractions();

            pending.complete(null);

            notifications.verify(() -> NotificationUtils.success("Row copied to clipboard"));
        }
    }

    @Test
    void whenCopyFailsThenShowOnlyError() {
        var row = new Row(1, "literal");
        grid.loadRows(List.of(row));
        grid.select(row);
        when(manager.writeClipboard("literal")).thenReturn(
                CompletableFuture.failedFuture(new IllegalStateException("denied")));

        try (var systems = mockStatic(UISystem.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            systems.when(UISystem::getCurrent).thenReturn(system);

            assertTrue(grid.copySelectedRows(true));

            notifications.verify(() -> NotificationUtils.error("Could not copy rows to clipboard"));
            notifications.verifyNoMoreInteractions();
        }
    }

    @Test
    void whenPasteCompletesThenDecodeAndAppendRowsFromSharedManager() {
        var pending = new CompletableFuture<String>();
        when(manager.readClipboard()).thenReturn(pending);

        try (var systems = mockStatic(UISystem.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            systems.when(UISystem::getCurrent).thenReturn(system);

            var outcome = grid.pasteRows(true).toCompletableFuture();
            assertFalse(outcome.isDone());
            assertTrue(grid.rows().isEmpty());

            pending.complete("literal");

            assertTrue(outcome.join());
            assertEquals(List.of(new Row(99, "literal")), grid.rows());
            verify(manager).readClipboard();
            notifications.verify(() -> NotificationUtils.success("Rows pasted from clipboard"));
        }
    }

    @Test
    void whenGridReloadsBeforePasteCompletesThenIgnoreStaleResult() {
        var pending = new CompletableFuture<String>();
        when(manager.readClipboard()).thenReturn(pending);
        var loaded = new Row(1, "loaded");

        try (var systems = mockStatic(UISystem.class);
             var notifications = mockStatic(NotificationUtils.class)) {
            systems.when(UISystem::getCurrent).thenReturn(system);

            var outcome = grid.pasteRows(true).toCompletableFuture();
            grid.loadRows(List.of(loaded));
            pending.complete("stale");

            assertFalse(outcome.join());
            assertEquals(List.of(loaded), grid.rows());
            notifications.verifyNoInteractions();
        }
    }

    private record Row(Integer id, String value) {
    }
}
