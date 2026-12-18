package org.pacos.base.component.editor;

import com.vaadin.flow.component.UI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.lang.ref.WeakReference;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

@EnabledIfSystemProperty(named = "pacos.completion.retention", matches = "true")
class CompletionRetentionTest {

    @Test
    void whenProviderRemainsPendingThenEditorCanBeCollected() throws InterruptedException {
        var pending = new CompletableFuture<CompletionResult>();
        var reference = requestCompletion(pending);
        try {
            for (int attempt = 0; attempt < 100 && !reference.refersTo(null); attempt++) {
                System.gc();
                Thread.sleep(50);
            }
            assertNull(reference.get());
        } finally {
            pending.complete(null);
        }
    }

    private WeakReference<NativeCodeMirror> requestCompletion(CompletableFuture<CompletionResult> pending) {
        var editor = new NativeCodeMirror() {
            @Override
            public Optional<UI> getUI() {
                return Optional.of(mock(UI.class));
            }
        };
        editor.withCompletionProvider(request -> pending);
        editor.requestCompletion("retention", "ord", 3, true);
        editor.withCompletionProvider(null);
        return new WeakReference<>(editor);
    }
}
