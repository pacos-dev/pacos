package org.pacos.base.window.manager;

import java.io.Serializable;
import java.util.concurrent.CompletableFuture;

/**
 * Asynchronous access to the owning UI's browser clipboard.
 * Invoke from a user-initiated UI command. Browser security and permission
 * rules still apply. Never wait for completion while holding the UI lock;
 * use the owning UI's access method for subsequent UI changes.
 */
public interface ClipboardManager extends Serializable {

    /**
     * Reads text from the clipboard, subject to the 2000-character inbound limit.
     * Completes exceptionally on denial, timeout or loss of the owning UI.
     */
    CompletableFuture<String> readClipboard();

    /**
     * Writes literal text, without applying the inbound read limit.
     * Completes normally only after the browser confirms the write, or
     * exceptionally on denial, timeout or loss of the owning UI.
     * Clipboard contents are not logged. The caller owns any success notification.
     *
     * @param value non-null text to copy
     * @return completion of the browser operation, not merely its dispatch
     */
    CompletableFuture<Void> writeClipboard(String value);
}
