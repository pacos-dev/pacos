package org.pacos.common.view.tab;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.shared.Registration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.pacos.base.component.tab.EditorTabEvent;
import org.pacos.base.component.tab.EditorTabEvent.Origin;
import org.pacos.base.component.tab.EditorTabLimit;
import org.pacos.base.component.tab.EditorTabSnapshot;
import org.pacos.base.component.tab.EditorWorkspaceState;
import org.pacos.base.component.tab.TabSheetState;
import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.tab.TabState;
import org.pacos.base.component.tab.document.BatchResult;
import org.pacos.base.component.tab.document.CloseCommitResult;
import org.pacos.base.component.tab.document.CloseContext;
import org.pacos.base.component.tab.document.CloseDecision;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.component.tab.document.SaveResult;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.common.view.action.ActionBar;
import org.pacos.common.view.action.ActionRegistry;
import org.pacos.common.view.action.ComponentAction;
import org.pacos.common.view.tab.EditorTabRegistry.Entry;
import org.pacos.common.view.tab.document.DocumentCommandPipeline;
import org.pacos.common.view.tab.document.DocumentSavePipeline;
import org.pacos.common.view.tab.document.EditorLifecycle;
import org.pacos.theme.PacosSvgIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static java.util.List.copyOf;
import static java.util.List.of;

/** Reusable editor tabs with guarded operations and component-local notifications.
 * All public operations must be called on the owning UI thread.
 */
public final class PacosEditorTabSheet<K> extends Div {

    private static final Logger LOG = LoggerFactory.getLogger(PacosEditorTabSheet.class);
    private static final String COMMIT_PARAMETER = "commit";

    private final TabSheet sheet = new TabSheet();
    private final Div empty = new Div();
    private final Div documentHost = new Div();
    private final Map<Tab, Div> documentPanels = new HashMap<>();
    private final transient EditorTabRegistry<K> entries = new EditorTabRegistry<>();
    private final transient EditorTabRetention<K> retention = new EditorTabRetention<>();
    private final transient IntSupplier tabLimit;
    private transient Predicate<K> retentionProtection = key -> false;
    private final Set<K> committedRemovals = new LinkedHashSet<>();
    private final List<Consumer<EditorTabEvent<K>>> listeners = new ArrayList<>();
    private final List<Consumer<EditorWorkspaceState<K>>> workspaceListeners = new ArrayList<>();
    private transient EditorWorkspaceState<K> workspaceState = new EditorWorkspaceState<>(of());
    private final transient ActionRegistry prefix = new ActionRegistry();
    private final transient ActionRegistry suffix = new ActionRegistry();
    private final transient EditorLifecycle<K> lifecycle;
    private final transient Executor executor;
    private final transient Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirmation;
    private transient Function<CloseContext<K>, CompletionStage<Boolean>> closeCommit =
            context -> CompletableFuture.completedFuture(true);
    private transient Function<List<K>, CompletionStage<Boolean>> orderCommit =
            order -> CompletableFuture.completedFuture(true);
    private transient Supplier<CompletionStage<Boolean>> workspacePrepare = () -> CompletableFuture.completedFuture(true);
    private transient BiFunction<K, K, CompletionStage<Boolean>> selectionCommit =
            (previous, next) -> CompletableFuture.completedFuture(true);
    private transient K selected;
    private transient EditorTabPersistenceBinding<K, ?> persistence;
    private transient Registration persistenceDetach;
    private boolean updating;
    private volatile boolean transitioning;
    private boolean disposed;
    private transient Supplier<? extends EditorDocument<K>> emptyDocumentFactory;
    private final Div emptyActions = new Div();
    private transient Function<EditorDocument<K>, List<ComponentAction>> contextActions = document -> of();

    public enum StandardActionPresentation {
        LABEL, ICON_ONLY, HIDDEN
    }

    public PacosEditorTabSheet(Executor executor,
            Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirmation) {
        this(executor, confirmation, StandardActionPresentation.LABEL);
    }

    /** Configures built-in suffix actions; HIDDEN leaves context menu commands and custom actions available. */
    public PacosEditorTabSheet(Executor executor,
            Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirmation,
            StandardActionPresentation presentation) {
        this(executor, confirmation, presentation, EditorTabRetention::currentLimit);
    }

    PacosEditorTabSheet(Executor executor,
            Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirmation,
            StandardActionPresentation presentation, IntSupplier tabLimit) {
        Objects.requireNonNull(presentation, "presentation");
        this.tabLimit = Objects.requireNonNull(tabLimit, "tabLimit");
        this.executor = Objects.requireNonNull(executor, "executor");
        this.confirmation = Objects.requireNonNull(confirmation, "confirmation");
        lifecycle = new EditorLifecycle<>(executor);
        addClassName("pacos-editor-tabsheet");
        setSizeFull();
        sheet.setWidthFull();
        sheet.addClassName("pacos-editor-headers");
        documentHost.addClassName("pacos-editor-document-host");
        sheet.setPrefixComponent(new ActionBar(prefix, ActionBar.Position.PREFIX));
        sheet.setSuffixComponent(new ActionBar(suffix, ActionBar.Position.SUFFIX));
        sheet.addSelectedChangeListener(event -> {
            if (!updating) {
                K requested = keyOf(event.getSelectedTab());
                if (isBusy()) {
                    return;
                }
                select(requested, event.isFromClient() ? Origin.TAB_HEADER : Origin.PROGRAMMATIC)
                        .thenAccept(accepted -> {
                            if (!Boolean.TRUE.equals(accepted) && !disposed && !isBusy()) {
                                selectHeader(selected);
                            }
                        });
            }
        });
        registerStandardActions(presentation);
        emptyActions.add(new ActionBar(prefix, ActionBar.Position.PREFIX));
        add(emptyActions, empty, sheet, documentHost);
        refresh();
    }

    /** Configures additional document-specific menu actions before opening documents. */
    public void setContextActions(Function<EditorDocument<K>, List<ComponentAction>> actions) {
        if (!entries.isEmpty()) {
            throw new IllegalStateException("Configure context actions before opening documents");
        }
        contextActions = Objects.requireNonNull(actions, "actions");
    }

    /**
     * Enables lifecycle-based persistence and immediately restores the saved state.
     * Configure once on a fresh sheet. Empty capture excludes an ephemeral document.
     * The resolver validates resource access and reconstructs an independent tab.
     */
    public <T> CompletionStage<Boolean> enablePersistence(TabSheetStateStore store,
            TabSheetStateKey key, int schemaVersion, Class<T> dataType,
            BiFunction<K, EditorDocument<K>, Optional<T>> capture,
            BiFunction<String, T, Optional<EditorDocument<K>>> resolver) {
        return enablePersistence(store, key, schemaVersion, dataType, ignored -> {}, capture, resolver);
    }

    /**
     * Enables persistence with a one-time bulk preparation hook and the authoritative
     * registry key at capture time. The preparation hook runs before resolving documents.
     */
    public <T> CompletionStage<Boolean> enablePersistence(TabSheetStateStore store,
            TabSheetStateKey key, int schemaVersion, Class<T> dataType,
            Consumer<List<T>> prepareRestore,
            BiFunction<K, EditorDocument<K>, Optional<T>> capture,
            BiFunction<String, T, Optional<EditorDocument<K>>> resolver) {
        if (disposed || isBusy() || !entries.isEmpty() || persistence != null) {
            throw new IllegalStateException("Configure persistence once on an empty workspace");
        }
        EditorTabPersistenceBinding<K, T> binding = new EditorTabPersistenceBinding<>(
                this, store, key, schemaVersion, dataType,
                new EditorTabPersistenceBinding.Callbacks<>(prepareRestore, capture, resolver));
        persistence = binding;
        persistenceDetach = addDetachListener(event -> checkpointState());
        return binding.restore();
    }

    /** Optional explicit checkpoint; a busy or disposed workspace is not captured. */
    public void checkpointState() {
        if (!disposed && !isBusy() && persistence != null) {
            persistence.checkpoint();
        }
    }

    private void finishPersistence(boolean checkpoint) {
        if (persistence != null) {
            persistence.finish(checkpoint);
        }
    }

    /** Restores an empty workspace, skipping unavailable document IDs. */
    public CompletionStage<Boolean> restore(EditorTabSnapshot<K> snapshot,
            Function<K, Optional<EditorDocument<K>>> resolver) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(resolver, "resolver");
        if (disposed || isBusy() || !entries.isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        return restoreEntries(snapshot.keys().stream().distinct().toList(),
                key -> restoreDocument(key, resolver), snapshot::selectedKey);
    }

    <T> CompletionStage<Boolean> restorePersisted(TabSheetState<T> state,
            BiFunction<String, T, Optional<EditorDocument<K>>> resolver,
            BiConsumer<K, String> restoredTab) {
        if (disposed || isBusy() || !entries.isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        Map<String, K> restoredKeys = new HashMap<>();
        return restoreEntries(state.tabs(),
                tab -> restorePersistedDocument(tab, resolver, restoredTab, restoredKeys),
                () -> restoredKeys.get(state.selectedTabId())).thenApplyAsync(restored -> {
                    if (Boolean.TRUE.equals(restored) && !disposed) {
                        retention.restoreOrder(state.accessOrder().stream()
                                .map(restoredKeys::get).filter(Objects::nonNull).toList(), selected);
                    }
                    return restored;
                }, executor);
    }

    private <T> CompletionStage<Boolean> restorePersistedDocument(TabState<T> tab,
            BiFunction<String, T, Optional<EditorDocument<K>>> resolver,
            BiConsumer<K, String> restoredTab, Map<String, K> restoredKeys) {
        if (disposed) {
            return CompletableFuture.completedFuture(false);
        }
        Optional<EditorDocument<K>> resolved = resolver.apply(tab.tabId(), tab.data());
        if (resolved.isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        EditorDocument<K> document = resolved.orElseThrow();
        K key = Objects.requireNonNull(document.key(), "key");
        if (entries.containsKey(key) || committedRemovals.contains(key)) {
            if (find(key).orElse(null) != document) {
                runCleanup(document::dispose);
            }
            throw new IllegalStateException("Persisted tabs resolved to the same or removed document key");
        }
        return registerPreparedDocument(document, null, Origin.RESTORE).thenApplyAsync(opened -> {
            if (!Boolean.TRUE.equals(opened) || disposed) {
                throw new IllegalStateException("Could not open a resolved persisted document");
            }
            restoredKeys.put(tab.tabId(), key);
            restoredTab.accept(key, tab.tabId());
            return true;
        }, executor);
    }

    private <T> CompletionStage<Boolean> restoreEntries(List<T> items,
            Function<T, CompletionStage<Boolean>> restoreItem, Supplier<K> preferredSelection) {
        transitioning = true;
        refresh();
        CompletionStage<Boolean> preparation = CompletableFuture.completedFuture(true);
        for (T item : items) {
            preparation = preparation.thenComposeAsync(ignored -> restoreItem.apply(item), executor);
        }
        return preparation.handleAsync((ignored, error) -> {
            transitioning = false;
            refresh();
            if (error != null) {
                LOG.warn("Workspace restore interrupted", error);
            }
            return !disposed && error == null;
        }, executor).whenComplete(this::releaseFailedTransition).thenComposeAsync(accepted -> {
            if (disposed) {
                return CompletableFuture.completedFuture(false);
            }
            List<K> restoredKeys = keys();
            K fallback = restoredKeys.isEmpty() ? null : restoredKeys.getLast();
            K preferred = preferredSelection.get();
            K target = entries.containsKey(preferred) ? preferred : fallback;
            return select(target, Origin.RESTORE).thenApply(selectionAccepted -> accepted && selectionAccepted);
        }, executor);
    }


    private CompletionStage<Boolean> restoreDocument(K key,
            Function<K, Optional<EditorDocument<K>>> resolver) {
        if (disposed || committedRemovals.contains(key)) {
            return CompletableFuture.completedFuture(false);
        }
        Optional<EditorDocument<K>> resolved = resolver.apply(key);
        if (resolved.isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        EditorDocument<K> document = resolved.get();
        if (!Objects.equals(key, document.key())) {
            runCleanup(document::dispose);
            return CompletableFuture.completedFuture(false);
        }
        return registerPreparedDocument(document, null, Origin.RESTORE);
    }

    public ActionRegistry prefixActions() {
        return prefix;
    }

    public ActionRegistry suffixActions() {
        return suffix;
    }

    /** Optional default document created after a successful close of the last tab. */
    public void setEmptyDocumentFactory(Supplier<? extends EditorDocument<K>> factory) {
        emptyDocumentFactory = factory;
    }

    public void setEmptyContent(Component content) {
        empty.removeAll();
        if (content != null) {
            empty.add(content);
        }
    }

    /** Configures capture of workspace-owned state before a document operation. */
    public void setWorkspacePrepare(Supplier<CompletionStage<Boolean>> prepare) {
        if (isBusy()) {
            throw new IllegalStateException("Cannot configure a running workspace");
        }
        workspacePrepare = Objects.requireNonNull(prepare, "prepare");
        lifecycle.setWorkspacePrepare(workspacePrepare);
    }

    /** Protects domain-owned resources from automatic eviction, without changing manual close behavior. */
    public void setRetentionProtection(Predicate<K> protection) {
        if (isBusy()) {
            throw new IllegalStateException("Cannot configure a running workspace");
        }
        retentionProtection = Objects.requireNonNull(protection, "protection");
    }

    /** Sets the domain batch commit, executed before any headers are removed. */
    public void setCloseCommit(Function<List<EditorDocument<K>>, CompletionStage<Boolean>> commit) {
        Objects.requireNonNull(commit, COMMIT_PARAMETER);
        setCloseContextCommit(context -> commit.apply(context.documents()));
    }

    /** Sets the decision-aware atomic domain close hook. */
    public void setCloseContextCommit(Function<CloseContext<K>, CompletionStage<Boolean>> commit) {
        if (isBusy()) {
            throw new IllegalStateException("Cannot configure a running workspace");
        }
        closeCommit = Objects.requireNonNull(commit, COMMIT_PARAMETER);
    }

    /** Commits the domain selection before changing the visible tab. Null keys denote no selection. */
    public void setSelectionCommit(BiFunction<K, K, CompletionStage<Boolean>> commit) {
        if (isBusy()) {
            throw new IllegalStateException("Cannot configure a running workspace");
        }
        selectionCommit = Objects.requireNonNull(commit, COMMIT_PARAMETER);
    }

    /** Sets an optional domain order persistence hook. */
    public void setOrderCommit(Function<List<K>, CompletionStage<Boolean>> commit) {
        orderCommit = Objects.requireNonNull(commit, COMMIT_PARAMETER);
    }

    public Registration addEditorListener(Consumer<EditorTabEvent<K>> listener) {
        Objects.requireNonNull(listener, "listener");
        if (disposed) {
            return () -> {};
        }
        Consumer<EditorTabEvent<K>> subscription = listener::accept;
        listeners.add(subscription);
        return () -> listeners.remove(subscription);
    }

    /** Returns the current immutable aggregate of documents requiring a close decision. */
    public EditorWorkspaceState<K> workspaceState() {
        return workspaceState;
    }

    /** Observes aggregate changes, with an immediate initial snapshot. */
    public Registration addWorkspaceStateListener(Consumer<EditorWorkspaceState<K>> listener) {
        Objects.requireNonNull(listener, "listener");
        if (disposed) {
            return () -> {};
        }
        Consumer<EditorWorkspaceState<K>> subscription = listener::accept;
        workspaceListeners.add(subscription);
        runCleanup(() -> subscription.accept(workspaceState));
        return () -> workspaceListeners.remove(subscription);
    }

    public List<K> keys() {
        return entries.keys();
    }

    public Optional<EditorDocument<K>> find(K key) {
        return Optional.ofNullable(entries.get(key)).map(Entry::document);
    }

    public K selectedKey() {
        return selected;
    }

    public boolean isBusy() {
        return transitioning || lifecycle.isBusy();
    }

    /** Opens the supplied document once; subsequent calls select the existing instance. */
    public CompletionStage<Boolean> openOrSelect(EditorDocument<K> document) {
        return openOrSelect(document, null);
    }

    public CompletionStage<Boolean> openOrSelect(EditorDocument<K> document, Component decoration) {
        Objects.requireNonNull(document, "document");
        K key = Objects.requireNonNull(document.key(), "key");
        if (disposed || isBusy()) {
            return CompletableFuture.completedFuture(false);
        }
        if (entries.containsKey(key)) {
            return select(key);
        }
        return admitDocument(() -> document, decoration, document::dispose)
                .exceptionally(error -> {
                    LOG.warn("Could not open editor document", error);
                    return false;
                });
    }

    /**
     * Admits a new document before invoking its factory. The factory runs on the
     * owning UI executor while the workspace is reserved, after clean-only
     * retention succeeds. It is never invoked on refusal, a busy or disposed
     * workspace. Select existing keys with select instead. A factory failure
     * completes the stage exceptionally; a registration or selection refusal
     * returns false. The caller owns rollback of any domain changes made by the
     * factory if registration fails.
     */
    public CompletionStage<Boolean> openNew(Supplier<? extends EditorDocument<K>> factory) {
        Objects.requireNonNull(factory, "factory");
        if (disposed || isBusy()) {
            return CompletableFuture.completedFuture(false);
        }
        return admitDocument(factory, null, () -> {});
    }

    private CompletionStage<Boolean> admitDocument(Supplier<? extends EditorDocument<K>> factory,
            Component decoration, Runnable onRefused) {
        transitioning = true;
        refresh();
        return makeRoomForDocument()
                .handleAsync((available, error) -> retentionAccepted(available, error, onRefused), executor)
                .thenComposeAsync(available -> Boolean.TRUE.equals(available)
                        ? registerAdmittedDocument(factory, decoration, onRefused)
                        : CompletableFuture.completedFuture(null), executor)
                .whenCompleteAsync((key, error) -> {
                    transitioning = false;
                    refresh();
                }, executor)
                .whenComplete(this::releaseFailedTransition)
                .thenComposeAsync(key -> key != null && !disposed ? select(key)
                        : CompletableFuture.completedFuture(false), executor);
    }

    private boolean retentionAccepted(Boolean available, Throwable error, Runnable onRefused) {
        if (error != null) {
            LOG.warn("Could not apply editor tab retention", error);
        }
        if (!disposed && error == null && Boolean.TRUE.equals(available)) {
            return true;
        }
        runCleanup(onRefused);
        if (!disposed) {
            NotificationUtils.info(error == null
                    ? "Open tab limit reached. Save or close existing tabs before opening another document."
                    : "Could not check the open tab limit. Try again.");
        }
        return false;
    }

    private CompletionStage<K> registerAdmittedDocument(Supplier<? extends EditorDocument<K>> factory,
            Component decoration, Runnable onRefused) {
        if (disposed) {
            runCleanup(onRefused);
            return CompletableFuture.completedFuture(null);
        }
        EditorDocument<K> document = Objects.requireNonNull(factory.get(), "document");
        K key = Objects.requireNonNull(document.key(), "key");
        if (entries.containsKey(key)) {
            if (find(key).orElseThrow() != document) {
                runCleanup(document::dispose);
            }
            throw new IllegalArgumentException("Document key is already open; select the existing tab");
        }
        return registerPreparedDocument(document, decoration, Origin.PROGRAMMATIC)
                .thenApply(opened -> Boolean.TRUE.equals(opened) ? key : null);
    }

    private CompletionStage<Boolean> makeRoomForDocument() {
        return CompletableFuture.completedFuture(true).thenComposeAsync(ignored -> {
            int limit = EditorTabLimit.normalize(tabLimit.getAsInt());
            if (keys().size() < limit) {
                return CompletableFuture.completedFuture(!disposed);
            }
            return closeForRetention(keys().size() - limit + 1)
                    .thenApplyAsync(result -> !disposed && keys().size() < limit, executor);
        }, executor);
    }

    private CompletionStage<BatchResult<K>> closeForRetention(int maximum) {
        Origin origin = Origin.PROGRAMMATIC;
        return finish(lifecycle.closeCleanUpTo(documents(retention.oldestFirst()), maximum,
                document -> isLive(document) && !retentionProtection.test(keyOfDocument(document)),
                context -> commitClose(context, origin, false), this::keyOfDocument), origin);
    }

    List<K> accessOrder() {
        return retention.oldestFirst();
    }

    private CompletionStage<Boolean> registerPreparedDocument(EditorDocument<K> document,
            Component decoration, Origin origin) {
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> disposed ? CompletableFuture.completedFuture(false)
                        : document.preOpen(), executor)
                .handleAsync((prepared, error) -> {
                    if (disposed || error != null || !Boolean.TRUE.equals(prepared)) {
                        runCleanup(document::dispose);
                        return false;
                    }
                    try {
                        addDocument(document, decoration, origin);
                    } catch (RuntimeException exception) {
                        runCleanup(document::dispose);
                        LOG.warn("Could not register editor document", exception);
                        return false;
                    }
                    runCleanup(document::postOpen);
                    return true;
                }, executor);
    }

    private void addDocument(EditorDocument<K> document, Component decoration, Origin origin) {
        K key = document.key();
        EditorTabHeader header = new EditorTabHeader(decoration, () -> closeKeys(documentsKey(document), false, Origin.TAB_HEADER));
        header.getElement().addEventListener("click", event -> focusSelectedHeader(keyOfDocument(document)))
                .setFilter("event.button === 0 && event.currentTarget.hasAttribute('selected')");
        Component content = document.content();
        header.refresh(document, isBusy());
        Registration stateListener = document.addChangeListener(() -> {
            if (!disposed && keyOfDocument(document) != null) {
                refresh();
                emit(EditorTabEvent.Kind.STATE_CHANGED, keyOfDocument(document), null, -1, -1, null, Origin.DOCUMENT);
            }
        });
        ContextMenu menu = null;
        boolean registered = false;
        updating = true;
        try {
            menu = configureMenu(document, header);
            entries.put(key, new Entry<>(document, header, stateListener, menu));
            retention.accessed(key);
            registered = true;
            EditorTabReordering.enable(header, (source, target) ->
                    reorder(keyOf(source), keyOf(target), Origin.DRAG_AND_DROP));
            Div panel = new Div();
            panel.addClassName("pacos-editor-document-panel");
            panel.getStyle().set("display", "none");
            if (content != null) {
                panel.add(content);
            }
            documentPanels.put(header, panel);
            documentHost.add(panel);
            sheet.add(header, new Div());
            selectHeader(selected);
            refresh();
        } catch (RuntimeException exception) {
            if (registered) {
                entries.remove(key);
                retention.remove(key);
            }
            runCleanup(stateListener::remove);
            if (menu != null) {
                ContextMenu failedMenu = menu;
                runCleanup(() -> failedMenu.setTarget(null));
                runCleanup(failedMenu::removeAll);
            }
            runCleanup(() -> removeDocumentPanel(header));
            runCleanup(() -> sheet.remove(header));
            runCleanup(() -> selectHeader(selected));
            throw exception;
        } finally {
            updating = false;
        }
        emit(EditorTabEvent.Kind.OPENED, key, null, -1, keys().indexOf(key), null, origin);
    }

    /** Prepares the old editor before committing a selection transition. */
    public CompletionStage<Boolean> select(K key) {
        return select(key, Origin.PROGRAMMATIC);
    }

    CompletionStage<Boolean> select(K key, Origin origin) {
        if (disposed || isBusy() || (key == null && !entries.isEmpty()) || (key != null && !entries.containsKey(key))) {
            return CompletableFuture.completedFuture(false);
        }
        if (Objects.equals(selected, key)) {
            retention.accessed(key);
            return CompletableFuture.completedFuture(true);
        }
        transitioning = true;
        refresh();
        EditorDocument<K> previous = find(selected).orElse(null);
        return EditorTabSelection.execute(previous, selected, key, selectionCommit,
                workspacePrepare, () -> !disposed && (key == null || entries.containsKey(key))
                        && !committedRemovals.contains(key), executor)
                .handleAsync((prepared, error) -> completeSelection(key, origin, prepared, error), executor)
                .whenComplete(this::releaseFailedTransition);
    }

    private void releaseFailedTransition(Object result, Throwable error) {
        if (error != null) {
            transitioning = false;
        }
    }

    private boolean completeSelection(K key, Origin origin, Boolean prepared, Throwable error) {
        transitioning = false;
        boolean accepted = !disposed && error == null && Boolean.TRUE.equals(prepared)
                && (key == null || entries.containsKey(key));
        if (accepted && !committedRemovals.contains(key)) {
            changeSelection(key, origin);
        } else {
            accepted = false;
            selectHeader(selected);
        }
        refresh();
        accepted = accepted && Objects.equals(selected, key);
        if (accepted && origin == Origin.TAB_HEADER) {
            focusSelectedHeader(key);
        }
        return accepted;
    }

    public CompletionStage<BatchResult<K>> save(K key) {
        return save(key, Origin.PROGRAMMATIC);
    }

    public CompletionStage<BatchResult<K>> save(K key, Origin origin) {
        return saveKeys(key == null ? of() : of(key), origin);
    }

    /** Executes an optional domain-owned Save as workflow. */
    public CompletionStage<SaveResult<K>> saveAs(K key) {
        return executeDocumentAction(key, EditorDocument::canSaveAs, EditorDocument::saveAs, Origin.PROGRAMMATIC, true);
    }

    /** Executes an optional domain-owned rename workflow. */
    public CompletionStage<SaveResult<K>> rename(K key) {
        return executeDocumentAction(key, EditorDocument::canRename, EditorDocument::rename, Origin.PROGRAMMATIC, false);
    }

    private CompletionStage<SaveResult<K>> executeDocumentAction(K key,
            Predicate<EditorDocument<K>> allowed,
            Function<EditorDocument<K>, CompletionStage<SaveResult<K>>> operation, Origin origin, boolean saveAction) {
        EditorDocument<K> document = find(key).orElse(null);
        if (disposed || isBusy() || document == null) {
            return CompletableFuture.completedFuture(new SaveResult<>(SaveResult.Status.CANCELLED, null, null));
        }
        if (!allowed.test(document)) {
            return CompletableFuture.completedFuture(new SaveResult<>(SaveResult.Status.PERMISSION_DENIED, null, null));
        }
        transitioning = true;
        refresh();
        Function<EditorDocument<K>, CompletionStage<SaveResult<K>>> command = saveAction
                ? target -> DocumentSavePipeline.execute(target, this::isLive, allowed, operation,
                        result -> reconcileIdentity(target, result, origin), executor)
                : operation;
        return DocumentCommandPipeline.execute(document, workspacePrepare, this::isLive, allowed, command, executor)
                .thenApplyAsync(result -> completeDocumentAction(document, key, result, origin, saveAction), executor)
                .whenComplete(this::releaseFailedTransition);
    }

    private SaveResult<K> completeDocumentAction(EditorDocument<K> document, K key,
            SaveResult<K> result, Origin origin, boolean saveAction) {
        transitioning = false;
        if (!isLive(document)) {
            refresh();
            return result;
        }
        SaveResult<K> outcome = saveAction ? result : reconcileIdentity(document, result, origin);
        refresh();
        emit(EditorTabEvent.Kind.BATCH_COMPLETED, keyOfDocument(document), key, -1, -1,
                new BatchResult<>(batchStatus(outcome), of(new BatchResult.Entry<>(key, outcome))), origin);
        return outcome;
    }

    private BatchResult.Status batchStatus(SaveResult<K> result) {
        if (result.permitsClose()) {
            return BatchResult.Status.COMPLETED;
        }
        return result.status() == SaveResult.Status.CANCELLED
                ? BatchResult.Status.CANCELLED : BatchResult.Status.FAILED;
    }

    public CompletionStage<BatchResult<K>> saveAll() {
        return saveKeys(keys(), Origin.PROGRAMMATIC);
    }

    public CompletionStage<BatchResult<K>> close(K key) {
        return closeKeys(key == null ? of() : of(key));
    }

    public CompletionStage<BatchResult<K>> closeAll() {
        return closeAll(Origin.PROGRAMMATIC);
    }

    public CompletionStage<BatchResult<K>> closeAll(Origin origin) {
        return closeKeys(keys(), false, origin);
    }

    /** Requests final workspace closure without reopening a default document. */
    public CompletionStage<BatchResult<K>> requestWorkspaceClose() {
        return closeKeys(keys(), false, Origin.PROGRAMMATIC, false);
    }

    /** Closes the workspace using an explicit owner decision, without a second prompt. */
    public CompletionStage<BatchResult<K>> requestWorkspaceClose(CloseDecision decision) {
        Objects.requireNonNull(decision, "decision");
        if (decision == CloseDecision.CANCEL) {
            return CompletableFuture.completedFuture(new BatchResult<>(BatchResult.Status.CANCELLED, of()));
        }
        return closeKeys(keys(), false, Origin.PROGRAMMATIC, false,
                documents -> CompletableFuture.completedFuture(decision));
    }

    public CompletionStage<BatchResult<K>> closeOthers(K anchor) {
        return closeKeys(entries.containsKey(anchor)
                ? keys().stream().filter(key -> !Objects.equals(key, anchor)).toList() : of());
    }

    public CompletionStage<BatchResult<K>> closeLeft(K anchor) {
        return closeKeys(EditorTabOrder.left(keys(), anchor));
    }

    public CompletionStage<BatchResult<K>> closeRight(K anchor) {
        return closeKeys(EditorTabOrder.right(keys(), anchor));
    }

    public CompletionStage<BatchResult<K>> closeUnmodified() {
        return closeKeys(unmodifiedKeys(), true);
    }

    private List<K> unmodifiedKeys() {
        return keys().stream().filter(key -> {
            EditorDocument<K> document = entries.get(key).document();
            return document.supportsModification() && !document.state().requiresConfirmation();
        }).toList();
    }

    private boolean supportsCloseUnmodified() {
        return entries.values().stream().anyMatch(entry -> entry.document().supportsModification());
    }

    public EditorTabSnapshot<K> snapshot() {
        return new EditorTabSnapshot<>(keys(), selected);
    }

    /** Replaces a committed document identity without recreating its content. */
    public boolean replaceKey(K previous, K replacement) {
        if (disposed || isBusy()) {
            return false;
        }
        boolean replaced = replaceKeyInternal(previous, replacement, Origin.PROGRAMMATIC);
        if (replaced) {
            refresh();
        }
        return replaced;
    }

    private boolean replaceKeyInternal(K previous, K replacement, Origin origin) {
        if (Objects.equals(previous, replacement)) {
            return entries.containsKey(previous);
        }
        if (!entries.replaceKey(previous, replacement)) {
            return false;
        }
        retention.replace(previous, replacement);
        if (Objects.equals(selected, previous)) {
            selected = replacement;
        }
        if (persistence != null) {
            persistence.replaceKey(previous, replacement);
        }
        emit(EditorTabEvent.Kind.IDENTITY_CHANGED, replacement, previous, -1, -1, null, origin);
        return true;
    }

    /** Moves only the Vaadin header, retaining the live content component. */
    public CompletionStage<Boolean> reorder(K source, K target) {
        return reorder(source, target, Origin.PROGRAMMATIC);
    }

    private CompletionStage<Boolean> reorder(K source, K target, Origin origin) {
        List<K> previous = keys();
        List<K> next = EditorTabOrder.move(previous, source, target);
        if (disposed || isBusy() || next.equals(previous) || !canMoveHeaders(source, target)) {
            return CompletableFuture.completedFuture(false);
        }
        transitioning = true;
        refresh();
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> disposed || !canMoveHeaders(source, target)
                        ? CompletableFuture.completedFuture(false) : orderCommit.apply(next), executor)
                .handleAsync((accepted, error) -> {
                    transitioning = false;
                    boolean moved = !disposed && error == null && Boolean.TRUE.equals(accepted);
                    if (moved) {
                        moved = moveHeader(source, target, previous, next, origin);
                    }
                    refresh();
                    return moved;
                }, executor).whenComplete(this::releaseFailedTransition);
    }

    /**
     * Accepts a domain deletion that has already committed. Busy workspaces reconcile it
     * when the current operation finishes; the return value means accepted, not removed.
     */
    public boolean removeCommittedDocument(K key) {
        if (disposed || key == null || (!isBusy() && !entries.containsKey(key))) {
            return false;
        }
        committedRemovals.add(key);
        refresh();
        return true;
    }

    private void reconcileCommittedRemovals() {
        if (disposed || isBusy() || committedRemovals.isEmpty()) {
            return;
        }
        transitioning = true;
        try {
            while (!committedRemovals.isEmpty()) {
                List<K> removed = copyOf(committedRemovals);
                committedRemovals.clear();
                removeEntries(removed, Origin.DOCUMENT);
            }
        } finally {
            transitioning = false;
        }
    }

    /** Definitive workspace disposal; not invoked on temporary detach. */
    public void dispose() {
        if (disposed) {
            return;
        }
        finishPersistence(!isBusy());
        if (persistenceDetach != null) {
            persistenceDetach.remove();
            persistenceDetach = null;
        }
        persistence = null;
        disposed = true;
        committedRemovals.clear();
        lifecycle.cancelPending();
        listeners.clear();
        removeEntries(keys(), Origin.PROGRAMMATIC);
        refresh();
        workspaceListeners.clear();
    }

    private CompletionStage<BatchResult<K>> saveKeys(List<K> keys, Origin origin) {
        if (disposed || isBusy()) {
            return unavailable();
        }
        return finish(lifecycle.saveAll(documents(keys).stream()
                .filter(EditorDocument::supportsSave).toList(), this::isLive,
                (document, result) -> reconcileIdentity(document, result, origin)), origin);
    }

    private CompletionStage<BatchResult<K>> closeKeys(List<K> keys) {
        return closeKeys(keys, false, Origin.PROGRAMMATIC);
    }

    private CompletionStage<BatchResult<K>> closeKeys(List<K> keys, boolean cleanOnly) {
        return closeKeys(keys, cleanOnly, Origin.PROGRAMMATIC);
    }

    private CompletionStage<BatchResult<K>> closeKeys(List<K> keys, boolean cleanOnly, Origin origin) {
        return closeKeys(keys, cleanOnly, origin, true);
    }

    private CompletionStage<BatchResult<K>> closeKeys(List<K> keys, boolean cleanOnly, Origin origin,
            boolean reopenDefault) {
        return closeKeys(keys, cleanOnly, origin, reopenDefault, confirmation);
    }

    private CompletionStage<BatchResult<K>> closeKeys(List<K> keys, boolean cleanOnly, Origin origin,
            boolean reopenDefault, Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> closeConfirmation) {
        if (disposed || isBusy()) {
            return unavailable();
        }
        List<EditorDocument<K>> targets = documents(keys);
        if (!targets.stream().allMatch(EditorDocument::canClose)) {
            return CompletableFuture.completedFuture(new BatchResult<>(BatchResult.Status.CANCELLED, of()));
        }
        if (targets.isEmpty()) {
            if (!reopenDefault) {
                finishPersistence(true);
            }
            return CompletableFuture.completedFuture(new BatchResult<>(BatchResult.Status.COMPLETED, of()));
        }
        CompletionStage<BatchResult<K>> operation = lifecycle.closeWithOutcome(targets,
                protectedDocuments -> cleanOnly ? CompletableFuture.completedFuture(CloseDecision.CANCEL)
                        : closeConfirmation.apply(protectedDocuments),
                this::isLive,
                context -> commitClose(context, origin, !reopenDefault),
                (document, result) -> reconcileIdentity(document, result, origin), this::keyOfDocument);
        return finish(operation, origin).thenComposeAsync(
                result -> reopenDefaultDocument(result, reopenDefault), executor);
    }

    private CompletionStage<CloseCommitResult> commitClose(CloseContext<K> context, Origin origin,
            boolean workspaceClose) {
        List<K> closing = context.targets().stream().map(CloseContext.Target::key).toList();
        K next = selectionAfterRemoval(keys(), closing);
        CloseContext<K> request = context.withSelection(selected, next, origin);
        if (!request.isCurrent()) {
            return CompletableFuture.completedFuture(CloseCommitResult.rejected());
        }
        return closeCommit.apply(request).thenApplyAsync(committed -> {
            if (!Boolean.TRUE.equals(committed)) {
                return CloseCommitResult.rejected();
            }
            if (disposed) {
                return CloseCommitResult.accepted(of("Workspace disposed after domain close"));
            }
            if (!request.isCurrent()) {
                return CloseCommitResult.accepted(of("Document state changed during close; reconciliation required"));
            }
            if (workspaceClose) {
                finishPersistence(true);
            }
            List<String> warnings = new ArrayList<>(removeEntries(closing, origin));
            K actualSelection = selectionAfterRemoval(keys(), of());
            if (!Objects.equals(request.nextSelection(), actualSelection)) {
                warnings.add("Selection changed during close commit; domain selection reconciliation required");
            }
            return CloseCommitResult.accepted(warnings);
        }, executor);
    }

    private CompletionStage<BatchResult<K>> reopenDefaultDocument(BatchResult<K> result, boolean reopenDefault) {
        if (!reopenDefault || disposed || !entries.isEmpty()
                || (result.status() != BatchResult.Status.COMPLETED
                        && result.status() != BatchResult.Status.COMMITTED_WITH_WARNING) || emptyDocumentFactory == null) {
            return CompletableFuture.completedFuture(result);
        }
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> openOrSelect(
                        Objects.requireNonNull(emptyDocumentFactory.get(), "default document")), executor)
                .handleAsync((opened, error) -> {
                    if (error == null && Boolean.TRUE.equals(opened)) {
                        return result;
                    }
                    List<String> warnings = new ArrayList<>(result.warnings());
                    warnings.add("Default document could not be opened");
                    return new BatchResult<>(BatchResult.Status.COMMITTED_WITH_WARNING, result.entries(), warnings);
                }, executor);
    }

    private boolean isLive(EditorDocument<K> document) {
        K key = keyOfDocument(document);
        return !disposed && key != null && !committedRemovals.contains(key);
    }

    private CompletionStage<BatchResult<K>> unavailable() {
        return CompletableFuture.completedFuture(new BatchResult<>(
                disposed ? BatchResult.Status.STALE : BatchResult.Status.BUSY, of()));
    }

    private CompletionStage<BatchResult<K>> finish(CompletionStage<BatchResult<K>> operation, Origin origin) {
        refresh();
        return operation.thenApplyAsync(result -> {
            if (!disposed) {
                refresh();
                emit(EditorTabEvent.Kind.BATCH_COMPLETED, null, null, -1, -1, result, origin);
            }
            return result;
        }, executor);
    }

    private SaveResult<K> reconcileIdentity(EditorDocument<K> document, SaveResult<K> result, Origin origin) {
        K previous = keyOfDocument(document);
        K replacement = result.replacementKey();
        if (replacement != null && previous != null && !Objects.equals(previous, replacement)
                && !replaceKeyInternal(previous, replacement, origin)) {
            return new SaveResult<>(SaveResult.Status.COMMITTED_WITH_WARNING,
                    "Document committed but replacement identity is already open", null);
        }
        return result;
    }

    private boolean canCloseKeys(List<K> keys) {
        return !keys.isEmpty() && documents(keys).stream().allMatch(EditorDocument::canClose);
    }

    private List<EditorDocument<K>> documents(List<K> keys) {
        return keys.stream().map(entries::get).filter(Objects::nonNull).map(Entry::document).toList();
    }

    private K selectionAfterRemoval(List<K> previous, List<K> closing) {
        List<K> remaining = keys().stream()
                .filter(key -> !closing.contains(key) && !committedRemovals.contains(key))
                .toList();
        return EditorTabOrder.selectionAfterClose(previous, remaining, selected);
    }

    private List<String> removeEntries(List<K> keys, Origin origin) {
        List<String> warnings = new ArrayList<>();
        List<K> previous = keys();
        updating = true;
        try {
            for (K key : keys) {
                Entry<K> entry = entries.remove(key);
                if (entry != null) {
                    retention.remove(key);
                    if (persistence != null) {
                        persistence.forget(key);
                    }
                    releaseEntry(entry, warnings);
                }
            }
        } finally {
            updating = false;
        }
        changeSelection(selectionAfterRemoval(previous, of()), origin);
        keys.stream().filter(previous::contains).forEach(key ->
                emit(EditorTabEvent.Kind.CLOSED, key, null, previous.indexOf(key), -1, null, origin));
        refresh();
        return copyOf(warnings);
    }

    private void releaseEntry(Entry<K> entry, List<String> warnings) {
        runCleanup(entry.registration()::remove, warnings);
        runCleanup(() -> entry.menu().setTarget(null), warnings);
        runCleanup(entry.menu()::removeAll, warnings);
        runCleanup(() -> removeDocumentPanel(entry.header()), warnings);
        runCleanup(() -> sheet.remove(entry.header()), warnings);
        if (!disposed) {
            runCleanup(entry.document()::postClose, warnings);
        }
        runCleanup(entry.document()::dispose, warnings);
    }

    private void runCleanup(Runnable action) {
        runCleanup(action, new ArrayList<>());
    }

    private void runCleanup(Runnable action, List<String> warnings) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            warnings.add(Objects.toString(exception.getMessage(), "Editor lifecycle callback failed"));
            LOG.warn("Editor lifecycle callback failed", exception);
        }
    }

    private void changeSelection(K key, Origin origin) {
        K previous = selected;
        selected = key;
        if (!Objects.equals(previous, key)) {
            retention.accessed(key);
        }
        selectHeader(key);
        showCommittedDocument(key);
        if (!Objects.equals(previous, key)) {
            emit(EditorTabEvent.Kind.SELECTION_CHANGED, key, previous, -1, -1, null, origin);
        }
    }

    void focusSelectedHeader(K key) {
        if (!disposed && !isBusy() && key != null && Objects.equals(selected, key)) {
            find(key).ifPresent(document -> runCleanup(document::focusContent));
        }
    }

    private void removeDocumentPanel(Tab header) {
        Div panel = documentPanels.remove(header);
        if (panel != null) {
            documentHost.remove(panel);
        }
    }

    private void showCommittedDocument(K key) {
        Tab active = key == null ? null : entries.get(key).header();
        documentPanels.forEach((header, panel) ->
                panel.getStyle().set("display", header == active ? "flex" : "none"));
    }

    private void selectHeader(K key) {
        boolean wasUpdating = updating;
        updating = true;
        try {
            sheet.setSelectedTab(key == null ? null : entries.get(key).header());
        } finally {
            updating = wasUpdating;
        }
    }

    private K keyOf(Tab header) {
        return entries.keyOf(header);
    }

    private K keyOfDocument(EditorDocument<K> document) {
        return entries.keyOfDocument(document);
    }

    private boolean canMoveHeaders(K source, K target) {
        Entry<K> from = entries.get(source);
        Entry<K> to = entries.get(target);
        return from != null && to != null && EditorTabReordering.canMove(from.header(), to.header());
    }

    private boolean moveHeader(K source, K target, List<K> previous, List<K> next, Origin origin) {
        if (!canMoveHeaders(source, target)) {
            return false;
        }
        int from = previous.indexOf(source);
        int to = previous.indexOf(target);
        updating = true;
        try {
            if (!EditorTabReordering.move(entries.get(source).header(), from, to)) {
                return false;
            }
            entries.reorder(next);
            selectHeader(selected);
        } finally {
            updating = false;
        }
        emit(EditorTabEvent.Kind.REORDERED, source, null, from, to, null, origin);
        return true;
    }

    private List<K> documentsKey(EditorDocument<K> document) {
        K key = keyOfDocument(document);
        return key == null ? of() : of(key);
    }

    private ContextMenu configureMenu(EditorDocument<K> document, EditorTabHeader header) {
        List<ComponentAction> commands = new ArrayList<>();
        commands.add(action("save", "Save", PacosSvgIcon.SAVE, () -> save(keyOfDocument(document), Origin.CONTEXT_MENU),
                document::supportsSave, document::canSave));
        commands.add(action("save-as", "Save as",
                () -> executeDocumentAction(keyOfDocument(document), EditorDocument::canSaveAs,
                        EditorDocument::saveAs, Origin.CONTEXT_MENU, true), document::canSaveAs, document::canSaveAs));
        commands.add(action("rename", "Change name",
                () -> executeDocumentAction(keyOfDocument(document), EditorDocument::canRename,
                        EditorDocument::rename, Origin.CONTEXT_MENU, false), document::canRename, document::canRename));
        commands.add(action("close", "Close", PacosSvgIcon.CLOSE,
                () -> closeKeys(documentsKey(document), false, Origin.CONTEXT_MENU), document::canClose));
        commands.add(action("close-others", "Close others",
                () -> closeKeys(keys().stream().filter(key -> !Objects.equals(key, keyOfDocument(document)))
                        .toList(), false, Origin.CONTEXT_MENU), () -> canCloseKeys(keys().stream().filter(key -> !Objects.equals(key, keyOfDocument(document))).toList())));
        commands.add(action("close-left", "Close tabs to the left", PacosSvgIcon.ARROW_LEFT,
                () -> closeKeys(EditorTabOrder.left(keys(), keyOfDocument(document)), false, Origin.CONTEXT_MENU),
                () -> canCloseKeys(EditorTabOrder.left(keys(), keyOfDocument(document)))));
        commands.add(action("close-right", "Close tabs to the right", PacosSvgIcon.ARROW_RIGHT,
                () -> closeKeys(EditorTabOrder.right(keys(), keyOfDocument(document)), false, Origin.CONTEXT_MENU),
                () -> canCloseKeys(EditorTabOrder.right(keys(), keyOfDocument(document)))));
        commands.add(action("close-clean", "Close unmodified tabs",
                () -> closeKeys(unmodifiedKeys(), true, Origin.CONTEXT_MENU),
                this::supportsCloseUnmodified, () -> canCloseKeys(unmodifiedKeys())));
        commands.add(action("close-all", "Close all tabs", () -> closeAll(Origin.CONTEXT_MENU),
                () -> canCloseKeys(keys())));
        commands.addAll(contextActions.apply(document));
        return EditorTabMenu.create(header, () -> isLive(document) && !isBusy(), commands);
    }

    private void registerStandardActions(StandardActionPresentation presentation) {
        if (presentation == StandardActionPresentation.HIDDEN) {
            return;
        }
        boolean compact = presentation == StandardActionPresentation.ICON_ONLY;
        suffix.register(present(action("save", "Save", PacosSvgIcon.SAVE, () -> save(selected, Origin.ACTION_BAR),
                () -> find(selected).map(EditorDocument::supportsSave).orElse(false),
                () -> find(selected).map(EditorDocument::canSave).orElse(false)), compact));
        suffix.register(present(action("save-all", "Save all", compact ? PacosSvgIcon.SAVE : null,
                () -> saveKeys(keys(), Origin.ACTION_BAR),
                () -> entries.values().stream().anyMatch(entry -> entry.document().supportsSave()),
                () -> entries.values().stream().anyMatch(entry -> entry.document().canSave())), compact));
        suffix.register(present(action("close-all", "Close all tabs", compact ? PacosSvgIcon.CLOSE : null,
                () -> closeAll(Origin.ACTION_BAR), () -> canCloseKeys(keys())), compact));
        suffix.register(present(action("close-clean", "Close unmodified tabs", compact ? PacosSvgIcon.CHECK : null,
                () -> closeKeys(unmodifiedKeys(), true, Origin.ACTION_BAR),
                this::supportsCloseUnmodified, () -> canCloseKeys(unmodifiedKeys())), compact));
    }

    private static ComponentAction present(ComponentAction action, boolean compact) {
        return compact ? action.asIconOnly() : action;
    }

    private ComponentAction action(String id, String label, Runnable command,
            BooleanSupplier enabled) {
        return action(id, label, command, () -> true, enabled);
    }

    private ComponentAction action(String id, String label, Runnable command,
            BooleanSupplier visible, BooleanSupplier enabled) {
        return action(id, label, null, command, visible, enabled);
    }

    private ComponentAction action(String id, String label, PacosSvgIcon icon, Runnable command,
            BooleanSupplier enabled) {
        return action(id, label, icon, command, () -> true, enabled);
    }

    private ComponentAction action(String id, String label, PacosSvgIcon icon, Runnable command,
            BooleanSupplier visible, BooleanSupplier enabled) {
        return new ComponentAction(id, label, label, icon == null ? null : icon::create, visible,
                () -> !disposed && !isBusy() && enabled.getAsBoolean(), command);
    }

    private void refresh() {
        reconcileCommittedRemovals();
        sheet.setVisible(!entries.isEmpty());
        documentHost.setVisible(!entries.isEmpty());
        empty.setVisible(entries.isEmpty());
        emptyActions.setVisible(entries.isEmpty());
        entries.values().forEach(entry -> entry.header().refresh(entry.document(), isBusy()));
        prefix.refresh();
        suffix.refresh();
        refreshWorkspaceState();
    }

    private void refreshWorkspaceState() {
        EditorWorkspaceState<K> next = new EditorWorkspaceState<>(keys().stream()
                .filter(key -> !committedRemovals.contains(key))
                .filter(key -> entries.get(key).document().state().requiresConfirmation())
                .toList());
        if (!next.equals(workspaceState)) {
            workspaceState = next;
            copyOf(workspaceListeners).forEach(listener -> runCleanup(() -> listener.accept(next)));
        }
    }

    private void emit(EditorTabEvent.Kind kind, K key, K previous, int oldIndex, int index,
            BatchResult<K> result, Origin origin) {
        EditorTabEvent<K> event = new EditorTabEvent<>(kind, key, previous, oldIndex, index, result, origin);
        copyOf(listeners).forEach(listener -> runCleanup(() -> listener.accept(event)));
    }

}
