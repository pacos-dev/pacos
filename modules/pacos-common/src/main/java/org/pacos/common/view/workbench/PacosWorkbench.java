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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
 * Prefer the owner-bound persisted factory in managed desktop windows. Standalone instances
 * require explicit disposal. Layout changes are synchronous and events describe committed
 * local transitions, not successful persistence.
 *
 * @param <C> plugin-owned selection/context type; use Void for workspace-only views
 */
public final class PacosWorkbench<C> extends Div {

    private static final Logger LOG = LoggerFactory.getLogger(PacosWorkbench.class);

    private enum Lifecycle {
        ACTIVE, DISPOSING, DISPOSED
    }

    private final transient WorkbenchLayoutModel model;
    private final transient WorkbenchViewRegistry<C> registry;
    private final transient WorkbenchEventPublisher events = new WorkbenchEventPublisher();
    private final transient WorkbenchMenu menu;
    private final WorkbenchContentLayout content;
    private transient WorkbenchState state;
    private Lifecycle lifecycle = Lifecycle.ACTIVE;
    private boolean captureDuringDisposal;
    private transient WorkbenchPreferenceBinding preferences;
    private boolean transitioning;
    private Registration ownerRegistration;
    private UserSession owningSession;

    /**
     * Creates a non-persisted standard workbench using the plugin defaults.
     *
     * @param definition standard layout definition
     * @param views presentation registrations matching the definition IDs
     */
    public PacosWorkbench(WorkbenchDefinition definition, List<WorkbenchView<C>> views) {
        this(definition, views, null, null, null);
    }

    /**
     * Creates a workbench using reconciled preferences and optional fixed center content.
     * Extended layouts require a center; standard layouts do not accept one.
     * This constructor does not bind persistence or a window owner.
     *
     * @param definition layout definition
     * @param registrations exactly one presentation registration per view ID
     * @param savedState optional saved layout, reconciled against the definition
     * @param center unparented fixed center for extended topology, otherwise null
     * @param initialContext initial selection context, possibly null
     */
    public PacosWorkbench(WorkbenchDefinition definition, List<WorkbenchView<C>> registrations,
            WorkbenchState savedState, Component center, C initialContext) {
        this(definition, registrations, savedState, center, initialContext, null);
    }

    private PacosWorkbench(WorkbenchDefinition definition, List<WorkbenchView<C>> registrations,
            WorkbenchState savedState, Component center, C initialContext,
            WorkbenchStateStore store) {
        Objects.requireNonNull(definition, "definition");
        model = new WorkbenchLayoutModel(definition);
        WorkbenchViewPreferences viewPreferences = store == null ? null
                : new WorkbenchViewPreferences(definition.key(), store, this::canAccessViewPreferences);
        registry = new WorkbenchViewRegistry<>(definition, registrations, center, initialContext,
                viewPreferences, this::isActive);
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
     * Bind the result to a window or explicitly dispose it when no longer needed.
     *
     * @param definition layout definition
     * @param views presentation registrations matching the definition IDs
     * @param store injected platform preference SPI
     * @param center unparented fixed center for extended topology, otherwise null
     * @param initialContext initial selection context, possibly null
     * @param <C> plugin context type
     * @return workbench with reconciled preferences
     */
    public static <C> PacosWorkbench<C> persisted(WorkbenchDefinition definition,
            List<WorkbenchView<C>> views, WorkbenchStateStore store, Component center, C initialContext) {
        UserSession owner = currentSession();
        if (owner != null && owner.getUser() != null && owner.getUser().isGuestSession()) {
            return new PacosWorkbench<>(definition, views, null, center, initialContext);
        }
        WorkbenchPreferenceBinding binding = new WorkbenchPreferenceBinding(definition.key(), store);
        PacosWorkbench<C> workbench = new PacosWorkbench<>(definition, views,
                binding.load(), center, initialContext, store);
        workbench.preferences = binding;
        workbench.owningSession = owner;
        return workbench;
    }

    /**
     * Creates a persisted workbench and binds its teardown to the owning window.
     * Use this factory during managed window construction, under the owning session lock.
     *
     * @param owner managed desktop window
     * @param definition layout definition
     * @param views presentation registrations matching the definition IDs
     * @param store injected platform preference SPI
     * @param center unparented fixed center for extended topology, otherwise null
     * @param initialContext initial selection context, possibly null
     * @param <C> plugin context type
     * @return owner-bound workbench
     */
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
     *
     * @param owner managed desktop window
     * @throws IllegalStateException if already bound, closed or transitioning
     */
    public void bindToWindow(DesktopWindow owner) {
        requireOpen();
        if (ownerRegistration != null) {
            throw new IllegalStateException("Workbench already has a window owner");
        }
        ownerRegistration = Objects.requireNonNull(owner, "owner").addCloseAction(this::dispose);
    }

    /** @return current immutable local layout, independent of persistence success */
    public WorkbenchState state() {
        return state;
    }

    /**
     * Registers a window-local listener for completed layout transitions.
     * Listener-generated events are delivered in FIFO order after the preceding event.
     * No-op changes do not emit events; disposal releases registrations.
     *
     * @param listener callback invoked under the owning UI lock
     * @return removable subscription
     */
    public Registration addWorkbenchListener(Consumer<WorkbenchEvent> listener) {
        requireOpen();
        return events.add(listener);
    }

    /**
     * Shows the registered view, replacing the visible view at its position.
     * Hidden materialized components are retained for reuse.
     *
     * @param id registered view identifier
     * @throws IllegalArgumentException if the view is unknown
     */
    public void activateView(String id) {
        requireOpen();
        apply(model.activate(state, id), WorkbenchEvent.Kind.ACTIVATED, id, null);
    }

    /**
     * Hides the view without changing its placement or disposing domain resources.
     * An opted-in materialized view is checkpointed when it leaves the visible layout.
     *
     * @param id registered view identifier
     * @throws IllegalArgumentException if the view is unknown
     */
    public void hideView(String id) {
        requireOpen();
        apply(model.close(state, id), WorkbenchEvent.Kind.HIDDEN, id, null);
    }

    /**
     * Activates a hidden view or hides the currently active view.
     *
     * @param id registered view identifier
     */
    public void toggleView(String id) {
        requireOpen();
        WorkbenchState next = model.toggle(state, id);
        WorkbenchEvent.Kind kind = next.activeViews().containsValue(id)
                ? WorkbenchEvent.Kind.ACTIVATED : WorkbenchEvent.Kind.HIDDEN;
        apply(next, kind, id, null);
    }

    /**
     * Moves a view to an allowed region and final zero-based index after source removal.
     * An index beyond the destination size appends. A visible view replaces the visible
     * view at its destination; a hidden view remains hidden.
     *
     * @param id registered view identifier
     * @param destination allowed dock position
     * @param finalIndex nonnegative index in the final destination order
     * @throws IllegalArgumentException for unknown views, forbidden destinations or negative indices
     */
    public void moveView(String id, WorkbenchPosition destination, int finalIndex) {
        requireOpen();
        apply(model.move(state, id, destination, finalIndex), WorkbenchEvent.Kind.MOVED, id, null);
    }

    /**
     * Changes a native splitter's stored primary-component proportion.
     *
     * @param splitter splitter supported by the selected topology
     * @param position finite percentage strictly between 0 and 100
     * @throws IllegalArgumentException if the splitter or value is invalid
     */
    public void resize(WorkbenchSplitter splitter, double position) {
        requireOpen();
        apply(model.resize(state, splitter, position), WorkbenchEvent.Kind.RESIZED, null, splitter);
    }

    /**
     * Restores plugin-defined docking defaults and resets the stored layout when possible.
     * Does not delete independent view preferences or domain documents.
     */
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
     *
     * @param position supported rail group
     * @param action unparented plugin-owned component, not a registered view
     * @return removable action registration
     * @throws IllegalArgumentException for an unsupported position or already owned component
     */
    public Registration addRailAction(WorkbenchPosition position, Component action) {
        requireOpen();
        if (registry.owns(Objects.requireNonNull(action))) {
            throw new IllegalArgumentException("View content cannot be a fixed rail action");
        }
        return callTransition(() -> menu.addRailAction(Objects.requireNonNull(position), action));
    }

    /**
     * Explicit checkpoint for an instantiated view, without changing layout preferences.
     * No operation is performed for an unmaterialized or non-opt-in view.
     *
     * @param id registered view identifier
     * @throws IllegalArgumentException if the view is unknown
     */
    public void saveViewState(String id) {
        requireOpen();
        runTransition(() -> registry.checkpoint(id));
    }

    /**
     * Resets an opted-in materialized view; leaves docking and other views untouched.
     * Requires plugin-provided defaults and a successfully loaded revision. A stale
     * revision cannot erase another window's preferences.
     *
     * @param id registered view identifier
     * @return true if the preference reset and default restoration succeeded
     * @throws IllegalArgumentException if the view is unknown
     */
    public boolean resetViewState(String id) {
        requireOpen();
        return callTransition(() -> registry.resetPreferences(id));
    }

    /**
     * Changes context without modifying docking preferences. Checkpoints outgoing
     * contextual views and resolves new visible components; workspace views are retained.
     * Equal contexts do not trigger rebinding.
     *
     * @param nextContext plugin-owned selection context, possibly null
     */
    public void setContext(C nextContext) {
        requireOpen();
        runTransition(() -> {
            if (!registry.hasContext(nextContext) && isActive()) {
                registry.changeContext(state, nextContext, content);
            }
        });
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
            if (!isActive()) {
                return;
            }
            registry.render(next, content);
            if (!isActive()) {
                return;
            }
            state = next;
            menu.render(state);
            if (isActive() && preferences != null) {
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
            if (lifecycle == Lifecycle.DISPOSING) {
                finishDisposal(false);
            }
        }
    }

    /**
     * Definitive, idempotent window teardown. Checkpoints instantiated view preferences
     * only for the original session, removes subscriptions and releases component references.
     * Temporary detach, hide and minimize are not disposal. The plugin remains responsible
     * for domain resource cleanup; invoke disposal before destroying resources needed by
     * preference capture. A request from a transition callback immediately stops further
     * work and defers structural cleanup to that transition's finally block. Deferred
     * cleanup skips fresh preference captures because the owner may have closed its resources.
     */
    public void dispose() {
        if (!isActive()) {
            return;
        }
        lifecycle = Lifecycle.DISPOSING;
        events.dispose();
        if (!transitioning) {
            finishDisposal(true);
        }
    }

    /** Releases independent resources even if a component detach callback fails. */
    private void finishDisposal(boolean capture) {
        captureDuringDisposal = capture && isOwningSession();
        try {
            Registration registration = ownerRegistration;
            ownerRegistration = null;
            if (registration != null) {
                cleanup(registration::remove);
            }
            cleanup(() -> registry.dispose(captureDuringDisposal));
            captureDuringDisposal = false;
            owningSession = null;
            preferences = null;
            cleanup(content::clear);
            cleanup(menu::clear);
            cleanup(this::removeAll);
        } finally {
            captureDuringDisposal = false;
            lifecycle = Lifecycle.DISPOSED;
        }
    }

    private static void cleanup(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            LOG.warn("Workbench resource cleanup failed", exception);
        }
    }

    private boolean isActive() {
        return lifecycle == Lifecycle.ACTIVE;
    }

    private boolean canAccessViewPreferences() {
        return (isActive() || captureDuringDisposal) && isOwningSession();
    }

    private static UserSession currentSession() {
        return VaadinSession.getCurrent() == null ? null : UserSession.getCurrent();
    }

    private boolean isOwningSession() {
        return owningSession == null || owningSession == currentSession();
    }

    private void requireOpen() {
        if (!isActive()) {
            throw new IllegalStateException("Workbench is closing or disposed");
        }
        if (!isOwningSession()) {
            throw new IllegalStateException("Workbench belongs to an expired user session");
        }
        if (transitioning) {
            throw new IllegalStateException("A workbench transition is already in progress");
        }
    }
}
