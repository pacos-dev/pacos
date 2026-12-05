package org.pacos.base.event;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventPublisherTest {

    @Test
    void whenSubscribeEventThenItsTriggeredWhenNotify() {
        EventPublisher<TestEvent> eventPublisher = new EventPublisher<>();
        AtomicInteger atomicInteger = new AtomicInteger();
        atomicInteger.set(0);

        eventPublisher.subscribe(TestEvent.MY_EVENT, e -> atomicInteger.set((int) e));

        eventPublisher.notify(TestEvent.MY_EVENT, 100);

        assertEquals(100, atomicInteger.get());
    }

    @Test
    void whenNotifyThenSendNullValue() {
        EventPublisher<TestEvent> eventPublisher = new EventPublisher<>();
        AtomicInteger triggerCount = new AtomicInteger();
        triggerCount.set(0);

        eventPublisher.subscribe(TestEvent.MY_EVENT, e -> {
            triggerCount.set(triggerCount.get() + 1);
            assertNull(e);
        });

        eventPublisher.notify(TestEvent.MY_EVENT);

        assertEquals(1, triggerCount.get());
    }

    @Test
    void whenEventIsNotSubscribedThenNoExceptionWhenNotify() {
        EventPublisher<TestEvent> eventPublisher = new EventPublisher<>();
        assertDoesNotThrow(() -> eventPublisher.notify(TestEvent.MY_EVENT));
    }

    @Test
    void whenEventIsNotSubscribedThenNoExceptionWhenNotifyWithListener() {
        EventPublisher<TestEvent> eventPublisher = new EventPublisher<>();
        assertDoesNotThrow(() -> eventPublisher.notify(TestEvent.MY_EVENT, "100"));
    }

    @Test
    void whenExceptionDuringProcessingEventThenNoImpactOnEventPublisher() {
        EventPublisher<TestEvent> eventPublisher = new EventPublisher<>();
        AtomicInteger triggerCount = new AtomicInteger();
        triggerCount.set(0);

        eventPublisher.subscribe(TestEvent.MY_EVENT, e -> {
            triggerCount.set(triggerCount.get() + 1);
            throw new RuntimeException("test");
        });
        eventPublisher.subscribe(TestEvent.MY_EVENT, e -> {
            triggerCount.set(triggerCount.get() + 1);
        });

        assertDoesNotThrow(() -> eventPublisher.notify(TestEvent.MY_EVENT));

        assertEquals(2, triggerCount.get());
    }

    @Test
    void whenSubscribeMultipleListenersThenRegistrationOrderIsPreserved() {
        EventPublisher<TestEvent> publisher = new EventPublisher<>();
        List<Integer> calls = new ArrayList<>();
        publisher.subscribe(TestEvent.MY_EVENT, value -> calls.add(1));
        publisher.subscribe(TestEvent.MY_EVENT, value -> calls.add(2));
        publisher.subscribe(TestEvent.MY_SECOND_EVENT, value -> calls.add(3));

        publisher.notify(TestEvent.MY_EVENT);

        assertEquals(List.of(1, 2), calls);
    }

    @Test
    void whenSubscribeSameListenerTwiceThenEachRegistrationIsPreserved() {
        EventPublisher<TestEvent> publisher = new EventPublisher<>();
        AtomicInteger calls = new AtomicInteger();
        Notifier listener = value -> calls.incrementAndGet();
        publisher.subscribe(TestEvent.MY_EVENT, listener);
        publisher.subscribe(TestEvent.MY_EVENT, listener);

        publisher.notify(TestEvent.MY_EVENT);
        assertEquals(2, calls.get());

        publisher.unsubscribe(TestEvent.MY_EVENT, listener);
        publisher.notify(TestEvent.MY_EVENT);
        assertEquals(3, calls.get());

        publisher.unsubscribe(TestEvent.MY_EVENT, listener);
        publisher.notify(TestEvent.MY_EVENT);
        assertEquals(3, calls.get());
    }

    @Test
    void whenNotifyThenListenerRunsOnCallingThread() {
        EventPublisher<TestEvent> publisher = new EventPublisher<>();
        AtomicReference<Thread> thread = new AtomicReference<>();
        publisher.subscribe(TestEvent.MY_EVENT, value -> thread.set(Thread.currentThread()));

        publisher.notify(TestEvent.MY_EVENT);

        assertSame(Thread.currentThread(), thread.get());
    }

    @Test
    void whenListenerUnsubscribesItselfThenRemainingListenersAreCalled() {
        EventPublisher<TestEvent> publisher = new EventPublisher<>();
        AtomicInteger remainingCalls = new AtomicInteger();
        AtomicInteger selfCalls = new AtomicInteger();
        Notifier listener = new Notifier() {
            @Override
            public void notify(Object value) {
                selfCalls.incrementAndGet();
                publisher.unsubscribe(TestEvent.MY_EVENT, this);
            }
        };
        publisher.subscribe(TestEvent.MY_EVENT, listener);
        publisher.subscribe(TestEvent.MY_EVENT, value -> remainingCalls.incrementAndGet());

        publisher.notify(TestEvent.MY_EVENT);
        publisher.notify(TestEvent.MY_EVENT);

        assertEquals(1, selfCalls.get());
        assertEquals(2, remainingCalls.get());
    }

    @Test
    void whenSubscriptionsChangeDuringNotifyThenCurrentSnapshotIsPreserved() throws Exception {
        EventPublisher<TestEvent> publisher = new EventPublisher<>();
        CountDownLatch callbackEntered = new CountDownLatch(1);
        CountDownLatch callbackReleased = new CountDownLatch(1);
        AtomicInteger removedCalls = new AtomicInteger();
        AtomicInteger addedCalls = new AtomicInteger();
        Notifier removed = value -> removedCalls.incrementAndGet();
        publisher.subscribe(TestEvent.MY_EVENT, value -> {
            callbackEntered.countDown();
            await(callbackReleased);
        });
        publisher.subscribe(TestEvent.MY_EVENT, removed);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> notification = executor.submit(() -> publisher.notify(TestEvent.MY_EVENT));
            assertTrue(callbackEntered.await(5, TimeUnit.SECONDS));
            Future<?> modification = executor.submit(() -> {
                publisher.unsubscribe(TestEvent.MY_EVENT, removed);
                publisher.subscribe(TestEvent.MY_EVENT, value -> addedCalls.incrementAndGet());
            });
            modification.get(5, TimeUnit.SECONDS);
            callbackReleased.countDown();
            notification.get(5, TimeUnit.SECONDS);

            assertEquals(1, removedCalls.get());
            assertEquals(0, addedCalls.get());

            publisher.notify(TestEvent.MY_EVENT);
            assertEquals(1, removedCalls.get());
            assertEquals(1, addedCalls.get());
        } finally {
            callbackReleased.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void whenModifySubscriptionsConcurrentlyThenNoRegistrationsAreLost() throws Exception {
        int workers = 4;
        int iterations = 100;
        ExecutorService executor = Executors.newFixedThreadPool(workers + 1);
        try {
            for (int round = 0; round < 10; round++) {
                EventPublisher<TestEvent> publisher = new EventPublisher<>();
                AtomicInteger stableCalls = new AtomicInteger();
                AtomicInteger retainedCalls = new AtomicInteger();
                AtomicInteger removedCalls = new AtomicInteger();
                publisher.subscribe(TestEvent.MY_SECOND_EVENT, value -> stableCalls.incrementAndGet());
                CountDownLatch start = new CountDownLatch(1);
                List<Future<?>> tasks = new ArrayList<>();
                for (int worker = 0; worker < workers; worker++) {
                    tasks.add(executor.submit(() -> {
                        await(start);
                        for (int i = 0; i < iterations; i++) {
                            Notifier temporary = value -> removedCalls.incrementAndGet();
                            publisher.subscribe(TestEvent.MY_EVENT, temporary);
                            publisher.subscribe(TestEvent.MY_EVENT, value -> retainedCalls.incrementAndGet());
                            publisher.unsubscribe(TestEvent.MY_EVENT, temporary);
                        }
                    }));
                }
                tasks.add(executor.submit(() -> {
                    await(start);
                    for (int i = 0; i < iterations; i++) {
                        publisher.notify(TestEvent.MY_EVENT);
                        publisher.notify(TestEvent.MY_SECOND_EVENT);
                    }
                }));
                start.countDown();
                for (Future<?> task : tasks) {
                    task.get(10, TimeUnit.SECONDS);
                }
                assertEquals(iterations, stableCalls.get());
                retainedCalls.set(0);
                removedCalls.set(0);

                publisher.notify(TestEvent.MY_EVENT);

                assertEquals(workers * iterations, retainedCalls.get());
                assertEquals(0, removedCalls.get());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }

    enum TestEvent implements EventType {
        MY_EVENT,
        MY_SECOND_EVENT;
    }
}