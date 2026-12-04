package org.pacos.common.view.tab;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.dnd.DragSource;
import com.vaadin.flow.component.dnd.DropEffect;
import com.vaadin.flow.component.dnd.DropTarget;
import com.vaadin.flow.component.dnd.EffectAllowed;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.dom.Element;
import org.pacos.common.view.action.ActionBar;
import org.pacos.common.view.action.ActionRegistry;
import org.pacos.common.view.action.ComponentAction;
import org.pacos.common.view.tab.EditorTabEvent.Origin;
import org.pacos.common.view.tab.document.BatchResult;
import org.pacos.common.view.tab.document.CloseDecision;
import org.pacos.common.view.tab.document.EditorDocument;
import org.pacos.common.view.tab.document.EditorLifecycle;
import org.pacos.common.view.tab.document.SaveResult;

/** Reusable editor tabs with guarded operations and component-local notifications.
 * All public operations must be called on the owning UI thread.
 */
public final class PacosEditorTabSheet<K> extends Div {

    private final TabSheet sheet = new TabSheet();
    private final Div empty = new Div();
    private final Map<K, Entry<K>> entries = new LinkedHashMap<>();
    private final List<Consumer<EditorTabEvent<K>>> listeners = new ArrayList<>();
    private final ActionRegistry prefix = new ActionRegistry();
    private final ActionRegistry suffix = new ActionRegistry();
    private final EditorLifecycle<K> lifecycle;
    private final Executor executor;
    private final Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirmation;
    private Function<List<EditorDocument<K>>, CompletionStage<Boolean>> closeCommit =
            documents -> CompletableFuture.completedFuture(true);
    private Function<List<K>, CompletionStage<Boolean>> orderCommit =
            order -> CompletableFuture.completedFuture(true);
    private K selected;
    private boolean updating;
    private boolean transitioning;
    private boolean disposed;
    private Supplier<? extends EditorDocument<K>> emptyDocumentFactory;
    private final Div emptyActions = new Div();
    private Function<EditorDocument<K>, List<ComponentAction>> contextActions = document -> List.of();

    public PacosEditorTabSheet(Executor executor,
            Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> confirmation) {
        this.executor = Objects.requireNonNull(executor, "executor");
        this.confirmation = Objects.requireNonNull(confirmation, "confirmation");
        lifecycle = new EditorLifecycle<>(executor);
        addClassName("pacos-editor-tabsheet");
        setSizeFull();
        sheet.setSizeFull();
        sheet.setPrefixComponent(new ActionBar(prefix, ActionBar.Position.PREFIX));
        sheet.setSuffixComponent(new ActionBar(suffix, ActionBar.Position.SUFFIX));
        sheet.addSelectedChangeListener(event -> {
            if (!updating) {
                K requested = keyOf(event.getSelectedTab());
                selectHeader(selected);
                select(requested, event.isFromClient() ? Origin.TAB_HEADER : Origin.PROGRAMMATIC);
            }
        });
        registerStandardActions();
        emptyActions.add(new ActionBar(prefix, ActionBar.Position.PREFIX));
        add(emptyActions, empty, sheet);
        refresh();
    }

    /** Configures additional document-specific menu actions before opening documents. */
    public void setContextActions(Function<EditorDocument<K>, List<ComponentAction>> actions) {
        if (!entries.isEmpty()) {
            throw new IllegalStateException("Configure context actions before opening documents");
        }
        contextActions = Objects.requireNonNull(actions, "actions");
    }

    /** Restores an empty workspace, skipping unavailable document IDs. */
    public CompletionStage<Boolean> restore(EditorTabSnapshot<K> snapshot,
            Function<K, Optional<EditorDocument<K>>> resolver) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(resolver, "resolver");
        if (disposed || isBusy() || !entries.isEmpty()) {
            return CompletableFuture.completedFuture(false);
        }
        List<EditorDocument<K>> restored = new ArrayList<>();
        for (K key : snapshot.keys().stream().distinct().toList()) {
            resolver.apply(key).filter(document -> Objects.equals(key, document.key()))
                    .ifPresent(restored::add);
        }
        restored.forEach(document -> addDocument(document, null, Origin.RESTORE));
        K target = entries.containsKey(snapshot.selectedKey()) ? snapshot.selectedKey()
                : keys().isEmpty() ? null : keys().getLast();
        return select(target, Origin.RESTORE);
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

    /** Sets the domain batch commit, executed before any headers are removed. */
    public void setCloseCommit(Function<List<EditorDocument<K>>, CompletionStage<Boolean>> commit) {
        closeCommit = Objects.requireNonNull(commit, "commit");
    }

    /** Sets an optional domain order persistence hook. */
    public void setOrderCommit(Function<List<K>, CompletionStage<Boolean>> commit) {
        orderCommit = Objects.requireNonNull(commit, "commit");
    }

    public Registration addEditorListener(Consumer<EditorTabEvent<K>> listener) {
        Objects.requireNonNull(listener, "listener");
        Consumer<EditorTabEvent<K>> subscription = listener::accept;
        listeners.add(subscription);
        return () -> listeners.remove(subscription);
    }

    public List<K> keys() {
        return List.copyOf(entries.keySet());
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
        addDocument(document, decoration, Origin.PROGRAMMATIC);
        return select(key);
    }

    private void addDocument(EditorDocument<K> document, Component decoration, Origin origin) {
        K key = document.key();
        EditorTabHeader header = new EditorTabHeader(decoration, () -> closeKeys(documentsKey(document), false, Origin.TAB_HEADER));
        Component content = document.content();
        Registration stateListener = document.addChangeListener(() -> {
            if (!disposed && keyOfDocument(document) != null) {
                refresh();
                emit(EditorTabEvent.Kind.STATE_CHANGED, keyOfDocument(document), null, -1, -1, null, Origin.DOCUMENT);
            }
        });
        ContextMenu menu = configureMenu(document, header);
        entries.put(key, new Entry<>(document, header, stateListener, menu));
        configureDrag(header);
        updating = true;
        try {
            sheet.add(header, content == null ? new Div() : content);
            selectHeader(selected);
        } finally {
            updating = false;
        }
        refresh();
        emit(EditorTabEvent.Kind.OPENED, key, null, -1, keys().indexOf(key), null, origin);
    }

    /** Prepares the old editor before committing a selection transition. */
    public CompletionStage<Boolean> select(K key) {
        return select(key, Origin.PROGRAMMATIC);
    }

    private CompletionStage<Boolean> select(K key, Origin origin) {
        if (disposed || isBusy() || (key == null && !entries.isEmpty()) || (key != null && !entries.containsKey(key))) {
            return CompletableFuture.completedFuture(false);
        }
        if (Objects.equals(selected, key)) {
            return CompletableFuture.completedFuture(true);
        }
        transitioning = true;
        refresh();
        EditorDocument<K> previous = find(selected).orElse(null);
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> disposed ? CompletableFuture.completedFuture(false)
                        : previous == null ? CompletableFuture.completedFuture(true) : previous.prepare(), executor)
                .handleAsync((prepared, error) -> {
                    transitioning = false;
                    boolean accepted = !disposed && error == null && Boolean.TRUE.equals(prepared)
                            && (key == null || entries.containsKey(key));
                    if (accepted) {
                        changeSelection(key, origin);
                    }
                    refresh();
                    return accepted;
                }, executor);
    }

    public CompletionStage<BatchResult<K>> save(K key) {
        return save(key, Origin.PROGRAMMATIC);
    }

    public CompletionStage<BatchResult<K>> save(K key, Origin origin) {
        return saveKeys(key == null ? List.of() : List.of(key), origin);
    }

    /** Executes an optional domain-owned Save as workflow. */
    public CompletionStage<SaveResult<K>> saveAs(K key) {
        return executeDocumentAction(key, EditorDocument::canSaveAs, EditorDocument::saveAs, Origin.PROGRAMMATIC);
    }

    /** Executes an optional domain-owned rename workflow. */
    public CompletionStage<SaveResult<K>> rename(K key) {
        return executeDocumentAction(key, EditorDocument::canRename, EditorDocument::rename, Origin.PROGRAMMATIC);
    }

    private CompletionStage<SaveResult<K>> executeDocumentAction(K key,
            Predicate<EditorDocument<K>> allowed,
            Function<EditorDocument<K>, CompletionStage<SaveResult<K>>> operation, Origin origin) {
        EditorDocument<K> document = find(key).orElse(null);
        if (disposed || isBusy() || document == null) {
            return CompletableFuture.completedFuture(new SaveResult<>(SaveResult.Status.CANCELLED, null, null));
        }
        if (!allowed.test(document)) {
            return CompletableFuture.completedFuture(new SaveResult<>(SaveResult.Status.PERMISSION_DENIED, null, null));
        }
        transitioning = true;
        refresh();
        return CompletableFuture.completedFuture(true)
                .thenComposeAsync(ignored -> isLive(document) ? document.prepare()
                        : CompletableFuture.completedFuture(false), executor)
                .thenComposeAsync(prepared -> {
                    if (!Boolean.TRUE.equals(prepared) || !isLive(document)) {
                        return CompletableFuture.completedFuture(new SaveResult<K>(SaveResult.Status.CANCELLED, null, null));
                    }
                    if (!allowed.test(document)) {
                        return CompletableFuture.completedFuture(new SaveResult<K>(SaveResult.Status.PERMISSION_DENIED, null, null));
                    }
                    return operation.apply(document);
                }, executor)
                .handleAsync((result, error) -> {
                    transitioning = false;
                    SaveResult<K> outcome = error == null && result != null ? result
                            : SaveResult.failed(error == null ? "Missing operation result" : error.getMessage());
                    if (isLive(document)) {
                        if (outcome.replacementKey() != null
                                && !Objects.equals(key, outcome.replacementKey())
                                && !replaceKeyInternal(key, outcome.replacementKey())) {
                            outcome = new SaveResult<>(SaveResult.Status.COMMITTED_WITH_WARNING,
                                    "Document committed but replacement identity is already open", null);
                        }
                        refresh();
                        emit(EditorTabEvent.Kind.BATCH_COMPLETED, keyOfDocument(document), key, -1, -1,
                                new BatchResult<>(outcome.permitsClose() ? BatchResult.Status.COMPLETED
                                        : outcome.status() == SaveResult.Status.CANCELLED
                                        ? BatchResult.Status.CANCELLED : BatchResult.Status.FAILED,
                                        List.of(new BatchResult.Entry<>(key, outcome))), origin);
                    }
                    return outcome;
                }, executor);
    }

    public CompletionStage<BatchResult<K>> saveAll() {
        return saveKeys(keys(), Origin.PROGRAMMATIC);
    }

    public CompletionStage<BatchResult<K>> close(K key) {
        return closeKeys(key == null ? List.of() : List.of(key));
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

    public CompletionStage<BatchResult<K>> closeOthers(K anchor) {
        return closeKeys(entries.containsKey(anchor)
                ? keys().stream().filter(key -> !Objects.equals(key, anchor)).toList() : List.of());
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
        return keys().stream().filter(key -> !entries.get(key).document()
                .state().requiresConfirmation()).toList();
    }

    public EditorTabSnapshot<K> snapshot() {
        return new EditorTabSnapshot<>(keys(), selected);
    }

    /** Replaces a committed document identity without recreating its content. */
    public boolean replaceKey(K previous, K replacement) {
        if (disposed || isBusy()) {
            return false;
        }
        return replaceKeyInternal(previous, replacement);
    }

    private boolean replaceKeyInternal(K previous, K replacement) {
        Objects.requireNonNull(replacement, "replacement");
        if (!entries.containsKey(previous)) {
            return false;
        }
        if (Objects.equals(previous, replacement)) {
            return true;
        }
        if (entries.containsKey(replacement)) {
            return false;
        }
        Map<K, Entry<K>> reordered = new LinkedHashMap<>();
        entries.forEach((key, entry) -> reordered.put(Objects.equals(key, previous) ? replacement : key, entry));
        entries.clear();
        entries.putAll(reordered);
        if (Objects.equals(selected, previous)) {
            selected = replacement;
        }
        emit(EditorTabEvent.Kind.IDENTITY_CHANGED, replacement, previous, -1, -1, null);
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
                }, executor);
    }

    /** Definitive workspace disposal; not invoked on temporary detach. */
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        lifecycle.cancelPending();
        listeners.clear();
        removeEntries(keys(), Origin.PROGRAMMATIC);
        refresh();
    }

    private CompletionStage<BatchResult<K>> saveKeys(List<K> keys, Origin origin) {
        if (disposed || isBusy()) {
            return unavailable();
        }
        return finish(lifecycle.saveAll(documents(keys).stream()
                .filter(EditorDocument::supportsSave).toList(), this::isLive), origin);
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
        if (disposed || isBusy()) {
            return unavailable();
        }
        List<EditorDocument<K>> targets = documents(keys);
        if (targets.isEmpty()) {
            return CompletableFuture.completedFuture(new BatchResult<>(BatchResult.Status.COMPLETED, List.of()));
        }
        return finish(lifecycle.close(targets,
                protectedDocuments -> cleanOnly
                        ? CompletableFuture.completedFuture(CloseDecision.CANCEL)
                        : confirmation.apply(protectedDocuments),
                document -> !disposed && keyOfDocument(document) != null,
                documents -> closeCommit.apply(documents).thenApplyAsync(committed -> {
                    if (disposed || !Boolean.TRUE.equals(committed)) {
                        return false;
                    }
                    removeEntries(documents.stream().map(this::keyOfDocument).filter(Objects::nonNull).toList(), origin);
                    return true;
                }, executor)), origin).thenComposeAsync(result -> {
            if (reopenDefault && !disposed && !targets.isEmpty() && entries.isEmpty()
                    && result.status() == BatchResult.Status.COMPLETED && emptyDocumentFactory != null) {
                EditorDocument<K> document = Objects.requireNonNull(emptyDocumentFactory.get(), "default document");
                return openOrSelect(document).thenApply(opened -> result);
            }
            return CompletableFuture.completedFuture(result);
        }, executor);
    }

    private boolean isLive(EditorDocument<K> document) {
        return !disposed && keyOfDocument(document) != null;
    }

    private CompletionStage<BatchResult<K>> unavailable() {
        return CompletableFuture.completedFuture(new BatchResult<>(
                disposed ? BatchResult.Status.STALE : BatchResult.Status.BUSY, List.of()));
    }

    private CompletionStage<BatchResult<K>> finish(CompletionStage<BatchResult<K>> operation, Origin origin) {
        refresh();
        return operation.thenApplyAsync(result -> {
            if (!disposed) {
                result = reconcileIdentities(result);
                refresh();
                emit(EditorTabEvent.Kind.BATCH_COMPLETED, null, null, -1, -1, result, origin);
            }
            return result;
        }, executor);
    }

    private BatchResult<K> reconcileIdentities(BatchResult<K> result) {
        List<BatchResult.Entry<K>> reconciled = new ArrayList<>();
        boolean collision = false;
        for (BatchResult.Entry<K> entry : result.entries()) {
            K replacement = entry.result().replacementKey();
            if (replacement != null && !Objects.equals(entry.key(), replacement)
                    && entries.containsKey(entry.key()) && !replaceKeyInternal(entry.key(), replacement)) {
                collision = true;
                reconciled.add(new BatchResult.Entry<>(entry.key(),
                        new SaveResult<>(SaveResult.Status.COMMITTED_WITH_WARNING,
                                "Document committed but replacement identity is already open", null)));
            } else {
                reconciled.add(entry);
            }
        }
        return new BatchResult<>(collision ? BatchResult.Status.FAILED : result.status(), reconciled);
    }

    private List<EditorDocument<K>> documents(List<K> keys) {
        return keys.stream().map(entries::get).filter(Objects::nonNull).map(Entry::document).toList();
    }

    private void removeEntries(List<K> keys, Origin origin) {
        List<K> previous = keys();
        updating = true;
        try {
            for (K key : keys) {
                Entry<K> entry = entries.remove(key);
                if (entry != null) {
                    entry.registration().remove();
                    entry.menu().setTarget(null);
                    entry.menu().removeAll();
                    sheet.remove(entry.header());
                    entry.document().dispose();
                }
            }
        } finally {
            updating = false;
        }
        changeSelection(EditorTabOrder.selectionAfterClose(previous, keys(), selected), origin);
        keys.stream().filter(previous::contains).forEach(key ->
                emit(EditorTabEvent.Kind.CLOSED, key, null, previous.indexOf(key), -1, null, origin));
        refresh();
    }

    private void changeSelection(K key, Origin origin) {
        K previous = selected;
        selected = key;
        selectHeader(key);
        if (!Objects.equals(previous, key)) {
            emit(EditorTabEvent.Kind.SELECTION_CHANGED, key, previous, -1, -1, null, origin);
        }
    }

    private void selectHeader(K key) {
        boolean wasUpdating = updating;
        updating = true;
        try {
            if (key != null) {
                sheet.setSelectedTab(entries.get(key).header());
            }
        } finally {
            updating = wasUpdating;
        }
    }

    private K keyOf(Tab header) {
        return entries.entrySet().stream().filter(entry -> entry.getValue().header() == header)
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    private K keyOfDocument(EditorDocument<K> document) {
        return entries.entrySet().stream().filter(entry -> entry.getValue().document() == document)
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    private void configureDrag(EditorTabHeader header) {
        DragSource<EditorTabHeader> source = DragSource.create(header);
        source.setDragData(header);
        source.setEffectAllowed(EffectAllowed.MOVE);
        DropTarget<EditorTabHeader> target = DropTarget.create(header);
        target.setDropEffect(DropEffect.MOVE);
        target.addDropListener(event -> event.getDragData().filter(EditorTabHeader.class::isInstance)
                .map(EditorTabHeader.class::cast).ifPresent(dragged -> reorder(keyOf(dragged), keyOf(header), Origin.DRAG_AND_DROP)));
    }

    private boolean canMoveHeaders(K source, K target) {
        Entry<K> from = entries.get(source);
        Entry<K> to = entries.get(target);
        if (from == null || to == null) {
            return false;
        }
        Element strip = from.header().getElement().getParent();
        return strip != null && strip.equals(to.header().getElement().getParent());
    }

    private boolean moveHeader(K source, K target, List<K> previous, List<K> next, Origin origin) {
        var header = entries.get(source).header().getElement();
        var strip = header.getParent();
        if (!canMoveHeaders(source, target)) {
            return false;
        }
        int from = previous.indexOf(source);
        int to = previous.indexOf(target);
        updating = true;
        try {
            strip.insertChild(from < to ? to + 1 : to, header);
            Map<K, Entry<K>> reordered = new LinkedHashMap<>();
            next.forEach(key -> reordered.put(key, entries.get(key)));
            entries.clear();
            entries.putAll(reordered);
            selectHeader(selected);
        } finally {
            updating = false;
        }
        emit(EditorTabEvent.Kind.REORDERED, source, null, from, to, null, origin);
        return true;
    }

    private List<K> documentsKey(EditorDocument<K> document) {
        K key = keyOfDocument(document);
        return key == null ? List.of() : List.of(key);
    }

    private ContextMenu configureMenu(EditorDocument<K> document, EditorTabHeader header) {
        ContextMenu menu = new ContextMenu(header);
        menu.setOpenOnClick(false);
        MenuItem save = menu.addItem("Save", event -> save(keyOfDocument(document), Origin.CONTEXT_MENU));
        save.setVisible(document.supportsSave());
        MenuItem saveAs = menu.addItem("Save as", event -> executeDocumentAction(keyOfDocument(document), EditorDocument::canSaveAs, EditorDocument::saveAs, Origin.CONTEXT_MENU));
        MenuItem rename = menu.addItem("Rename", event -> executeDocumentAction(keyOfDocument(document), EditorDocument::canRename, EditorDocument::rename, Origin.CONTEXT_MENU));
        saveAs.setVisible(document.canSaveAs());
        rename.setVisible(document.canRename());
        menu.addItem("Close", event -> closeKeys(documentsKey(document), false, Origin.CONTEXT_MENU));
        menu.addItem("Close others", event -> closeKeys(isLive(document) ? keys().stream().filter(key -> !Objects.equals(key, keyOfDocument(document))).toList() : List.of(), false, Origin.CONTEXT_MENU));
        menu.addItem("Close tabs to the left", event -> closeKeys(EditorTabOrder.left(keys(), keyOfDocument(document)), false, Origin.CONTEXT_MENU));
        menu.addItem("Close tabs to the right", event -> closeKeys(EditorTabOrder.right(keys(), keyOfDocument(document)), false, Origin.CONTEXT_MENU));
        menu.addItem("Close unmodified tabs", event -> closeKeys(unmodifiedKeys(), true, Origin.CONTEXT_MENU));
        menu.addItem("Close all tabs", event -> closeAll(Origin.CONTEXT_MENU));
        List<ComponentAction> extras = List.copyOf(contextActions.apply(document));
        Map<ComponentAction, MenuItem> extraItems = new LinkedHashMap<>();
        extras.forEach(action -> extraItems.put(action, menu.addItem(action.label(), event -> {
            if (isLive(document) && !isBusy()) {
                action.invoke();
            }
        })));
        menu.addOpenedChangeListener(event -> {
            save.setVisible(document.supportsSave());
            save.setEnabled(!isBusy() && document.canSave());
            saveAs.setVisible(document.canSaveAs());
            saveAs.setEnabled(!isBusy() && document.canSaveAs());
            rename.setVisible(document.canRename());
            rename.setEnabled(!isBusy() && document.canRename());
            extraItems.forEach((action, item) -> {
                item.setVisible(action.visible().getAsBoolean());
                item.setEnabled(!isBusy() && action.enabled().getAsBoolean());
            });
        });
        return menu;
    }

    private void registerStandardActions() {
        suffix.register(action("save", "Save", () -> save(selected, Origin.ACTION_BAR),
                () -> find(selected).map(EditorDocument::supportsSave).orElse(false),
                () -> find(selected).map(EditorDocument::canSave).orElse(false)));
        suffix.register(action("save-all", "Save all", () -> saveKeys(keys(), Origin.ACTION_BAR),
                () -> entries.values().stream().anyMatch(entry -> entry.document().supportsSave()),
                () -> entries.values().stream().anyMatch(entry -> entry.document().canSave())));
        suffix.register(action("close-all", "Close all tabs", () -> closeAll(Origin.ACTION_BAR), () -> !entries.isEmpty()));
        suffix.register(action("close-clean", "Close unmodified tabs", () -> closeKeys(unmodifiedKeys(), true, Origin.ACTION_BAR),
                () -> !entries.isEmpty()));
    }

    private ComponentAction action(String id, String label, Runnable command,
            BooleanSupplier enabled) {
        return action(id, label, command, () -> true, enabled);
    }

    private ComponentAction action(String id, String label, Runnable command,
            BooleanSupplier visible, BooleanSupplier enabled) {
        return new ComponentAction(id, label, label, null, visible,
                () -> !disposed && !isBusy() && enabled.getAsBoolean(), command);
    }

    private void refresh() {
        sheet.setVisible(!entries.isEmpty());
        empty.setVisible(entries.isEmpty());
        emptyActions.setVisible(entries.isEmpty());
        entries.values().forEach(entry -> entry.header().refresh(entry.document(), isBusy()));
        prefix.refresh();
        suffix.refresh();
    }

    private void emit(EditorTabEvent.Kind kind, K key, K previous, int oldIndex, int index,
            BatchResult<K> result) {
        emit(kind, key, previous, oldIndex, index, result, Origin.PROGRAMMATIC);
    }

    private void emit(EditorTabEvent.Kind kind, K key, K previous, int oldIndex, int index,
            BatchResult<K> result, Origin origin) {
        EditorTabEvent<K> event = new EditorTabEvent<>(kind, key, previous, oldIndex, index, result, origin);
        List.copyOf(listeners).forEach(listener -> listener.accept(event));
    }

    private record Entry<K>(EditorDocument<K> document, EditorTabHeader header, Registration registration,
                            ContextMenu menu) {
    }
}
