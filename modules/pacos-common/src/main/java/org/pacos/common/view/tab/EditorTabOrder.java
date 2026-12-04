package org.pacos.common.view.tab;

import java.util.ArrayList;
import java.util.List;

/** Pure ordering and close-scope policies shared by tab presentations. */
final class EditorTabOrder {

    private EditorTabOrder() {
    }

    static <K> List<K> move(List<K> order, K source, K target) {
        if (source == null || target == null) {
            return List.copyOf(order);
        }
        int from = order.indexOf(source);
        int to = order.indexOf(target);
        if (from < 0 || to < 0 || from == to) {
            return List.copyOf(order);
        }
        List<K> result = new ArrayList<>(order);
        result.add(to, result.remove(from));
        return List.copyOf(result);
    }

    static <K> List<K> left(List<K> order, K anchor) {
        int index = anchor == null ? -1 : order.indexOf(anchor);
        return index < 0 ? List.of() : List.copyOf(order.subList(0, index));
    }

    static <K> List<K> right(List<K> order, K anchor) {
        int index = anchor == null ? -1 : order.indexOf(anchor);
        return index < 0 ? List.of() : List.copyOf(order.subList(index + 1, order.size()));
    }

    static <K> K selectionAfterClose(List<K> previous, List<K> remaining, K selected) {
        if (selected == null || remaining.isEmpty()) {
            return null;
        }
        if (remaining.contains(selected)) {
            return selected;
        }
        int index = previous.indexOf(selected);
        for (int i = index + 1; i < previous.size(); i++) {
            if (remaining.contains(previous.get(i))) {
                return previous.get(i);
            }
        }
        for (int i = index - 1; i >= 0; i--) {
            if (remaining.contains(previous.get(i))) {
                return previous.get(i);
            }
        }
        return remaining.getFirst();
    }
}
