package org.pacos.common.view.search;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchTarget;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.common.view.tab.PacosEditorTabSheet;

/** Optional composition of row navigation with editor activation.
 * Consumer callbacks resolve document identity and field-specific presentation.
 * No document is created before the row is revealed and the request is current.
 */
public final class EditorSearchAdapter<T, K, D> implements SearchTarget<T, K> {

    @FunctionalInterface
    public interface ContentReveal<D> {
        CompletionStage<Boolean> reveal(EditorDocument<D> document, FieldMatch occurrence,
                String query, BooleanSupplier isCurrent);
    }

    private final SearchTarget<T, K> rowTarget;
    private final PacosEditorTabSheet<D> sheet;
    private final BiFunction<SearchMatch<T, K>, FieldMatch, D> documentKey;
    private final Function<D, EditorDocument<D>> documentFactory;
    private final ContentReveal<D> contentReveal;
    private final Runnable clearContent;
    private final Executor executor;

    public EditorSearchAdapter(SearchTarget<T, K> rowTarget, PacosEditorTabSheet<D> sheet,
            BiFunction<SearchMatch<T, K>, FieldMatch, D> documentKey, Function<D, EditorDocument<D>> documentFactory,
            ContentReveal<D> contentReveal, Runnable clearContent, Executor executor) {
        this.rowTarget = Objects.requireNonNull(rowTarget);
        this.sheet = Objects.requireNonNull(sheet);
        this.documentKey = Objects.requireNonNull(documentKey);
        this.documentFactory = Objects.requireNonNull(documentFactory);
        this.contentReveal = Objects.requireNonNull(contentReveal);
        this.clearContent = Objects.requireNonNull(clearContent);
        this.executor = Objects.requireNonNull(executor);
    }

    @Override
    public CompletionStage<Boolean> reveal(SearchMatch<T, K> match, FieldMatch occurrence,
            String query, BooleanSupplier isCurrent) {
        if (!isCurrent.getAsBoolean()) {
            return rejected();
        }
        FieldMatch content;
        if (occurrence == null) {
            content = match.fields().stream().filter(field -> field.kind() == SearchField.Kind.CONTENT)
                    .findFirst().orElse(null);
        } else {
            content = occurrence.kind() == SearchField.Kind.CONTENT ? occurrence : null;
        }
        return rowTarget.reveal(match, occurrence, query, isCurrent)
                .thenComposeAsync(accepted -> {
                    if (!Boolean.TRUE.equals(accepted) || !isCurrent.getAsBoolean()) {
                        return rejected();
                    }
                    return content == null ? CompletableFuture.completedFuture(true)
                            : activateDocument(match, content, query, isCurrent);
                }, executor);
    }

    private CompletionStage<Boolean> activateDocument(SearchMatch<T, K> match, FieldMatch content,
            String query, BooleanSupplier isCurrent) {
        D key = documentKey.apply(match, content);
        if (key == null || sheet.isBusy() || !isCurrent.getAsBoolean()) {
            return rejected();
        }
        var existing = sheet.find(key);
        CompletionStage<Boolean> selection;
        if (existing.isPresent()) {
            selection = sheet.select(key);
        } else {
            EditorDocument<D> document = documentFactory.apply(key);
            if (document == null) {
                return rejected();
            }
            if (!Objects.equals(key, document.key()) || !isCurrent.getAsBoolean()) {
                document.dispose();
                return rejected();
            }
            selection = sheet.openOrSelect(document);
        }
        return selection.thenComposeAsync(accepted -> {
            if (!Boolean.TRUE.equals(accepted) || !isCurrent.getAsBoolean()
                    || !Objects.equals(key, sheet.selectedKey())) {
                return rejected();
            }
            return sheet.find(key).map(document -> contentReveal.reveal(document, content, query,
                    () -> isCurrent.getAsBoolean() && Objects.equals(key, sheet.selectedKey())))
                    .orElseGet(EditorSearchAdapter::rejected);
        }, executor);
    }

    private static CompletionStage<Boolean> rejected() {
        return CompletableFuture.completedFuture(false);
    }

    @Override
    public void clear() {
        try {
            rowTarget.clear();
        } finally {
            clearContent.run();
        }
    }
}
