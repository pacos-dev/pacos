package org.pacos.core.system.manager;

import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.page.Page;
import com.vaadin.flow.component.page.PendingJavaScriptResult;
import com.vaadin.flow.function.SerializableConsumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ClipboardManagerImplTest {

    private final UI ui = mock(UI.class);
    private final Page page = mock(Page.class);
    private ClipboardManagerImpl manager;

    @BeforeEach
    void setUp() {
        manager = manager(5000);
        UI.setCurrent(ui);
        when(ui.getPage()).thenReturn(page);
    }

    @AfterEach
    void clearUi() {
        UI.setCurrent(null);
    }

    @Test
    void whenWriteClipboardThenWaitForBrowserConfirmationAndPreserveLiteralText() {
        String text = "a".repeat(3000) + "\n'秘密";
        var callback = new BrowserResult<Boolean>();
        doReturn(callback.pending(Boolean.class)).when(page).executeJs(contains("navigator.clipboard.writeText($0)"), eq(text));

        var future = manager.writeClipboard(text);

        assertFalse(future.isDone());
        callback.success(true);
        assertNull(future.join());
        verify(page).executeJs(contains("navigator.clipboard.writeText($0)"), eq(text));
    }

    @Test
    void whenBrowserDeniesWriteThenCompleteExceptionallyWithoutLeakingPayload() {
        var callback = new BrowserResult<Boolean>();
        doReturn(callback.pending(Boolean.class)).when(page).executeJs(anyString(), eq("secret"));
        var future = manager.writeClipboard("secret");

        callback.failure("secret permission denied");

        var failure = assertThrows(CompletionException.class, future::join);
        assertEquals("Browser clipboard access failed", failure.getCause().getMessage());
    }

    @Test
    void whenBrowserDoesNotConfirmWriteThenReject() {
        var callback = new BrowserResult<Boolean>();
        doReturn(callback.pending(Boolean.class)).when(page).executeJs(anyString(), eq(""));
        var future = manager.writeClipboard("");

        callback.success(false);

        assertThrows(CompletionException.class, future::join);
    }

    @Test
    void whenBrowserNeverRespondsThenTimeoutAndIgnoreLateConfirmation() throws Exception {
        var callback = new BrowserResult<Boolean>();
        doReturn(callback.pending(Boolean.class)).when(page).executeJs(anyString(), eq("text"));
        var future = manager(30).writeClipboard("text");

        var failure = assertThrows(ExecutionException.class,
                () -> future.get(2, TimeUnit.SECONDS));
        assertInstanceOf(TimeoutException.class, failure.getCause());
        callback.success(true);
        assertTrue(future.isCompletedExceptionally());
    }

    @Test
    void whenClipboardUiIsMissingOrDifferentThenRejectWithoutDispatch() {
        doReturn(Optional.empty()).when(manager).getUI();
        assertTrue(manager.writeClipboard("text").isCompletedExceptionally());
        assertTrue(manager.readClipboard().isCompletedExceptionally());
        doReturn(Optional.of(ui)).when(manager).getUI();
        UI.setCurrent(mock(UI.class));
        assertTrue(manager.writeClipboard("text").isCompletedExceptionally());
        verifyNoInteractions(page);
    }

    @Test
    void whenWriteNullThenRejectWithoutDispatch() {
        assertTrue(manager.writeClipboard(null).isCompletedExceptionally());
        verifyNoInteractions(page);
    }

    @Test
    void whenTransportThrowsThenFailWithoutExposingExceptionDetails() {
        when(page.executeJs(anyString(), eq("secret"))).thenThrow(new IllegalStateException("secret"));
        var result = manager.writeClipboard("secret");

        var failure = assertThrows(CompletionException.class, result::join);
        assertEquals("Could not request browser clipboard access", failure.getCause().getMessage());
    }

    @Test
    void whenReadClipboardThenValidateReturnedTextOnServer() {
        var valid = new BrowserResult<String>();
        var oversized = new BrowserResult<String>();
        var missing = new BrowserResult<String>();
        doReturn(valid.pending(String.class), oversized.pending(String.class), missing.pending(String.class)).when(page).executeJs(contains("navigator.clipboard.readText()"), eq(2000));
        var accepted = manager.readClipboard();
        var rejected = manager.readClipboard();
        var nullValue = manager.readClipboard();

        valid.success("a".repeat(2000));
        oversized.success("a".repeat(2001));
        missing.success(null);

        assertEquals("a".repeat(2000), accepted.join());
        assertTrue(rejected.isCompletedExceptionally());
        assertTrue(nullValue.isCompletedExceptionally());
    }

    @Test
    void whenConcurrentRequestsRespondOutOfOrderThenCompleteOnlyMatchingFuture() {
        var first = new BrowserResult<String>();
        var second = new BrowserResult<String>();
        var write = new BrowserResult<Boolean>();
        doReturn(first.pending(String.class), second.pending(String.class)).when(page).executeJs(contains("readText"), eq(2000));
        doReturn(write.pending(Boolean.class)).when(page).executeJs(contains("writeText"), eq("value"));
        var one = manager.readClipboard();
        var two = manager.readClipboard();
        var copied = manager.writeClipboard("value");

        second.success("second");
        write.success(true);

        assertFalse(one.isDone());
        assertEquals("second", two.join());
        assertNull(copied.join());
        first.success("first");
        assertEquals("first", one.join());
    }

    @Test
    void whenReadPermissionDeniedThenCompleteExceptionally() {
        var callback = new BrowserResult<String>();
        doReturn(callback.pending(String.class)).when(page).executeJs(contains("readText"), eq(2000));
        var read = manager.readClipboard();

        callback.failure("denied");

        assertTrue(read.isCompletedExceptionally());
    }

    @Test
    void whenManagerDetachesThenFailEveryPendingRequestAndIgnoreOldCallbacks() {
        var read = new BrowserResult<String>();
        var write = new BrowserResult<Boolean>();
        doReturn(read.pending(String.class)).when(page).executeJs(contains("readText"), eq(2000));
        doReturn(write.pending(Boolean.class)).when(page).executeJs(contains("writeText"), eq("value"));
        var first = manager.readClipboard();
        var second = manager.writeClipboard("value");

        manager.onDetach(mock(DetachEvent.class));
        read.success("late");
        write.success(true);

        assertTrue(first.isCompletedExceptionally());
        assertTrue(second.isCompletedExceptionally());
    }

    private ClipboardManagerImpl manager(long timeout) {
        var value = spy(new ClipboardManagerImpl(timeout));
        doReturn(Optional.of(ui)).when(value).getUI();
        return value;
    }

    private static final class BrowserResult<T> {
        private SerializableConsumer<T> success;
        private SerializableConsumer<String> failure;

        PendingJavaScriptResult pending(Class<T> type) {
            var pending = mock(PendingJavaScriptResult.class);
            doAnswer(invocation -> {
                success = invocation.getArgument(1);
                failure = invocation.getArgument(2);
                return null;
            }).when(pending).then(eq(type), any(), any());
            return pending;
        }

        void success(T value) {
            success.accept(value);
        }

        void failure(String value) {
            failure.accept(value);
        }
    }
}
