package org.pacos.core.component.session.service;

import com.vaadin.flow.server.FutureAccess;
import com.vaadin.flow.server.VaadinSession;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

import org.pacos.base.event.ModuleEvent;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.pacos.core.component.plugin.manager.data.PluginStatus;
import org.pacos.core.component.plugin.service.PluginDownloadState;

/**
 * Batches repeated plugin progress notifications between ordered session tasks.
 * Distinct states are delivered in order of their last occurrence. Lifecycle
 * commands and installed/uninstalled notifications remain FIFO barriers.
 */
final class SessionPluginNotifications {

    private static final ConcurrentMap<VaadinSession, Batch> batches = new ConcurrentHashMap<>();

    private SessionPluginNotifications() {
    }

    static boolean enqueue(VaadinSession session, ModuleEvent event, Object value,
                           Consumer<Notification> deliver) {
        Key key = Key.from(event, value);
        if (key == null) {
            return false;
        }
        batches.compute(session, (owner, previous) -> {
            if (!ServiceListener.allSessions.contains(owner)) {
                return null;
            }
            Batch batch = previous == null ? new Batch() : previous;
            batch.notifications.remove(key);
            batch.notifications.put(key, new Notification(event, value));
            if (previous == null) {
                owner.getPendingAccessQueue().add(new FutureAccess(owner,
                        () -> drain(owner, batch, deliver)));
            }
            return batch;
        });
        return true;
    }

    static void enqueueOrdered(VaadinSession session, FutureAccess task) {
        batches.compute(session, (owner, previous) -> {
            owner.getPendingAccessQueue().add(task);
            return null;
        });
    }

    private static void drain(VaadinSession session, Batch batch, Consumer<Notification> deliver) {
        // Detach the batch before reading it; later publishers create another
        // access task, and a barrier may already have sealed this batch.
        batches.computeIfPresent(session, (owner, current) -> current == batch ? null : current);
        if (ServiceListener.allSessions.contains(session)) {
            batch.notifications.values().forEach(deliver);
        }
    }

    static void forget(VaadinSession session) {
        batches.remove(session);
    }

    record Notification(ModuleEvent event, Object value) {
    }

    private static final class Batch {
        private final Map<Key, Notification> notifications = new LinkedHashMap<>();
    }

    private record Key(ModuleEvent event, String groupId, String artifact, String version, Enum<?> state) {

        private static Key from(ModuleEvent event, Object value) {
            if (event == ModuleEvent.PLUGIN_INSTALL_STATE_CHANGED && value instanceof PluginStatus status) {
                return of(event, status.pluginDTO(), status.pluginState());
            }
            if (event == ModuleEvent.PLUGIN_DOWNLOAD_STATE_CHANGED && value instanceof PluginDownloadState status) {
                return of(event, status.pluginDTO(), status.status());
            }
            return null;
        }

        private static Key of(ModuleEvent event, PluginDTO plugin, Enum<?> state) {
            if (plugin == null || state == null || plugin.getGroupId() == null
                    || plugin.getArtifactName() == null || plugin.getVersion() == null) {
                return null;
            }
            return new Key(event, plugin.getGroupId(), plugin.getArtifactName(), plugin.getVersion(), state);
        }
    }
}
