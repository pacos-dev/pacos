package org.pacos.common.view.search;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchNavigationMode;
import org.pacos.base.component.search.SearchScope;
import org.pacos.base.component.search.SearchState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchControllerTest {

    private final List<CompletableFuture<List<SearchMatch<String, Integer>>>> requests = new ArrayList<>();
    private final List<SearchState<String, Integer>> states = new ArrayList<>();
    private final SearchController<String, Integer> controller = new SearchController<>(
            (query, scope) -> {
                var future = new CompletableFuture<List<SearchMatch<String, Integer>>>();
                requests.add(future);
                return future;
            }, SearchScope.all(), Runnable::run, states::add);

    @Test
    void whenNavigateThenWrapInBothDirections() {
        searchWithTwoRows();
        controller.navigate("query", -1);
        assertEquals(2, controller.state().activeMatch().key());
        controller.navigate("query", 1);
        assertEquals(1, controller.state().activeMatch().key());
    }

    @Test
    void whenRefreshThenPreserveStableKeyAndReplaceItem() {
        searchWithTwoRows();
        controller.select(2);
        controller.refresh();
        requests.getLast().complete(List.of(match(2, "new instance"), match(1, "old")));
        assertEquals("new instance", controller.state().activeMatch().item());
        assertEquals(0, controller.state().activeIndex());
    }

    @Test
    void whenNavigateWithChangedQueryThenRejectStaleResult() {
        controller.search("old");
        controller.navigate("new", 1);
        requests.getFirst().complete(List.of(match(1, "old")));
        assertTrue(controller.state().pending());
        requests.getLast().complete(List.of(match(2, "new")));
        assertEquals(2, controller.state().activeMatch().key());
    }

    @Test
    void whenClearThenRejectLateResult() {
        controller.search("query");
        controller.search(null);
        requests.getFirst().complete(List.of(match(1, "row")));
        assertNull(controller.state().activeMatch());
        assertFalse(controller.state().pending());
    }

    @Test
    void whenCloseThenIgnoreLateResultsAndFurtherRequests() {
        controller.search("query");
        controller.close();
        requests.getFirst().complete(List.of(match(1, "row")));
        controller.search("new");
        controller.refresh();
        controller.navigate("new", 1);
        controller.select(1);
        assertEquals(1, states.size());
        assertEquals(1, requests.size());
        assertNull(controller.state().activeMatch());
    }

    @Test
    void whenProviderFailsThenPublishErrorWithoutResults() {
        controller.search("query");
        var error = new IllegalStateException("failed");
        requests.getFirst().completeExceptionally(error);
        assertSame(error, controller.state().error());
        assertTrue(controller.state().matches().isEmpty());
    }

    @Test
    void whenProviderReturnsDuplicateKeysThenRejectInvalidResult() {
        controller.search("query");
        requests.getFirst().complete(List.of(match(1, "first"), match(1, "second")));
        assertTrue(controller.state().error() instanceof IllegalArgumentException);
    }

    @Test
    void whenSelectionDoesNotMatchThenPreserveCurrentResult() {
        searchWithTwoRows();
        controller.select(99);
        controller.select(1);
        assertEquals(1, controller.state().activeMatch().key());
        assertEquals(2, states.size());
    }

    @Test
    void whenRefreshRemovesActiveRowThenSelectFirstRemainingMatch() {
        searchWithTwoRows();
        controller.select(2);
        controller.refresh();
        requests.getLast().complete(List.of(match(1, "remaining")));
        assertEquals(1, controller.state().activeMatch().key());
    }

    @Test
    void whenProviderReturnsEmptyThenNavigationIsNoOp() {
        controller.search("query");
        requests.getFirst().complete(List.of());
        controller.navigate("query", 1);
        assertEquals(-1, controller.state().activeIndex());
        assertNull(controller.state().activeMatch());
    }

    @Test
    void whenSearchSameNormalizedQueryThenDoNotRequestAgain() {
        controller.search("query");
        controller.search(" query ");
        assertEquals(1, requests.size());
    }

    @Test
    void whenNavigateOccurrencesThenVisitEveryFieldAndWrap() {
        controller.setNavigationMode(SearchNavigationMode.OCCURRENCE);
        controller.search("query");
        requests.getLast().complete(List.of(multiMatch(1), match(2, "second")));

        assertEquals(3, controller.state().resultCount());
        assertEquals(1, controller.state().resultNumber());
        controller.navigate("query", 1);
        assertEquals("body", controller.state().activeOccurrence().fieldKey());
        assertEquals(2, controller.state().resultNumber());
        controller.navigate("query", 1);
        assertEquals(2, controller.state().activeMatch().key());
        controller.navigate("query", 1);
        assertEquals(1, controller.state().resultNumber());
        controller.navigate("query", -1);
        assertEquals(3, controller.state().resultNumber());
    }

    @Test
    void whenRefreshOccurrenceThenPreserveFieldAcrossRowReorder() {
        controller.setNavigationMode(SearchNavigationMode.OCCURRENCE);
        controller.search("query");
        requests.getLast().complete(List.of(multiMatch(1), match(2, "second")));
        controller.navigate("query", 1);
        controller.refresh();
        controller.refresh();
        requests.getLast().complete(List.of(match(2, "second"), multiMatch(1)));

        assertEquals(1, controller.state().activeMatch().key());
        assertEquals("body", controller.state().activeOccurrence().fieldKey());
        assertEquals(3, controller.state().resultNumber());
    }

    @Test
    void whenSwitchNavigationModeThenKeepActiveRow() {
        searchWithTwoRows();
        controller.select(2);
        controller.setNavigationMode(SearchNavigationMode.OCCURRENCE);
        assertEquals(2, controller.state().activeMatch().key());
        assertEquals("title", controller.state().activeOccurrence().fieldKey());
        controller.setNavigationMode(SearchNavigationMode.ITEM);
        assertNull(controller.state().activeOccurrence());
        assertEquals(2, controller.state().resultNumber());
    }

    @Test
    void whenSelectActiveRowThenPreserveOccurrence() {
        controller.setNavigationMode(SearchNavigationMode.OCCURRENCE);
        controller.search("query");
        requests.getLast().complete(List.of(multiMatch(1)));
        controller.navigate("query", 1);
        controller.select(1);

        assertEquals("body", controller.state().activeOccurrence().fieldKey());
    }

    @Test
    void whenActiveFieldHasNoActiveRowThenReturnNullOccurrence() {
        var state = new SearchState<String, Integer>("query", List.of(), -1, 0,
                SearchNavigationMode.OCCURRENCE, false, null);
        assertNull(state.activeOccurrence());
    }

    private static SearchMatch<String, Integer> multiMatch(int key) {
        return new SearchMatch<>(key, "row", List.of(
                new FieldMatch("title", "Title", SearchField.Kind.ROW, null, 0, 1),
                new FieldMatch("body", "Body", SearchField.Kind.CONTENT, "editor", 2, 3)));
    }

    private void searchWithTwoRows() {
        controller.search("query");
        requests.getFirst().complete(List.of(match(1, "first"), match(2, "second")));
    }

    private static SearchMatch<String, Integer> match(int key, String item) {
        return new SearchMatch<>(key, item, List.of(
                new FieldMatch("title", "Title", SearchField.Kind.ROW, null, 0, 1)));
    }
}
