package org.pacos.core.component.workbench.service;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.vaadin.flow.server.VaadinSession;
import org.config.IntegrationTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import org.pacos.base.component.workbench.WorkbenchKey;
import org.pacos.base.component.workbench.WorkbenchSplitter;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchStateStore;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.user.domain.User;
import org.pacos.core.component.user.repository.UserRepository;
import org.pacos.core.component.workbench.repository.WorkbenchPreferenceRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Transactional(value = "coreTransactionManager", propagation = Propagation.NOT_SUPPORTED)
class WorkbenchConcurrentPreferenceIntegrationTest extends IntegrationTestContext {

    @Autowired
    private WorkbenchStateStore store;
    @Autowired
    private WorkbenchPreferenceRepository preferences;
    @Autowired
    private UserRepository users;

    private final WorkbenchKey key = new WorkbenchKey("database", "concurrent");
    private final List<Integer> createdUsers = new ArrayList<>();

    @BeforeEach
    void verifyTransactionInfrastructure() {
        assertTrue(AopUtils.isAopProxy(store));
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
    }

    @AfterEach
    void cleanup() {
        for (int userId : createdUsers) {
            preferences.findByUserIdAndPluginIdAndWorkbenchIdAndWorkspaceId(userId,
                    key.pluginId(), key.workbenchId(), "").ifPresent(preferences::delete);
            users.deleteById(userId);
        }
    }

    @Test
    void whenConcurrentFirstWritesThenOnlyOneWindowCreatesPreferences() throws Exception {
        UserDTO owner = createOwner();

        var results = race(owner, null);
        var persisted = withSession(owner, () -> store.load(key).orElseThrow());

        assertEquals(1, results.stream().filter(Result::saved).count());
        assertTrue(results.stream().filter(Result::saved)
                .anyMatch(result -> result.revision().equals(persisted.revision())));
    }

    @Test
    void whenConcurrentWritesUseSameRevisionThenOnlyOneWindowReplacesPreferences() throws Exception {
        UserDTO owner = createOwner();
        String revision = withSession(owner, () -> store.save(key, state(30.0), null));

        var results = race(owner, revision);
        var persisted = withSession(owner, () -> store.load(key).orElseThrow());

        assertEquals(1, results.stream().filter(Result::saved).count());
        assertTrue(results.stream().filter(Result::saved)
                .anyMatch(result -> result.revision().equals(persisted.revision())));
    }

    private List<Result> race(UserDTO owner, String revision) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            Future<Result> first = executor.submit(() -> attempt(owner, revision, 40.0, ready, start));
            Future<Result> second = executor.submit(() -> attempt(owner, revision, 60.0, ready, start));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            return List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
        } finally {
            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    private Result attempt(UserDTO owner, String revision, double position,
            CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent test did not start");
        }
        try {
            return new Result(withSession(owner, () -> store.save(key, state(position), revision)));
        } catch (ConcurrentModificationException exception) {
            return new Result(null);
        }
    }

    private UserDTO createOwner() {
        User user = new User();
        user.setLogin("workbench-" + UUID.randomUUID());
        user.setPasswordHash("test");
        user = users.saveAndFlush(user);
        createdUsers.add(user.getId());
        if (user.getId() == UserDTO.GUEST_ID) {
            return createOwner();
        }
        return new UserDTO(user.getId(), user.getLogin(), null);
    }

    private static WorkbenchState state(double position) {
        return new WorkbenchState(Map.of(), Map.of(), Map.of(),
                Map.of(WorkbenchSplitter.MAIN_HORIZONTAL, position));
    }

    private static <T> T withSession(UserDTO owner, Supplier<T> operation) {
        VaadinSession vaadin = mock(VaadinSession.class);
        when(vaadin.getAttribute(UserSession.class)).thenReturn(new UserSession(owner));
        try (var sessions = mockStatic(VaadinSession.class)) {
            sessions.when(VaadinSession::getCurrent).thenReturn(vaadin);
            return operation.get();
        }
    }

    private record Result(String revision) {
        boolean saved() {
            return revision != null;
        }
    }
}
