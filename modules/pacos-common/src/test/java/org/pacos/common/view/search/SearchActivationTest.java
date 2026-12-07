package org.pacos.common.view.search;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchNavigationMode;
import org.pacos.base.component.search.SearchState;
import org.pacos.base.component.search.SearchTarget;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchActivationTest {

    private final List<BooleanSupplier> guards = new ArrayList<>();
    private final List<CompletableFuture<Boolean>> requests = new ArrayList<>();
    private final List<SearchActivation.Outcome> outcomes = new ArrayList<>();
    private int clears;
    private Runnable afterClear = () -> {};
    private final SearchActivation<String, Integer> activation = new SearchActivation<>(
            new SearchTarget<String, Integer>() {
                @Override
                public CompletionStage<Boolean> reveal(SearchMatch<String, Integer> match,
                        FieldMatch occurrence, String query, BooleanSupplier isCurrent) {
                    guards.add(isCurrent);
                    var future = new CompletableFuture<Boolean>();
                    requests.add(future);
                    return future;
                }

                @Override
                public void clear() {
                    clears++;
                    afterClear.run();
                }
            }, Runnable::run, outcomes::add);

    @Test
    void whenActivateNewResultThenInvalidatePreviousReveal() {
        activation.activate(state(1));
        activation.activate(state(2));
        assertFalse(guards.getFirst().getAsBoolean());
        assertTrue(guards.getLast().getAsBoolean());
        requests.getFirst().complete(true);
        assertTrue(outcomes.isEmpty());
        requests.getLast().complete(true);
        assertEquals(SearchActivation.Status.ACCEPTED, outcomes.getFirst().status());
    }

    @Test
    void whenActivationRejectedThenReportRejection() {
        activation.activate(state(1));
        requests.getFirst().complete(false);
        assertEquals(SearchActivation.Status.REJECTED, outcomes.getFirst().status());
    }

    @Test
    void whenActivationFailsThenReportFailure() {
        activation.activate(state(1));
        requests.getFirst().completeExceptionally(new IllegalStateException());
        assertEquals(SearchActivation.Status.FAILED, outcomes.getFirst().status());
    }

    @Test
    void whenClearQueryThenInvalidatePendingActivation() {
        activation.activate(state(1));
        activation.activate(new SearchState<>("", List.of(), -1, -1,
                SearchNavigationMode.ITEM, false, null));
        assertFalse(guards.getFirst().getAsBoolean());
        assertEquals(2, clears);
        requests.getFirst().complete(true);
        assertTrue(outcomes.isEmpty());
    }

    @Test
    void whenCloseThenClearOnceAndIgnoreLateActivation() {
        activation.activate(state(1));
        activation.close();
        activation.close();
        activation.activate(state(2));
        assertFalse(guards.getFirst().getAsBoolean());
        assertEquals(2, clears);
        requests.getFirst().complete(true);
        assertTrue(outcomes.isEmpty());
        assertEquals(1, requests.size());
    }

    @Test
    void whenInvalidateThenIgnorePendingResultWithoutClearingPresentation() {
        activation.activate(state(1));
        activation.invalidate();
        requests.getFirst().complete(true);

        assertFalse(guards.getFirst().getAsBoolean());
        assertTrue(outcomes.isEmpty());
        assertEquals(1, clears);
    }

    @Test
    void whenPendingStateActivatedThenDoNotRevealResult() {
        var previous = state(1);
        activation.activate(new SearchState<>("query", previous.matches(), 0, -1,
                SearchNavigationMode.ITEM, true, null));

        assertTrue(requests.isEmpty());
        assertEquals(1, clears);
    }

    @Test
    void whenClearInvalidatesActivationThenDoNotRevealResult() {
        afterClear = activation::invalidate;
        activation.activate(state(1));
        assertTrue(requests.isEmpty());
        assertTrue(outcomes.isEmpty());
    }

    @Test
    void whenClearClosesActivationThenDoNotRevealResult() {
        afterClear = activation::close;
        activation.activate(state(1));
        assertTrue(requests.isEmpty());
        assertTrue(outcomes.isEmpty());
    }

    private static SearchState<String, Integer> state(int key) {
        var match = new SearchMatch<>(key, "row", List.of(
                new FieldMatch("title", "Title", SearchField.Kind.ROW, null, 0, 1)));
        return new SearchState<>("query", List.of(match), 0, -1,
                SearchNavigationMode.ITEM, false, null);
    }
}
