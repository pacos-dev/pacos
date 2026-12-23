package org.pacos.base.window;

import com.vaadin.flow.component.ClientCallable;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.ShortcutEventListener;
import com.vaadin.flow.component.ShortcutRegistration;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.dialog.DialogVariant;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.shared.Registration;
import java.io.Serial;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.exception.PacosException;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.VerticalLayoutUtils;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.base.window.config.impl.WarningWindowConfig;
import org.pacos.base.window.event.OnConfirmEvent;
import org.pacos.base.window.shortcut.Shortcut;
import org.pacos.base.window.shortcut.ShortcutSequence;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.theme.PacosButtonVariant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Base managed desktop window with explicit ownership of child windows,
 * close actions and shortcut registrations. Temporary UI detachment does not
 * end the logical window lifetime.
 */
@Route(registerAtStartup = false)
public abstract class DesktopWindow extends Dialog {

    @Serial
    private static final long serialVersionUID = 1L;
    private static final Logger LOG = LoggerFactory.getLogger(DesktopWindow.class);

    private final transient WindowConfig moduleConfig;
    private final transient ExpandFunction expandInfo;

    protected final transient UISystem uiSystem;
    private final WindowHeader header;

    private final List<DesktopWindow> childWindow = new ArrayList<>();
    private final VerticalLayout content;
    private DesktopWindow parentWindow;
    private final List<Runnable> closeActions = new ArrayList<>();
    private boolean definitivelyClosed;

    private final AtomicReference<UI> ui = new AtomicReference<>();
    protected UserSession session;

    protected DesktopWindow(WindowConfig moduleConfig) {
        this(moduleConfig, configureLayout());
    }

    private static VerticalLayout configureLayout() {
        VerticalLayout layout = new VerticalLayout();
        return VerticalLayoutUtils.configure(layout);
    }

    protected DesktopWindow(WindowConfig moduleConfig, VerticalLayout content) {
        super();
        if (content == null) {
            throw new PacosException("Window content can't be null");
        }
        this.content = content;
        this.uiSystem = UserSession.getCurrent().getUISystem();
        this.expandInfo = new ExpandFunction(false, "1000px", "500px", this);
        this.expandInfo.modify();
        this.moduleConfig = moduleConfig;
        this.session = UserSession.getCurrent();
        this.addClassName("app-window");
        this.addThemeName("app-dialog");
        String id = "dlg-" + UUID.randomUUID();
        setId(id);
        setDraggable(true);
        setResizable(true);
        setModality(ModalityMode.MODELESS);
        setCloseOnOutsideClick(false);
        setCloseOnEsc(false);
        addThemeVariants(DialogVariant.LUMO_NO_PADDING);

        super.add(content);

        this.header = new WindowHeader(moduleConfig.title(), this, uiSystem);
        getHeader().removeAll();
        getHeader().add(header);

        String title = moduleConfig.title();
        DialogJS.enableResizingOnHeaderDblClick(this);
        DialogJS.constrainToWorkspace(this);

        addAttachListener(event -> {
            restoreUiOwner(event.getUI());
            moduleConfig.stylesheets().forEach(event.getUI().getPage()::addStyleSheet);
        });
        ui.set(UI.getCurrent());
        addOpenedChangeListener(e->monitorWindowOnFront(e.isOpened()));

        LOG.debug("Window initialized: {} by {}", title, this.session.getUser());
    }

    protected void monitorWindowOnFront(boolean opened) {
        if (opened) {
            DialogJS.monitorWindowOnFront(this);
        } else {
            DialogJS.cleanUpWindowOnFront(this);
        }
    }

    /**
     * Add components to window content
     */
    @Override
    public void add(Component... components) {
        Arrays.stream(components).forEach(content::add);
    }

    public WindowConfig getConfig() {
        return moduleConfig;
    }

    public void setPosition(String left, String top) {
        super.setTop(top);
        super.setLeft(left);
    }

    public WindowHeader getWindowHeader() {
        return header;
    }

    public void moveToFront() {
        DialogJS.moveToFront(this);
    }

    /**
     * Called by client when dbl click event on window header detected
     */
    @ClientCallable
    public void onHeaderDoubleClick() {
        getWindowHeader().onHeaderDblClick();
    }

    /**
     * Called by client when window is on top
     */
    @ClientCallable
    public void markWindowOnTop() {
        uiSystem.notify(ModuleEvent.ACTIVE_WINDOW,this);
    }

    /** Opens or reuses a managed modal and registers it for shutdown with this window. */
    public DesktopWindow addWindow(ModalWindowConfig config) {
        DesktopWindow child = uiSystem.getWindowManager().showModalWindow(config);
        registerChildWindow(child);
        return child;
    }

    /** Opens a warning and registers it for shutdown with this window. */
    public void addWarningModal(WarningWindowConfig config) {
        registerChildWindow(uiSystem.getWindowManager().showWarningWindow(config));
    }

    private void registerChildWindow(DesktopWindow child) {
        // A single-instance configuration may return an already registered window.
        if (child.parentWindow == this) {
            return;
        }
        child.detachFromParentWindow();
        childWindow.add(child);
        child.parentWindow = this;
    }

    private void detachFromParentWindow() {
        if (parentWindow != null) {
            parentWindow.childWindow.remove(this);
            parentWindow = null;
        }
    }

    /**
     * Window will be minimized and stored in the background for future use by user
     */
    public void minimize() {
        super.close();
    }

    /**
     * Ends the logical window lifetime and releases owned resources.
     * During session destruction the attached UI may no longer have a session;
     * in that case Vaadin dialog operations are skipped, but child shutdown
     * notifications and shortcut cleanup still run.
     */
    @Override
    public void close() {
        disposeWindowResources();
        detachFromParentWindow();
        try {
            if (getUI().map(attachedUi -> attachedUi.getSession() != null).orElse(true)) {
                super.close();
                getElement().removeFromTree();
            }
        } finally {
            List<DesktopWindow> clonedChildList = new ArrayList<>(childWindow);
            childWindow.clear();
            try {
                clonedChildList.forEach(ch -> uiSystem.notify(ModuleEvent.MODULE_SHUTDOWN, ch));
            } finally {
                uiSystem.getShortcutManager().unregisterAll(this);
            }
        }
    }

    /**
     * Registers cleanup after close acceptance, but not on minimize or temporary detach.
     * Each action executes once, even when another action fails.
     */
    public Registration addCloseAction(Runnable action) {
        Objects.requireNonNull(action, "action");
        if (definitivelyClosed) {
            throw new IllegalStateException("Window is already closed");
        }
        closeActions.add(action);
        return Registration.once(() -> closeActions.remove(action));
    }

    /** Releases registered resources even if an overriding close method fails. */
    public final void disposeWindowResources() {
        if (definitivelyClosed) {
            return;
        }
        definitivelyClosed = true;
        List<Runnable> actions = List.copyOf(closeActions);
        closeActions.clear();
        for (Runnable action : actions) {
            try {
                action.run();
            } catch (RuntimeException exception) {
                LOG.warn("Window resource cleanup failed", exception);
            }
        }
    }

    /**
     * Once triggered, window will be closed by window manager.
     * Active icon will be removed from menu bar
     */
    public void shutDown() {
        uiSystem.notify(ModuleEvent.MODULE_SHUTDOWN, this);
    }

    /**
     * The window will be closed when the user presses [Esc]
     */
    public void allowCloseOnEsc() {
        setCloseOnEsc(true);
        addDialogCloseActionListener(e -> uiSystem.notify(ModuleEvent.MODULE_SHUTDOWN, this));
    }

    /**
     * The window will be closed when the user click outside the window
     */
    public void allowCloseOnOutsideClick() {
        setCloseOnOutsideClick(true);
        addDialogCloseActionListener(e -> uiSystem.notify(ModuleEvent.MODULE_SHUTDOWN, this));
    }

    public VerticalLayout getContent() {
        return content;
    }

    @Override
    public String toString() {
        return "DesktopWindow{\"" + moduleConfig.title() + "\"}";
    }

    /**
     * register event listener for shortcut typed by the user on UI
     *
     * @param shortcutType          already defined shortcut
     * @param shortcutEventListener listener that will be triggered after event detected
     */
    protected ShortcutRegistration registerShortcut(ShortcutType shortcutType,
            ShortcutEventListener shortcutEventListener) {
        return uiSystem.getShortcutManager().registerShortcutSequences(this, shortcutType.getSequences(),
                shortcutEventListener);
    }

    /**
     * register event listener for shortcut typed by the user on UI
     *
     * @param shortcut              any shortcut
     * @param shortcutEventListener listener that will be triggered after event detected
     */
    protected ShortcutRegistration registerShortcut(Shortcut shortcut, ShortcutEventListener shortcutEventListener) {
        return uiSystem.getShortcutManager().registerShortcut(this, shortcut, shortcutEventListener);
    }

    /**
     * Register a multi-step shortcut sequence. The returned registration removes all steps and
     * platform alternatives together.
     */
    protected Registration registerShortcut(ShortcutSequence sequence,
            ShortcutEventListener shortcutEventListener) {
        return uiSystem.getShortcutManager().registerShortcutSequence(this, sequence, shortcutEventListener);
    }

    /**
     * Set window size in PIXEL
     */
    protected void setSize(int width, int height) {
        setWidth(width, Unit.PIXELS);
        setHeight(height, Unit.PIXELS);
    }

    /**
     * Helper methods to add a Cancel button to the window footer
     */
    void withCancelFooterBtn() {
        Button cancelBtn = new Button("Cancel", e -> uiSystem.notify(ModuleEvent.MODULE_SHUTDOWN, this));
        cancelBtn.addThemeName(PacosButtonVariant.NEUTRAL.getVariantName());
        getFooter().add(cancelBtn);
    }

    /**
     * Helper methods to add a Confirmation button to the window footer
     *
     * @return created confirm button
     */
    Button withConfirmationFooterBtn(OnConfirmEvent event) {
        Button buttonUtils = new Button("Ok", e -> {
            if (event.confirm()) {
                uiSystem.notify(ModuleEvent.MODULE_SHUTDOWN, this);
            }
        });
        buttonUtils.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        buttonUtils.addClickShortcut(Key.ENTER);
        buttonUtils.addClickShortcut(Key.NUMPAD_ENTER);
        getFooter().add(buttonUtils);
        return buttonUtils;
    }

    /** Updates the owner of a preserved window, including windows outside the component tree. */
    public final void restoreUiOwner(UI owner) {
        ui.set(Objects.requireNonNull(owner));
    }

    /** Executes against the current window owner, including after a desktop refresh. */
    public final void executeOnOwnerUi(Runnable command) {
        Objects.requireNonNull(command, "command");
        UI owner = Objects.requireNonNull(getUi(), "Window has no owning UI");
        if (UI.getCurrent() == owner && owner.getSession() != null && owner.getSession().hasLock()) {
            command.run();
        } else {
            scheduleOnOwnerUi(command);
        }
    }

    /** Queues work even when the caller already holds the owning UI lock. */
    public final void scheduleOnOwnerUi(Runnable command) {
        Objects.requireNonNull(command, "command");
        UI owner = Objects.requireNonNull(getUi(), "Window has no owning UI");
        owner.access(() -> {
            if (getUi() == owner) {
                command.run();
            } else {
                executeOnOwnerUi(command);
            }
        });
    }

    public UI getUi() {
        return ui.get();
    }

    ExpandFunction getExpandInfo() {
        return expandInfo;
    }

    DesktopWindow getParentWindow() {
        return parentWindow;
    }

    List<DesktopWindow> getChildWindow() {
        return childWindow;
    }

}
