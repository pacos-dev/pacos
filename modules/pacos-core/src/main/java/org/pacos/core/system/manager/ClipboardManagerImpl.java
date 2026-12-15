package org.pacos.core.system.manager;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Span;
import org.pacos.base.window.manager.ClipboardManager;

/**
 * UI-owned clipboard bridge. Each invocation has an independent Vaadin
 * promise result so concurrent reads and writes cannot complete each other.
 */
public class ClipboardManagerImpl extends Span implements ClipboardManager {

    private static final int MAX_LENGTH = 2000;
    private static final long DEFAULT_TIMEOUT_MILLIS = 5000;
    private static final String READ_SCRIPT = """
            return navigator.clipboard.readText().then(value => {
                if (value.length > $0) throw new Error('Clipboard content exceeds limit');
                return value;
            });
            """;
    private static final String WRITE_SCRIPT = """
            return navigator.clipboard.writeText($0).then(() => true);
            """;

    private final long timeoutMillis;
    private final transient Set<CompletableFuture<?>> pending = ConcurrentHashMap.newKeySet();

    public ClipboardManagerImpl() {
        this(DEFAULT_TIMEOUT_MILLIS);
    }

    ClipboardManagerImpl(long timeoutMillis) {
        this.timeoutMillis = timeoutMillis;
        getElement().getStyle().set("display", "none");
    }

    @Override
    public CompletableFuture<String> readClipboard() {
        return execute(READ_SCRIPT, String.class, ClipboardManagerImpl::validateRead, MAX_LENGTH);
    }

    @Override
    public CompletableFuture<Void> writeClipboard(String value) {
        if (value == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Clipboard text is required"));
        }
        return execute(WRITE_SCRIPT, Boolean.class, success -> {
            if (!Boolean.TRUE.equals(success)) {
                throw new IllegalStateException("Browser did not confirm the clipboard write");
            }
            return null;
        }, value);
    }

    private static String validateRead(String value) {
        if (value == null || value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Clipboard content exceeds 2000 characters or is invalid");
        }
        return value;
    }

    private <T, R> CompletableFuture<R> execute(String script, Class<T> type,
            Function<T, R> convert, Object... parameters) {
        UI owner = getUI().orElse(null);
        if (owner == null || UI.getCurrent() != owner) {
            return CompletableFuture.failedFuture(new IllegalStateException("Clipboard UI is not available"));
        }
        CompletableFuture<R> result = new CompletableFuture<>();
        pending.add(result);
        result.orTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
                .whenComplete((value, error) -> pending.remove(result));
        try {
            owner.getPage().executeJs(script, parameters).then(type, value -> {
                if (!result.isDone()) {
                    try {
                        result.complete(convert.apply(value));
                    } catch (RuntimeException failure) {
                        result.completeExceptionally(failure);
                    }
                }
            }, error -> result.completeExceptionally(new IllegalStateException("Browser clipboard access failed")));
        } catch (RuntimeException failure) {
            // Do not propagate browser or transport details that could contain copied text.
            result.completeExceptionally(new IllegalStateException("Could not request browser clipboard access"));
        }
        return result;
    }

    @Override
    protected void onDetach(DetachEvent event) {
        pending.forEach(result -> result.completeExceptionally(
                new IllegalStateException("Clipboard UI detached")));
        super.onDetach(event);
    }
}
