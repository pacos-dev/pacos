package org.pacos.common.view.workbench;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.server.VaadinSession;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchEvent;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchSplitter;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.session.UserSession;

/**
 * Window-owned workbench with independent plugin-defined views and layout preferences.
 * Invoke operations under the owning UI lock. Hiding or moving a view does not close
 * its documents or release domain resources. The consumer owns definitive domain cleanup.
 */
public final class PacosWorkbench<C> extends Div {

    private final WorkbenchLayoutModel model;
    private final WorkbenchViewRegistry<C> registry;
    private final WorkbenchEventPublisher events = new WorkbenchEventPublisher();
    private final WorkbenchMenu menu;
    private final WorkbenchContentLayout content;
    private WorkbenchState state;
    private boolean disposed;
    private WorkbenchPreferenceBinding preferences;
    private boolean transitioning;
    private Registration ownerRegistration;
    private UserSession owningSession;

    public PacosWorkbench(WorkbenchDefinition definition, List<WorkbenchView<C>> views) {
        this(definition, views, null, null, null);
    }

    /**
     * Creates a workbench using reconciled preferences and optional fixed center content.
     * Extended layouts require a center; standard layouts do not accept one.
     */
    public PacosWorkbench(WorkbenchDefinition definition, List<WorkbenchView<C>> registrations,
            WorkbenchState savedState, Component center, C initialContext) {
        this(definition, registrations, savedState, center, initialContext, null);
    }

    private PacosWorkbench(WorkbenchDefinition definition, List<WorkbenchView<C>> registrations,
            WorkbenchState savedState, Component center, C initialContext,
            WorkbenchViewPreferences viewPreferences) {
        Objects.requireNonNull(definition, "definition");
        model = new WorkbenchLayoutModel(definition);
        registry = new WorkbenchViewRegistry<>(definition, registrations, center, initialContext, viewPreferences);
        state = model.restore(savedState);
        menu = new WorkbenchMenu(definition, registry.registrations(), state, this::toggleView,
                move -> moveView(move.id(), move.destination(), move.index()), this::resetLayout);
        content = new WorkbenchContentLayout(definition.topology(), center, this::resize);
        HorizontalLayout shell = new HorizontalLayout(menu.leftRail(), content, menu.rightRail());
        shell.setSizeFull();
        shell.setPadding(false);
        shell.setSpacing(false);
        shell.setFlexGrow(1, content);
        shell.addClassName("pacos-workbench-shell");
        setSizeFull();
        addClassName("pacos-workbench");
        add(shell);
        registry.render(state, content);
    }

    /**
     * Creates a workbench with platform-managed preferences. The store resolves the
     * authenticated user; the plugin provides only the layout namespace.
     */
    public static <C> PacosWorkbench<C> persisted(WorkbenchDefinition definition,
            List<WorkbenchView<C>> views, WorkbenchStateStore store, Component center, C initialContext) {
        UserSession owner = currentSession();
        WorkbenchPreferenceBinding binding = new WorkbenchPreferenceBinding(definition.key(), store);
        PacosWorkbench<C> workbench = new PacosWorkbench<>(definition, views,
                binding.load(), center, initialContext,
                new WorkbenchViewPreferences(definition.key(), store));
        workbench.preferences = binding;
        workbench.owningSession = owner;
        return workbench;
    }

    /** Creates a persisted workbench and binds its teardown to the owning window. */
    public static <C> PacosWorkbench<C> persisted(DesktopWindow owner, WorkbenchDefinition definition,
            List<WorkbenchView<C>> views, WorkbenchStateStore store, Component center, C initialContext) {
        Objects.requireNonNull(owner, "owner");
        PacosWorkbench<C> workbench = persisted(definition, views, store, center, initialContext);
        try {
            workbench.bindToWindow(owner);
            return workbench;
        } catch (RuntimeException exception) {
            workbench.dispose();
            throw exception;
        }
    }

    /**
     * Binds definitive teardown to the managed desktop window. Minimize and temporary
     * detach retain the workbench. Call once during window construction.
     */
    public void bindToWindow(DesktopWindow owner) {
        requireOpen();
        if (ownerRegistration != null) {
            throw new IllegalStateException("Workbench already has a window owner");
        }
        ownerRegistration = Objects.requireNonNull(owner, "owner").addCloseAction(this::dispose);
    }

    public WorkbenchState state() {
        return state;
    }

    /** Registers a window-local listener for completed layout transitions. */
    public Registration addWorkbenchListener(Consumer<WorkbenchEvent> listener) {
        requireOpen();
        return events.add(listener);
    }

    public void activateView(String id) {
        requireOpen();
        apply(model.activate(state, id), WorkbenchEvent.Kind.ACTIVATED, id, null);
    }

    public void hideView(String id) {
        requireOpen();
        apply(model.close(state, id), WorkbenchEvent.Kind.HIDDEN, id, null);
    }

    public void toggleView(String id) {
        requireOpen();
        WorkbenchState next = model.toggle(state, id);
        WorkbenchEvent.Kind kind = next.activeViews().containsValue(id)
                ? WorkbenchEvent.Kind.ACTIVATED : WorkbenchEvent.Kind.HIDDEN;
        apply(next, kind, id, null);
    }

    public void moveView(String id, WorkbenchPosition destination, int finalIndex) {
        requireOpen();
        apply(model.move(state, id, destination, finalIndex), WorkbenchEvent.Kind.MOVED, id, null);
    }

    public void resize(WorkbenchSplitter splitter, double position) {
        requireOpen();
        apply(model.resize(state, splitter, position), WorkbenchEvent.Kind.RESIZED, null, splitter);
    }

    public void resetLayout() {
        requireOpen();
        WorkbenchState defaults = model.reset();
        if (state.equals(defaults) && preferences != null) {
            runTransition(preferences::reset);
            return;
        }
        apply(defaults, WorkbenchEvent.Kind.RESET, null, null);
    }

    /**
     * Registers a fixed rail action after the given dock group. Actions remain in
     * registration order and are not views, drag targets or persisted preferences.
     * The returned registration removes only this action.
     */
    public Registration addRailAction(WorkbenchPosition position, Component action) {
        requireOpen();
        if (registry.owns(Objects.requireNonNull(action))) {
            throw new IllegalArgumentException("View content cannot be a fixed rail action");
        }
        return menu.addRailAction(Objects.requireNonNull(position), action);
    }

    /** Explicit checkpoint for an instantiated view, without changing layout preferences. */
    public void saveViewState(String id) {
        requireOpen();
        runTransition(() -> registry.checkpoint(id));
    }

    /** Resets an opted-in materialized view; leaves docking and other views untouched. */
    public boolean resetViewState(String id) {
        requireOpen();
        return callTransition(() -> registry.resetPreferences(id));
    }

    /** Changes context without modifying docking preferences. */
    public void setContext(C nextContext) {
        requireOpen();
        if (!registry.hasContext(nextContext)) {
            runTransition(() -> registry.changeContext(state, nextContext, content));
        }
    }

    private void apply(WorkbenchState next, WorkbenchEvent.Kind kind, String id,
            WorkbenchSplitter splitter) {
        if (state.equals(next)) {
            return;
        }
        WorkbenchState previous = state;
        WorkbenchEvent event = new WorkbenchEvent(kind, id, splitter, previous, next);
        runTransition(() -> {
            registry.checkpointHidden(previous, next);
            registry.render(next, content);
            state = next;
            menu.render(state);
            if (preferences != null) {
                preferences.changed(event);
            }
        });
        events.publish(event);
    }

    private void runTransition(Runnable operation) {
        callTransition(() -> {
            operation.run();
            return null;
        });
    }

    private <T> T callTransition(Supplier<T> operation) {
        if (transitioning) {
            throw new IllegalStateException("A workbench transition is already in progress");
        }
        transitioning = true;
        try {
            return operation.get();
        } finally {
            transitioning = false;
        }
    }

    /** Definitive window teardown; temporary detach and hide are not disposal. */
    public void dispose() {
        if (disposed) {
            return;
        }
        runTransition(() -> {
            disposed = true;
            if (ownerRegistration != null) {
                ownerRegistration.remove();
                ownerRegistration = null;
            }
            events.dispose();
            registry.dispose(isOwningSession());
            owningSession = null;
            content.clear();
            menu.clear();
            preferences = null;
            removeAll();
        });
    }

    private static UserSession currentSession() {
        return VaadinSession.getCurrent() == null ? null : UserSession.getCurrent();
    }

    private boolean isOwningSession() {
        return owningSession == null || owningSession == currentSession();
    }

    private void requireOpen() {
        if (disposed) {
            throw new IllegalStateException("Workbench is disposed");
        }
        if (!isOwningSession()) {
            throw new IllegalStateException("Workbench belongs to an expired user session");
        }
        if (transitioning) {
            throw new IllegalStateException("A workbench transition is already in progress");
        }
    }
}
