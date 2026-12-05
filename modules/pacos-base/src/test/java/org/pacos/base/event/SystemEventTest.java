package org.pacos.base.event;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.html.Div;
import org.mockito.ArgumentCaptor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertSame;

class SystemEventTest {

    @Test
    void whenNotifyCalledThenInvokeSubscribedNotifierWithValue() {
        SystemEvent<TestEvent> systemEvent = new SystemEvent<>();
        AtomicReference<Object> received = new AtomicReference<>();
        Object eventValue = new Object();

        systemEvent.subscribe(TestEvent.UPDATED, received::set);
        systemEvent.notify(TestEvent.UPDATED, eventValue);

        assertSame(eventValue, received.get());
    }

    @Test
    void whenNotifierUnsubscribedThenDoNotReceiveEvents() {
        SystemEvent<TestEvent> systemEvent = new SystemEvent<>();
        AtomicReference<Object> received = new AtomicReference<>();
        Notifier notifier = received::set;
        systemEvent.subscribe(TestEvent.UPDATED, notifier);

        systemEvent.unsubscribe(TestEvent.UPDATED, notifier);
        systemEvent.notify(TestEvent.UPDATED, new Object());

        assertNull(received.get());
    }

    @Test
    void whenNotifyCalledWithoutValueThenInvokeSubscribedNotifierWithNull() {
        SystemEvent<TestEvent> systemEvent = new SystemEvent<>();
        AtomicReference<Object> received = new AtomicReference<>(new Object());
        systemEvent.subscribe(TestEvent.UPDATED, received::set);

        systemEvent.notify(TestEvent.UPDATED);

        assertNull(received.get());
    }

    @Test
    void whenComponentAttachesAndDetachesRepeatedlyThenSubscriptionFollowsLifecycle() {
        SystemEvent<TestEvent> systemEvent = new SystemEvent<>();
        Div component = mock(Div.class);
        AtomicInteger calls = new AtomicInteger();

        systemEvent.subscribeOnAttached(component, TestEvent.UPDATED, value -> calls.incrementAndGet());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<ComponentEventListener<AttachEvent>> attach = ArgumentCaptor.forClass(ComponentEventListener.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<ComponentEventListener<DetachEvent>> detach = ArgumentCaptor.forClass(ComponentEventListener.class);
        verify(component).addAttachListener(attach.capture());
        verify(component).addDetachListener(detach.capture());

        systemEvent.notify(TestEvent.UPDATED);
        assertEquals(0, calls.get());

        for (int cycle = 1; cycle <= 3; cycle++) {
            attach.getValue().onComponentEvent(mock(AttachEvent.class));
            systemEvent.notify(TestEvent.UPDATED);
            assertEquals(cycle, calls.get());

            detach.getValue().onComponentEvent(mock(DetachEvent.class));
            systemEvent.notify(TestEvent.UPDATED);
            assertEquals(cycle, calls.get());
        }
    }

    @Test
    void whenSubscribeOnAttachedWithAttachedComponentThenRejectRegistration() {
        SystemEvent<TestEvent> systemEvent = new SystemEvent<>();
        Div component = mock(Div.class);
        when(component.isAttached()).thenReturn(true);
        Notifier notifier = mock(Notifier.class);

        assertThrows(UnsupportedOperationException.class,
                () -> systemEvent.subscribeOnAttached(component, TestEvent.UPDATED, notifier));
    }

    @Test
    void whenSubscribeWithNullEventTypeThenRejectRegistration() {
        SystemEvent<TestEvent> systemEvent = new SystemEvent<>();
        Notifier notifier = mock(Notifier.class);

        assertThrows(NullPointerException.class, () -> systemEvent.subscribe(null, notifier));
    }

    @Test
    void whenUnsubscribeWithNullEventTypeThenRejectOperation() {
        SystemEvent<TestEvent> systemEvent = new SystemEvent<>();
        Notifier notifier = mock(Notifier.class);

        assertThrows(NullPointerException.class, () -> systemEvent.unsubscribe(null, notifier));
    }

    @Test
    void whenNotifyWithNullEventTypeThenRejectPublication() {
        SystemEvent<TestEvent> systemEvent = new SystemEvent<>();

        assertThrows(NullPointerException.class, () -> systemEvent.notify(null));
    }

    @Test
    void whenSubscribeEventObjectThenUnsubscribeRemovesItsNotifier() {
        SystemEvent<TestEvent> systemEvent = new SystemEvent<>();
        AtomicInteger calls = new AtomicInteger();
        Event<TestEvent> event = new Event<>(TestEvent.UPDATED, value -> calls.incrementAndGet());
        systemEvent.subscribe(event);
        systemEvent.notify(TestEvent.UPDATED);
        systemEvent.unsubscribe(event);

        systemEvent.notify(TestEvent.UPDATED);

        assertEquals(1, calls.get());
    }

    private enum TestEvent implements EventType {
        UPDATED
    }
}
