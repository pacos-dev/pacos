package org.pacos.common.view.tab;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BiFunction;
import java.util.function.Consumer;

import com.vaadin.flow.server.VaadinSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.TypeFactory;

import org.pacos.base.component.tab.TabSheetState;
import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateSnapshot;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.component.tab.TabState;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.session.UserSession;

/** UI-owned persistence binding; never retains plugin types in a host singleton. */
final class EditorTabPersistenceBinding<K, T> {

    private static final Logger LOG = LoggerFactory.getLogger(EditorTabPersistenceBinding.class);

    private final PacosEditorTabSheet<K> sheet;
    private final TabSheetStateStore store;
    private final TabSheetStateKey key;
    private final int schemaVersion;
    private final Class<T> dataType;
    private final Consumer<List<T>> prepareRestore;
    private final BiFunction<K, EditorDocument<K>, Optional<T>> capture;
    private final BiFunction<String, T, Optional<EditorDocument<K>>> resolver;
    private final UserSession ownerSession;
    private final Map<K, String> tabIds = new HashMap<>();
    private final ObjectMapper mapper = JsonMapper.builder()
            .typeFactory(TypeFactory.createDefaultInstance()).build();

    private String revision;
    private String lastJson;
    private boolean ready;
    private boolean suspended;
    private boolean finished;

    EditorTabPersistenceBinding(PacosEditorTabSheet<K> sheet, TabSheetStateStore store,
            TabSheetStateKey key, int schemaVersion, Class<T> dataType,
            Callbacks<K, T> callbacks) {
        this.sheet = Objects.requireNonNull(sheet, "sheet");
        this.store = Objects.requireNonNull(store, "store");
        this.key = Objects.requireNonNull(key, "key");
        if (schemaVersion < 1) {
            throw new IllegalArgumentException("Schema version must be positive");
        }
        this.schemaVersion = schemaVersion;
        this.dataType = Objects.requireNonNull(dataType, "dataType");
        Objects.requireNonNull(callbacks, "callbacks");
        this.prepareRestore = callbacks.prepareRestore();
        this.capture = callbacks.capture();
        this.resolver = callbacks.resolver();
        ownerSession = currentSession();
    }

    record Callbacks<K, T>(
            Consumer<List<T>> prepareRestore,
            BiFunction<K, EditorDocument<K>, Optional<T>> capture,
            BiFunction<String, T, Optional<EditorDocument<K>>> resolver) {

        Callbacks {
            Objects.requireNonNull(prepareRestore, "prepareRestore");
            Objects.requireNonNull(capture, "capture");
            Objects.requireNonNull(resolver, "resolver");
        }
    }

    CompletionStage<Boolean> restore() {
        if (ownerSession != null && ownerSession.getUser() != null
                && ownerSession.getUser().isGuestSession()) {
            suspended = true;
            return CompletableFuture.completedFuture(true);
        }
        try {
            Optional<TabSheetStateSnapshot> stored = store.load(key);
            if (stored.isEmpty()) {
                ready = true;
                return CompletableFuture.completedFuture(true);
            }
            TabSheetStateSnapshot snapshot = stored.orElseThrow();
            if (snapshot.schemaVersion() != schemaVersion) {
                suspended = true;
                LOG.warn("Unsupported tab sheet state schema for {}", key);
                return CompletableFuture.completedFuture(false);
            }
            revision = snapshot.revision();
            TabSheetState<T> state = mapper.readValue(snapshot.json(),
                    mapper.getTypeFactory().constructParametricType(TabSheetState.class, dataType));
            lastJson = mapper.writeValueAsString(state);
            prepareRestore.accept(state.tabs().stream().map(TabState::data).toList());
            return sheet.restorePersisted(state, resolver, this::remember)
                    .handle((restored, error) -> {
                        ready = !finished && error == null && Boolean.TRUE.equals(restored);
                        if (!ready) {
                            suspended = true;
                            LOG.warn("Tab sheet restore did not complete for {}", key);
                        }
                        return ready;
                    });
        } catch (RuntimeException exception) {
            suspended = true;
            LOG.warn("Could not restore tab sheet state for {}", key, exception);
            return CompletableFuture.completedFuture(false);
        }
    }

    void checkpoint() {
        if (!ready || suspended || finished) {
            return;
        }
        try {
            if (!sameOwner()) {
                return;
            }
            String json = mapper.writeValueAsString(captureState());
            if (sameOwner() && !json.equals(lastJson)) {
                revision = store.save(key, schemaVersion, json, revision);
                lastJson = json;
            }
        } catch (ConcurrentModificationException exception) {
            suspended = true;
            LOG.info("Tab sheet state changed in another window: {}", key);
        } catch (RuntimeException exception) {
            LOG.warn("Could not persist tab sheet state for {}", key, exception);
        }
    }

    private boolean sameOwner() {
        return ownerSession == null || ownerSession == currentSession();
    }

    private static UserSession currentSession() {
        VaadinSession session = VaadinSession.getCurrent();
        return session == null ? null : session.getAttribute(UserSession.class);
    }

    private TabSheetState<T> captureState() {
        List<TabState<T>> states = new ArrayList<>();
        String selectedId = null;
        for (K documentKey : sheet.keys()) {
            EditorDocument<K> document = sheet.find(documentKey).orElseThrow();
            Optional<T> data = capture.apply(documentKey, document);
            if (data.isPresent()) {
                String id = tabIds.computeIfAbsent(documentKey, ignored -> UUID.randomUUID().toString());
                states.add(new TabState<>(id, data.orElseThrow()));
                if (Objects.equals(documentKey, sheet.selectedKey())) {
                    selectedId = id;
                }
            }
        }
        if (selectedId == null && !states.isEmpty()) {
            selectedId = states.getLast().tabId();
        }
        Set<String> persistedIds = new HashSet<>(states.stream().map(TabState::tabId).toList());
        List<String> accessOrder = sheet.accessOrder().stream()
                .map(tabIds::get).filter(Objects::nonNull)
                .filter(persistedIds::contains).toList();
        return new TabSheetState<>(states, selectedId, accessOrder);
    }

    private void remember(K documentKey, String tabId) {
        if (!finished) {
            tabIds.put(documentKey, tabId);
        }
    }

    void replaceKey(K previous, K replacement) {
        String id = tabIds.remove(previous);
        if (id != null) {
            remember(replacement, id);
        }
    }

    void forget(K documentKey) {
        tabIds.remove(documentKey);
    }

    void finish(boolean checkpoint) {
        if (checkpoint) {
            checkpoint();
        }
        finished = true;
        tabIds.clear();
    }
}
