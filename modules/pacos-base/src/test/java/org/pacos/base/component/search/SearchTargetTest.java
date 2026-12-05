package org.pacos.base.component.search;

import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class SearchTargetTest {

    @Test
    void whenDefaultClearInvokedThenAllowTargetWithoutPresentationState() {
        SearchTarget<String, String> target = (match, occurrence, query, current) ->
                CompletableFuture.completedFuture(true);
        assertDoesNotThrow(target::clear);
    }
}
