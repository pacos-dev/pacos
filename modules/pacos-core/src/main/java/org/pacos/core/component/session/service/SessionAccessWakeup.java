package org.pacos.core.component.session.service;

import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinSession;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Coalesces wakeups for each Vaadin session without changing the order of its
 * pending access tasks. Rejected wakeups leave the tasks in the session queue;
 * the scheduled retry also covers work arriving during the previous drain.
 */
@Component
class SessionAccessWakeup {

    private static final Logger LOG = LoggerFactory.getLogger(SessionAccessWakeup.class);
    private static final Set<VaadinSession> pending = ConcurrentHashMap.newKeySet();
    private static final Set<VaadinSession> scheduled = ConcurrentHashMap.newKeySet();

    private final ScheduledExecutorService retryExecutor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().inheritInheritableThreadLocals(false)
                    .name("pacos-session-access-retry").factory());

    @PostConstruct
    void startRetryWorker() {
        // The global scheduler can wait for an automatic plugin update. Keep
        // access recovery independent of that lifecycle dependency.
        retryExecutor.scheduleWithFixedDelay(this::retryPendingAccess, 250, 250, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stopRetryWorker() {
        retryExecutor.shutdownNow();
    }

    static void wake(VaadinSession session) {
        pending.add(session);
        if (!scheduled.add(session)) {
            return;
        }
        try {
            VaadinService service = session.getService();
            service.getExecutor().execute(() -> {
                try {
                    service.ensureAccessQueuePurged(session);
                } finally {
                    scheduled.remove(session);
                }
            });
        } catch (RejectedExecutionException exception) {
            scheduled.remove(session);
            LOG.debug("Session wakeup deferred: {}", exception.getMessage());
        } catch (RuntimeException exception) {
            scheduled.remove(session);
            throw exception;
        }
    }

    /**
     * Retries pending work using the existing bounded executor, without waiting
     * for a session lock on the scheduler or on the publishing thread.
     */
    void retryPendingAccess() {
        for (VaadinSession session : pending) {
            try {
                if (!ServiceListener.allSessions.contains(session)) {
                    forget(session);
                    continue;
                }
                if (session.getPendingAccessQueue().isEmpty()) {
                    pending.remove(session);
                }
                // Recheck after removal: a publisher may have queued work concurrently.
                if (!session.getPendingAccessQueue().isEmpty()) {
                    wake(session);
                }
            } catch (RuntimeException exception) {
                LOG.warn("Could not retry pending access for Vaadin session {}", session, exception);
            }
        }
    }

    static void forget(VaadinSession session) {
        pending.remove(session);
        scheduled.remove(session);
    }
}
