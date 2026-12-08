package org.pacos.core.component.tabsheet.service;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.vaadin.flow.internal.CurrentInstance;
import com.vaadin.flow.server.VaadinSession;
import org.config.IntegrationTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.tabsheet.repository.TabSheetPreferenceRepository;
import org.pacos.core.component.user.domain.User;
import org.pacos.core.component.user.repository.UserRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Transactional(value = "coreTransactionManager", propagation = Propagation.NOT_SUPPORTED)
class TabSheetConcurrentStateIntegrationTest extends IntegrationTestContext {

    private static final TabSheetStateKey KEY = new TabSheetStateKey("explorer", "concurrent");
    private static final String EMPTY = "{\"tabs\":[],\"selectedTabId\":null}";
    private static final String OPEN = "{\"tabs\":[{\"tabId\":\"one\",\"data\":\"/logs\"}],\"selectedTabId\":\"one\"}";

    @Autowired
    private TabSheetStateStore store;
    @Autowired
    private TabSheetPreferenceRepository preferences;
    @Autowired
    private UserRepository users;

    private final List<Integer> createdUsers = new ArrayList<>();

    @BeforeEach
    void verifyInfrastructure() {
        assertTrue(AopUtils.isAopProxy(store));
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
    }

    @AfterEach
    void cleanup() {
        for (int id : createdUsers) {
            preferences.findByUserIdAndPluginIdAndTabSheetIdAndStateScope(
                    id, KEY.pluginId(), KEY.tabSheetId(), "").ifPresent(preferences::delete);
            users.deleteById(id);
        }
    }

    @Test
    void whenConcurrentFirstWritesThenOnlyOneSnapshotIsCreated() throws Exception {
        UserDTO owner = createOwner();
        List<Result> results = race(owner,
                () -> store.save(KEY, 1, EMPTY, null), () -> store.save(KEY, 1, OPEN, null));

        assertSingleSavedRevision(owner, results);
    }

    @Test
    void whenConcurrentUpdatesUseSameRevisionThenOnlyOneWins() throws Exception {
        UserDTO owner = createOwner();
        String revision = withSession(owner, () -> store.save(KEY, 1, EMPTY, null));
        List<Result> results = race(owner,
                () -> store.save(KEY, 1, EMPTY, revision), () -> store.save(KEY, 1, OPEN, revision));

        assertSingleSavedRevision(owner, results);
    }

    @Test
    void whenConcurrentResetAndUpdateUseSameRevisionThenOnlyOneWins() throws Exception {
        UserDTO owner = createOwner();
        String revision = withSession(owner, () -> store.save(KEY, 1, EMPTY, null));
        List<Result> results = race(owner, () -> store.save(KEY, 1, OPEN, revision), () -> {
            store.reset(KEY, revision);
            return "reset";
        });

        assertEquals(1, results.stream().filter(Result::accepted).count());
        Result winner = results.stream().filter(Result::accepted).findFirst().orElseThrow();
        var persisted = withSession(owner, () -> store.load(KEY));
        if ("reset".equals(winner.revision())) {
            assertTrue(persisted.isEmpty());
        } else {
            assertEquals(winner.revision(), persisted.orElseThrow().revision());
            assertEquals(OPEN, persisted.orElseThrow().json());
        }
    }

    private void assertSingleSavedRevision(UserDTO owner, List<Result> results) {
        assertEquals(1, results.stream().filter(Result::accepted).count());
        var persisted = withSession(owner, () -> store.load(KEY).orElseThrow());
        assertTrue(results.stream().filter(Result::accepted)
                .anyMatch(result -> result.revision().equals(persisted.revision())));
    }

    private List<Result> race(UserDTO owner, Supplier<String> first, Supplier<String> second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            Future<Result> left = executor.submit(() -> attempt(owner, first, ready, start));
            Future<Result> right = executor.submit(() -> attempt(owner, second, ready, start));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            return List.of(left.get(30, TimeUnit.SECONDS), right.get(30, TimeUnit.SECONDS));
        } finally {
            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    private Result attempt(UserDTO owner, Supplier<String> operation, CountDownLatch ready,
            CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent test did not start");
        }
        try {
            return new Result(withSession(owner, operation));
        } catch (ConcurrentModificationException exception) {
            return new Result(null);
        }
    }

    private UserDTO createOwner() {
        User user = new User();
        user.setLogin("tabsheet-concurrent-" + UUID.randomUUID());
        user.setPasswordHash("test");
        user = users.saveAndFlush(user);
        createdUsers.add(user.getId());
        if (user.getId() == UserDTO.GUEST_ID || user.getId() == UserDTO.ADMIN_ID) {
            return createOwner();
        }
        return new UserDTO(user.getId(), user.getLogin(), null);
    }

    private static <T> T withSession(UserDTO owner, Supplier<T> operation) {
        VaadinSession vaadin = mock(VaadinSession.class);
        when(vaadin.getAttribute(UserSession.class)).thenReturn(new UserSession(owner));
        CurrentInstance.set(VaadinSession.class, vaadin);
        try {
            return operation.get();
        } finally {
            CurrentInstance.clearAll();
        }
    }

    private record Result(String revision) {
        boolean accepted() {
            return revision != null;
        }
    }
}
