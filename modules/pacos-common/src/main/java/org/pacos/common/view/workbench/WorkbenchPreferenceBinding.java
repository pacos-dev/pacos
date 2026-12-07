package org.pacos.common.view.workbench;

import java.util.ConcurrentModificationException;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.pacos.base.component.workbench.WorkbenchEvent;
import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchStateSnapshot;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.utils.notification.NotificationUtils;

/**
 * Window-local persistence coordinator. A conflicting window retains its current UI
 * but cannot silently overwrite the newer persisted layout. Reopening reloads it.
 */
final class WorkbenchPreferenceBinding {

    private static final Logger LOG = LoggerFactory.getLogger(WorkbenchPreferenceBinding.class);

    private final WorkbenchKey key;
    private final WorkbenchStateStore store;
    private String revision;
    private boolean suspended;

    WorkbenchPreferenceBinding(WorkbenchKey key, WorkbenchStateStore store) {
        this.key = Objects.requireNonNull(key, "key");
        this.store = Objects.requireNonNull(store, "store");
    }

    /** Resolves the latest persisted layout; a failed read must never trigger a blind write. */
    WorkbenchState load() {
        try {
            WorkbenchStateSnapshot snapshot = store.load(key).orElse(null);
            if (snapshot != null) {
                revision = snapshot.revision();
                return snapshot.state();
            }
        } catch (RuntimeException exception) {
            suspended = true;
            LOG.warn("Could not load workbench preferences", exception);
            NotificationUtils.error("Could not load workbench layout. Changes will not be saved in this window.");
        }
        return null;
    }

    void changed(WorkbenchEvent event) {
        if (event.kind() == WorkbenchEvent.Kind.RESET) {
            reset();
        } else {
            persist(() -> revision = store.save(key, event.current(), revision));
        }
    }

    void reset() {
        persist(() -> {
            store.reset(key, revision);
            revision = null;
        });
    }

    private void persist(Runnable operation) {
        if (suspended) {
            return;
        }
        try {
            operation.run();
        } catch (ConcurrentModificationException exception) {
            suspended = true;
            LOG.info("Workbench preferences changed in another window");
            NotificationUtils.info("Layout changed in another window. Reopen this workbench to save changes again.");
        } catch (RuntimeException exception) {
            LOG.warn("Could not save workbench preferences", exception);
            NotificationUtils.error("Could not save workbench layout.");
        }
    }
}
