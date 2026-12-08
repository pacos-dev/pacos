package org.pacos.core.component.plugin.manager.data;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PluginShutdownTimeoutTest {

    @Test
    void whenShutdownTimesOutThenRetryWaitsForSameActionAndConsumesLateSuccess() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var executions = new AtomicInteger();
        var interrupted = new AtomicBoolean();
        var waitMillis = new AtomicLong(50);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var shutdown = new PluginShutdownTimeout(executor, waitMillis::get);
            Runnable action = () -> {
                executions.incrementAndGet();
                entered.countDown();
                awaitRelease(release, interrupted);
            };
            try {
                var failure = assertThrows(IllegalStateException.class, () -> shutdown.run("prepare", action));
                assertInstanceOf(TimeoutException.class, failure.getCause());
                assertTrue(entered.await(5, TimeUnit.SECONDS));

                assertThrows(IllegalStateException.class, () -> shutdown.run("prepare", action));
                assertEquals(1, executions.get());
                assertFalse(interrupted.get());
            } finally {
                release.countDown();
            }
            executor.submit(() -> {}).get(5, TimeUnit.SECONDS);
            waitMillis.set(5_000);

            shutdown.run("prepare", action);

            assertEquals(1, executions.get());
            assertFalse(interrupted.get());
            shutdown.run("next phase", executions::incrementAndGet);
            assertEquals(2, executions.get());
        }
    }

    @Test
    void whenTimedOutActionFailsLaterThenReportItsFailureBeforeAllowingNewAttempt() throws Exception {
        var release = new CountDownLatch(1);
        var waitMillis = new AtomicLong(50);
        var executions = new AtomicInteger();
        var originalFailure = new IllegalStateException("Still in use");
        try (var executor = Executors.newSingleThreadExecutor()) {
            var shutdown = new PluginShutdownTimeout(executor, waitMillis::get);
            Runnable action = () -> {
                if (executions.incrementAndGet() == 1) {
                    awaitRelease(release, new AtomicBoolean());
                    throw originalFailure;
                }
            };
            try {
                assertThrows(IllegalStateException.class, () -> shutdown.run("prepare", action));
            } finally {
                release.countDown();
            }
            executor.submit(() -> {}).get(5, TimeUnit.SECONDS);
            waitMillis.set(5_000);

            assertSame(originalFailure, assertThrows(IllegalStateException.class,
                    () -> shutdown.run("prepare", action)));
            assertEquals(1, executions.get());

            shutdown.run("prepare", action);

            assertEquals(2, executions.get());
        }
    }

    @Test
    void whenWaitingThreadIsInterruptedThenPreservePendingActionAndInterruptFlag() throws Exception {
        var release = new CountDownLatch(1);
        var executions = new AtomicInteger();
        var interrupted = new AtomicBoolean();
        try (var executor = Executors.newSingleThreadExecutor()) {
            var shutdown = new PluginShutdownTimeout(executor, () -> 5_000);
            Runnable action = () -> {
                executions.incrementAndGet();
                awaitRelease(release, interrupted);
            };
            try {
                Thread.currentThread().interrupt();
                var failure = assertThrows(IllegalStateException.class, () -> shutdown.run("prepare", action));
                assertInstanceOf(InterruptedException.class, failure.getCause());
                assertTrue(Thread.currentThread().isInterrupted());
            } finally {
                Thread.interrupted();
                release.countDown();
            }
            shutdown.run("prepare", action);

            assertEquals(1, executions.get());
            assertFalse(interrupted.get());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "invalid", "9223372036854775808"})
    void whenTimeoutConfigurationIsInvalidThenRejectBeforeSubmittingAction(String configured) {
        ExecutorService executor = mock(ExecutorService.class);
        var shutdown = new PluginShutdownTimeout(executor,
                () -> PluginShutdownTimeout.parseTimeoutMillis(configured));
        Runnable action = mock(Runnable.class);

        assertThrows(IllegalStateException.class, () -> shutdown.run("prepare", action));

        verifyNoInteractions(executor, action);
    }

    @Test
    void whenTimeoutConfigurationIsMissingOrPositiveThenUseExpectedDuration() {
        assertEquals(30_000L, PluginShutdownTimeout.parseTimeoutMillis(null));
        assertEquals(250L, PluginShutdownTimeout.parseTimeoutMillis("250"));
    }

    @Test
    void whenExecutorRejectsSubmissionThenDoNotRetainPhantomPendingAction() {
        ExecutorService executor = mock(ExecutorService.class);
        var shutdown = new PluginShutdownTimeout(executor, () -> 5_000);
        var executions = new AtomicInteger();
        var completed = CompletableFuture.completedFuture(null);
        when(executor.submit(any(Runnable.class))).thenThrow(new RejectedExecutionException("Workers busy"))
                .thenAnswer(invocation -> {
                    invocation.getArgument(0, Runnable.class).run();
                    return completed;
                });

        assertThrows(RejectedExecutionException.class, () -> shutdown.run("prepare", executions::incrementAndGet));
        assertEquals(0, executions.get());

        shutdown.run("prepare", executions::incrementAndGet);

        assertEquals(1, executions.get());
    }

    @Test
    void whenActionThrowsErrorThenReportFailureWithoutLosingRetryability() {
        var error = new AssertionError("Cleanup error");
        try (var executor = Executors.newSingleThreadExecutor()) {
            var shutdown = new PluginShutdownTimeout(executor, () -> 5_000);
            var failure = assertThrows(IllegalStateException.class, () -> shutdown.run("prepare", () -> {
                throw error;
            }));
            assertSame(error, failure.getCause());

            shutdown.run("prepare", () -> {});
        }
    }

    private static void awaitRelease(CountDownLatch release, AtomicBoolean interrupted) {
        try {
            if (!release.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Test did not release action");
            }
        } catch (InterruptedException failure) {
            interrupted.set(true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException(failure);
        }
    }
}
