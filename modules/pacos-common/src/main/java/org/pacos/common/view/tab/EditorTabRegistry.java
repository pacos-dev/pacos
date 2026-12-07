package org.pacos.common.view.tab;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.shared.Registration;
import org.pacos.base.component.tab.document.EditorDocument;

/** Ordered workspace registry. Keys belong to the registry, not to mutable document DTOs. */
final class EditorTabRegistry<K> {

    private final Map<K, Entry<K>> entries = new LinkedHashMap<>();

    List<K> keys() {
        return List.copyOf(entries.keySet());
    }

    Collection<Entry<K>> values() {
        return List.copyOf(entries.values());
    }

    boolean isEmpty() {
        return entries.isEmpty();
    }

    boolean containsKey(K key) {
        return entries.containsKey(key);
    }

    Entry<K> get(K key) {
        return entries.get(key);
    }

    void put(K key, Entry<K> entry) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(entry, "entry");
        if (entries.putIfAbsent(key, entry) != null) {
            throw new IllegalArgumentException("Duplicate tab identity");
        }
    }

    Entry<K> remove(K key) {
        return entries.remove(key);
    }

    boolean replaceKey(K previous, K replacement) {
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
        return true;
    }

    void reorder(List<K> order) {
        if (order.size() != entries.size() || order.stream().distinct().count() != order.size()
                || !entries.keySet().containsAll(order)) {
            throw new IllegalArgumentException("Order must contain each registered key exactly once");
        }
        Map<K, Entry<K>> reordered = new LinkedHashMap<>();
        order.forEach(key -> reordered.put(key, entries.get(key)));
        entries.clear();
        entries.putAll(reordered);
    }

    K keyOf(Tab header) {
        return entries.entrySet().stream().filter(entry -> entry.getValue().header() == header)
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    K keyOfDocument(EditorDocument<K> document) {
        return entries.entrySet().stream().filter(entry -> entry.getValue().document() == document)
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    record Entry<K>(EditorDocument<K> document, EditorTabHeader header, Registration registration,
                    ContextMenu menu) {
    }
}
