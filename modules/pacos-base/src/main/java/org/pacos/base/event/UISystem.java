package org.pacos.base.event;

import java.io.Serializable;
import java.util.Objects;
import java.util.function.IntSupplier;

import org.pacos.base.component.tab.EditorTabLimit;

import org.pacos.base.session.UserSession;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.manager.ApplicationManager;
import org.pacos.base.window.manager.ClipboardManager;
import org.pacos.base.window.manager.DownloadManager;
import org.pacos.base.window.manager.ShortcutManager;
import org.pacos.base.window.manager.VariableManager;
import org.pacos.base.window.manager.WindowManager;

/**
 * Provides access to basic system functionality and communication between different part of the system
 */
public class UISystem extends SystemEvent<EventType> implements Serializable {
    private final VariableManager variableManager;
    private final WindowManager windowManager;
    private final ApplicationManager applicationManager;
    private final ShortcutManager shortcutManager;
    private final DownloadManager downloadManager;
    private final ClipboardManager clipboardManager;
    private final transient IntSupplier editorTabLimit;

    public UISystem(DownloadManager downloadLink,
                    VariableManager variableManager,
                    WindowManager windowManager,
                    ApplicationManager applicationManager,
                    ShortcutManager shortcutManager,
                    ClipboardManager clipboardManager) {
        this(downloadLink, variableManager, windowManager, applicationManager, shortcutManager,
                clipboardManager, () -> EditorTabLimit.DEFAULT);
    }

    public UISystem(DownloadManager downloadLink, VariableManager variableManager,
                    WindowManager windowManager, ApplicationManager applicationManager,
                    ShortcutManager shortcutManager, ClipboardManager clipboardManager,
                    IntSupplier editorTabLimit) {
        this.editorTabLimit = Objects.requireNonNull(editorTabLimit, "editorTabLimit");
        this.downloadManager = downloadLink;
        this.variableManager = variableManager;
        this.windowManager = windowManager;
        this.applicationManager = applicationManager;
        this.shortcutManager = shortcutManager;
        this.clipboardManager = clipboardManager;
    }


    /** Reads the current system limit; no workspace or plugin references are stored here. */
    public int getEditorTabLimit() {
        return editorTabLimit == null ? EditorTabLimit.DEFAULT
                : EditorTabLimit.normalize(editorTabLimit.getAsInt());
    }

    /** Requests navigation to a settings page in this UI. */
    public void openSettings(String tabId) {
        notify(ModuleEvent.OPEN_SETTINGS, new OpenSettingsRequest(tabId));
    }

    /** Requests navigation and closes the originating window after target validation and before opening Settings. */
    public void openSettings(String tabId, DesktopWindow source) {
        notify(ModuleEvent.OPEN_SETTINGS, new OpenSettingsRequest(tabId, source));
    }

    public VariableManager getVariableManager() {
        return variableManager;
    }

    public WindowManager getWindowManager() {
        return windowManager;
    }

    public ApplicationManager getApplicationManager() {
        return applicationManager;
    }

    public ShortcutManager getShortcutManager() {
        return shortcutManager;
    }

    public DownloadManager getDownloadManager() {
        return downloadManager;
    }

    public ClipboardManager getClipboardManager() {
        return clipboardManager;
    }

    /**
     * Static access to current UISystem instance assigned to userSession
     */
    public static UISystem getCurrent() {
        return UserSession.getCurrent().getUISystem();
    }
}
