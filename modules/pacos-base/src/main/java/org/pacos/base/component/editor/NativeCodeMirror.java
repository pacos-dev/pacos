package org.pacos.base.component.editor;

import com.vaadin.flow.component.AbstractSinglePropertyField;
import com.vaadin.flow.component.Tag;
import com.vaadin.flow.component.ClientCallable;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UIDetachedException;
import com.vaadin.flow.component.dependency.JsModule;
import com.vaadin.flow.component.dependency.NpmPackage;
import org.pacos.base.utils.ObjectMapperUtils;
import org.vaadin.addons.variablefield.data.Scope;
import tools.jackson.databind.node.ArrayNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.lang.ref.WeakReference;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Code mirror implementation.
 */
@Tag("native-code-editor")
@NpmPackage(value = "@codemirror/state", version = "6.7.6")
@NpmPackage(value = "@codemirror/language", version = "6.13.1")
@NpmPackage(value = "@codemirror/view", version = "6.44.3")
@NpmPackage(value = "@codemirror/lang-xml", version = "6.1.0")
@NpmPackage(value = "@codemirror/lang-json", version = "6.0.2")
@NpmPackage(value = "@codemirror/lang-html", version = "6.4.12")
@NpmPackage(value = "@codemirror/lang-javascript", version = "6.2.5")
@NpmPackage(value = "@codemirror/lang-java", version = "6.0.3")
@NpmPackage(value = "@codemirror/lang-sql", version = "6.10.0")
@NpmPackage(value = "@codemirror/autocomplete", version = "6.20.4")
@NpmPackage(value = "codemirror", version = "6.0.2")
@NpmPackage(value = "@lezer/highlight", version = "1.2.5")
@JsModule("./js/codemirror/editor.js")
public class NativeCodeMirror extends AbstractSinglePropertyField<NativeCodeMirror,
        String> {

    private static final String VALUE_VARIABLE = "value";

    private transient CompletionProvider completionProvider;
    private transient CompletableFuture<CompletionResult> pendingCompletion;
    private long completionGeneration;

    public NativeCodeMirror() {
        super(VALUE_VARIABLE, "", false);
        //the listener updates current value in the fly
        getElement().addEventListener("value-changed", event -> {
        }).addEventData("event.detail.value");

        setId("native-editor");
        getElement().getStyle().set("width", "100%");
        getElement().getStyle().set("height", "100%");
        getElement().setProperty("lang", ContentMode.JSON.name());
    }

    public NativeCodeMirror(List<Scope> scopes) {
        this();
        if (scopes != null) {
            List<Scope> neutralScopes = new ArrayList<>(scopes.size());
            for (Scope scope : scopes) {
                neutralScopes.add(copyScope(scope));
            }
            ArrayNode scopeArray = ObjectMapperUtils.getMapper(Scope.class).valueToTree(neutralScopes);
            getElement().setPropertyJson("scope", scopeArray);
        }
    }

    private static Scope copyScope(Scope scope) {
        return scope == null ? null : new Scope(scope.getName(), scope.getId(),
                scope.getScopeIcon(), scope.getCssColor());
    }

    /**
     * Configure language in which the editor text should be formatted during initialization
     */
    public NativeCodeMirror withLanguage(ContentMode language) {
        getElement().setProperty("lang", language.name());
        return this;
    }

    /**
     * Read current value. The result depends on fetching mode
     */
    @Override
    public String getValue() {
        return Objects.requireNonNullElse(getElement().getProperty(VALUE_VARIABLE), "");
    }

    /**
     * Send value to the editor
     */
    //@Server -> @Client
    @Override
    public void setValue(String value) {
        getElement().setProperty(VALUE_VARIABLE, Objects.requireNonNullElse(value, ""));
    }

    /**
     * Change the language in which the editor text should be formatted
     */
    public void setLanguage(ContentMode language) {
        getElement().executeJs("this.setLanguage($0)", language.name());
    }

    /**
     * Add additional completions to this instance of codeMirror.
     * List will be displayed after insert ctrl+space
     */
    public NativeCodeMirror withCompletion(List<CompleteBean> completion) {
        getElement().setPropertyList("completition", completion);
        return this;
    }

    public NativeCodeMirror withCompletionProvider(CompletionProvider provider) {
        invalidateCompletion();
        completionProvider = provider;
        getElement().setProperty("dynamicCompletion", provider != null);
        return this;
    }

    @ClientCallable
    public void requestCompletion(String requestId, String document, int cursor, boolean explicit) {
        invalidateCompletion();
        if (completionProvider == null || document == null || document.length() > 262144
                || cursor < 0 || cursor > document.length() || getUI().isEmpty()) {
            publishCompletion(requestId, null);
            return;
        }
        long generation = completionGeneration;
        try {
            var stage = completionProvider.complete(new CompletionRequest(document, cursor, explicit));
            var future = new CompletableFuture<CompletionResult>();
            pendingCompletion = future;
            stage.whenComplete((result, error) -> {
                if (error == null) {
                    future.complete(result);
                } else {
                    future.completeExceptionally(error);
                }
            });
            var reference = new WeakReference<>(this);
            int length = document.length();
            future.orTimeout(2, TimeUnit.SECONDS).whenComplete((result, error) -> {
                if (!(error instanceof CancellationException)) {
                    deliverCompletion(reference, generation, requestId, cursor, length,
                            error == null ? result : null);
                }
            });
        } catch (RuntimeException exception) {
            publishCompletion(requestId, null);
        }
    }

    private static void deliverCompletion(WeakReference<NativeCodeMirror> reference, long generation,
                                          String requestId, int cursor, int length, CompletionResult result) {
        var editor = reference.get();
        if (editor == null) {
            return;
        }
        try {
            editor.getUI().ifPresent(ui -> ui.access(() -> {
                var target = reference.get();
                if (target != null && target.isAttached() && target.completionGeneration == generation) {
                    target.pendingCompletion = null;
                    target.publishCompletion(requestId, validResult(result, cursor, length));
                }
            }));
        } catch (UIDetachedException ignored) {
            // The session closed before the completion could be delivered.
        }
    }

    static CompletionResult validResult(CompletionResult result, int cursor, int length) {
        if (result == null || result.from() > cursor || result.to() < cursor || result.to() > length) {
            return null;
        }
        return new CompletionResult(result.from(), result.to(),
                result.items().subList(0, Math.min(100, result.items().size())));
    }

    private void publishCompletion(String requestId, CompletionResult result) {
        getElement().executeJs("this.receiveCompletion($0, $1)", requestId,
                ObjectMapperUtils.getMapper(CompletionResult.class).valueToTree(result));
    }

    private void invalidateCompletion() {
        completionGeneration++;
        var previous = pendingCompletion;
        pendingCompletion = null;
        if (previous != null) {
            previous.cancel(false);
        }
    }

    @Override
    protected void onDetach(DetachEvent event) {
        invalidateCompletion();
        super.onDetach(event);
    }

    /**
     * Get selected area of the editor
     */
    public void getRangeSelection(RangeSelectListener listener) {
        getElement().executeJs(
                        "return this.getValueWithRangeSelection()")
                .then(List.class, e -> rangeSelectionCallback(e, listener));
    }

    void rangeSelectionCallback(List<Object> list, RangeSelectListener listener) {
        String contentCode = list.get(0).toString();
        int rangeFrom = (int)list.get(1);
        int rangeTo = (int)list.get(2);
        final RangeSelect value = new RangeSelect(contentCode, rangeFrom, rangeTo);
        listener.rangeSelect(value);
    }

}

