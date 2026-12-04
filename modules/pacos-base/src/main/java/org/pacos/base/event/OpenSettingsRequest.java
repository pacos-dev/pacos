package org.pacos.base.event;

import java.io.Serializable;
import org.pacos.base.window.DesktopWindow;

/** Requests navigation to a settings page and optionally closes the originating window before opening Settings after validation. */
public record OpenSettingsRequest(String tabId, DesktopWindow source) implements Serializable {

    public OpenSettingsRequest(String tabId) {
        this(tabId, null);
    }

    public OpenSettingsRequest {
        if (tabId == null || tabId.isBlank()) {
            throw new IllegalArgumentException("Settings tab identifier must not be blank");
        }
    }
}
