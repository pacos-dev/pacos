package org.pacos.common.view.tab;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

import com.vaadin.flow.server.VaadinSession;
import org.pacos.base.component.tab.EditorTabLimit;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;

/** Workspace-owned LRU order, independent of visual tab ordering. */
final class EditorTabRetention<K> {

    private final LinkedHashSet<K> accessOrder = new LinkedHashSet<>();

    void accessed(K key) {
        if (key != null) {
            accessOrder.remove(key);
            accessOrder.add(key);
        }
    }

    void remove(K key) {
        accessOrder.remove(key);
    }

    void replace(K previous, K replacement) {
        List<K> order = new ArrayList<>(accessOrder);
        accessOrder.clear();
        order.forEach(key -> accessOrder.add(Objects.equals(key, previous) ? replacement : key));
    }

    List<K> oldestFirst() {
        return List.copyOf(accessOrder);
    }

    void restoreOrder(List<K> order, K selected) {
        for (K key : order) {
            if (accessOrder.contains(key)) {
                accessed(key);
            }
        }
        accessed(selected);
    }

    static int currentLimit() {
        VaadinSession session = VaadinSession.getCurrent();
        UserSession user = session == null ? null : session.getAttribute(UserSession.class);
        UISystem system = user == null ? null : user.getUISystem();
        return system == null ? EditorTabLimit.DEFAULT : EditorTabLimit.normalize(system.getEditorTabLimit());
    }
}
