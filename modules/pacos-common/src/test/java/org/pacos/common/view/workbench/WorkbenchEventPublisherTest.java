package org.pacos.common.view.workbench;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.pacos.base.component.workbench.WorkbenchEvent;
import org.pacos.base.component.workbench.WorkbenchState;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorkbenchEventPublisherTest {

    private final WorkbenchEventPublisher publisher = new WorkbenchEventPublisher();
    private final WorkbenchState state = new WorkbenchState(Map.of(), Map.of(), Map.of(), Map.of());
    private final WorkbenchEvent first = new WorkbenchEvent(WorkbenchEvent.Kind.ACTIVATED, "first", null, state, state);
    private final WorkbenchEvent second = new WorkbenchEvent(WorkbenchEvent.Kind.HIDDEN, "second", null, state, state);

    @Test
    void whenListenerPublishesAnotherEventThenDeliverInOrderToAllListeners() {
        List<String> delivered = new ArrayList<>();
        publisher.add(event -> {
            delivered.add("A:" + event.viewId());
            if (event == first) {
                publisher.publish(second);
            }
        });
        publisher.add(event -> delivered.add("B:" + event.viewId()));

        publisher.publish(first);

        assertEquals(List.of("A:first", "B:first", "A:second", "B:second"), delivered);
    }

    @Test
    void whenListenerFailsThenContinueDeliveringOtherListeners() {
        List<WorkbenchEvent> delivered = new ArrayList<>();
        publisher.add(event -> {
            throw new IllegalStateException("Listener failed");
        });
        publisher.add(delivered::add);

        publisher.publish(first);
        publisher.publish(second);

        assertEquals(List.of(first, second), delivered);
    }

    @Test
    void whenRemoveSubscriptionThenKeepIndependentRegistrations() {
        List<WorkbenchEvent> delivered = new ArrayList<>();
        var firstSubscription = publisher.add(delivered::add);
        publisher.add(delivered::add);
        firstSubscription.remove();
        firstSubscription.remove();

        publisher.publish(first);

        assertEquals(List.of(first), delivered);
    }

    @Test
    void whenDisposedDuringPublicationThenDiscardQueuedEventsAndRemainingListeners() {
        List<WorkbenchEvent> delivered = new ArrayList<>();
        publisher.add(event -> {
            delivered.add(event);
            publisher.publish(second);
            publisher.dispose();
        });
        publisher.add(delivered::add);

        publisher.publish(first);
        publisher.publish(second);

        assertEquals(List.of(first), delivered);
    }
}
