package org.pacos.e2e.completion;

import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;
import org.pacos.base.component.editor.CompleteBean;
import org.pacos.base.component.editor.CompletionResult;
import org.pacos.base.component.editor.NativeCodeMirror;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Route("completion-fixture")
public class CompletionFixture extends VerticalLayout {

    public CompletionFixture() {
        var editor = new NativeCodeMirror();
        editor.setId("completion-editor");
        editor.setValue("ord");
        editor.withCompletionProvider(request -> CompletableFuture.supplyAsync(
                () -> new CompletionResult(0, request.cursorPosition(),
                        List.of(new CompleteBean("orders", "orders", "text", ""))),
                CompletableFuture.delayedExecutor(300, TimeUnit.MILLISECONDS)));
        add(editor);
        setSizeFull();
    }
}
