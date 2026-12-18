package org.pacos.base.component.editor;

import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.UIDetachedException;
import com.vaadin.flow.component.page.PendingJavaScriptResult;
import com.vaadin.flow.dom.Element;
import com.vaadin.flow.server.Command;
import tools.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.vaadin.addons.variablefield.data.Scope;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NativeCodeMirrorTest {

    private NativeCodeMirror nativeCodeMirror;
    private Element element;

    @BeforeEach
    void setup() {
        UI mockUi = new UI();
        UI.setCurrent(mockUi);
        nativeCodeMirror = spy(new NativeCodeMirror());
        element = spy(new Element("native-code-editor"));
        doReturn(element).when(nativeCodeMirror).getElement();
    }

    @Test
    void whenInitializeWithScopeThenSetProperty() {
        Scope scope = new Scope("test", 0, 'G', "#4642345");
        nativeCodeMirror = new NativeCodeMirror(List.of(scope));
        //then
        assertEquals("[{\"cssColor\":\"#4642345\",\"id\":0,\"name\":\"test\",\"scopeIcon\":\"G\",\"scopeName\":{\"name\":\"test\"}}]", nativeCodeMirror.getElement().getProperty("scope"));
    }

    @Test
    void whenInitializeWithNullScopeThenPropertyIsNull() {
        nativeCodeMirror = new NativeCodeMirror(null);
        //then
        assertNull(nativeCodeMirror.getElement().getProperty("scope"));
    }


    @Test
    void whenSetLanguageThenLanguageSetOnElement() {
        nativeCodeMirror.setLanguage(ContentMode.JAVA);
        verify(element).executeJs("this.setLanguage($0)", "JAVA");
    }

    @Test
    void whenWithLanguageThenReturnsUpdatedInstance() {
        NativeCodeMirror result = nativeCodeMirror.withLanguage(ContentMode.JAVA);
        verify(element).setProperty("lang", "JAVA");
        assertEquals(nativeCodeMirror, result);
    }

    @Test
    void whenGetValueThenReturnsElementValue() {
        nativeCodeMirror.setValue("sample code");

        assertEquals("sample code", nativeCodeMirror.getValue());
    }

    @Test
    void whenSetValueThenElementPropertyUpdated() {
        nativeCodeMirror.setValue("test code");
        verify(element).setProperty("value", "test code");
    }

    @Test
    void whenWithCompletionThenCompletionSet() {
        CompleteBean completeBean = new CompleteBean("label", "apply", "type", "info");
        nativeCodeMirror.withCompletion(List.of(completeBean));
        verify(element).setPropertyList("completition", List.of(completeBean));
    }

    @Test
    void whenGetRangeSelectionThenListenerTriggeredWithRangeSelect() {
        List<Object> values = new ArrayList<>();
        values.add("selected code");
        values.add(5);
        values.add(10);
        RangeSelectListener listener = Mockito.mock(RangeSelectListener.class);
        PendingJavaScriptResult result = mock(PendingJavaScriptResult.class);

        when(nativeCodeMirror.getElement().executeJs(
                "return this.getValueWithRangeSelection()")).thenReturn(result);
        nativeCodeMirror.getRangeSelection(listener);
        nativeCodeMirror.rangeSelectionCallback(values, listener);

        verify(listener).rangeSelect(new RangeSelect("selected code", 5, 10));
    }

    @Test
    void whenInitializeWithForeignScopeSubtypeThenSerializeOnlySharedScopeProperties() {
        var scope = new Scope("test", 0, 'G', "#4642345") {
            public String getPluginSpecificValue() {
                return "must not be serialized";
            }
        };
        var editor = new NativeCodeMirror(List.of(scope));

        assertEquals("[{\"cssColor\":\"#4642345\",\"id\":0,\"name\":\"test\",\"scopeIcon\":\"G\",\"scopeName\":{\"name\":\"test\"}}]",
                editor.getElement().getProperty("scope"));
    }
    @Test
    void whenWithCompletionProviderThenEnableDynamicCompletion() {
        CompletionProvider provider = request -> null;
        assertEquals(nativeCodeMirror, nativeCodeMirror.withCompletionProvider(provider));
        verify(element).setProperty("dynamicCompletion", true);
    }

    @Test
    void whenRemoveCompletionProviderThenDisableDynamicCompletion() {
        nativeCodeMirror.withCompletionProvider(null);
        verify(element).setProperty("dynamicCompletion", false);
    }
    @Test
    void whenProviderCompletesThenPublishResult() {
        mockAttachedUi();
        var future = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> future);
        nativeCodeMirror.requestCompletion("1", "ord", 3, true);
        future.complete(new CompletionResult(0, 3,
                List.of(new CompleteBean("orders", "orders", "text", ""))));
        verify(element).executeJs(eq("this.receiveCompletion($0, $1)"), eq("1"), any(JsonNode.class));
    }

    @Test
    void whenEditorDetachesThenIgnorePendingResult() {
        mockAttachedUi();
        var future = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> future);
        nativeCodeMirror.requestCompletion("1", "ord", 3, true);
        nativeCodeMirror.onDetach(new DetachEvent(nativeCodeMirror));
        future.complete(new CompletionResult(0, 3, List.of()));
        verify(element, never()).executeJs(eq("this.receiveCompletion($0, $1)"), anyString(), any(JsonNode.class));
    }

    @Test
    void whenProviderChangesThenIgnorePreviousResult() {
        mockAttachedUi();
        var future = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> future);
        nativeCodeMirror.requestCompletion("1", "ord", 3, true);
        nativeCodeMirror.withCompletionProvider(request -> CompletableFuture.completedFuture(null));
        future.complete(new CompletionResult(0, 3, List.of()));
        verify(element, never()).executeJs(eq("this.receiveCompletion($0, $1)"), anyString(), any(JsonNode.class));
    }
    @Test
    void whenNewRequestArrivesThenIgnorePreviousResult() {
        mockAttachedUi();
        var clock = new AtomicLong(1);
        var coordinator = new CompletionCoordinator(clock::get);
        doReturn(coordinator).when(nativeCodeMirror).completionCoordinator();
        var first = new CompletableFuture<CompletionResult>();
        var second = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> request.explicit() ? first : second);
        nativeCodeMirror.requestCompletion("1", "ord", 3, true);
        clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(60));
        nativeCodeMirror.requestCompletion("2", "orde", 4, false);
        first.complete(new CompletionResult(0, 3, List.of()));
        second.complete(new CompletionResult(0, 4, List.of()));
        verify(element, never()).executeJs(eq("this.receiveCompletion($0, $1)"), eq("1"), any(JsonNode.class));
        verify(element).executeJs(eq("this.receiveCompletion($0, $1)"), eq("2"), any(JsonNode.class));
    }

    @Test
    void whenProviderNeverCompletesThenPublishFallback() {
        mockAttachedUi();
        var future = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> future);
        nativeCodeMirror.requestCompletion("timeout", "ord", 3, true);
        verify(element, timeout(3500)).executeJs(eq("this.receiveCompletion($0, $1)"),
                eq("timeout"), any(JsonNode.class));
    }

    @Test
    void whenUiClosesBeforeCompletionThenIgnoreResult() {
        UI ui = mock(UI.class);
        doReturn(Optional.of(ui)).when(nativeCodeMirror).getUI();
        doThrow(new UIDetachedException()).when(ui).access(any(Command.class));
        var future = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> future);
        nativeCodeMirror.requestCompletion("closed", "ord", 3, true);
        future.complete(new CompletionResult(0, 3, List.of()));
        verify(ui).access(any(Command.class));
        verify(element, never()).executeJs(eq("this.receiveCompletion($0, $1)"),
                eq("closed"), any(JsonNode.class));
    }

    @Test
    void whenPendingRequestIsInvalidatedThenDoNotQueueUiAccess() {
        UI ui = mock(UI.class);
        doReturn(Optional.of(ui)).when(nativeCodeMirror).getUI();
        var future = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> future);
        nativeCodeMirror.requestCompletion("cancelled", "ord", 3, true);
        nativeCodeMirror.withCompletionProvider(null);
        future.complete(new CompletionResult(0, 3, List.of()));
        verify(ui, never()).access(any(Command.class));
    }

    @Test
    void whenProviderChangesThenCancelSourceFuture() {
        mockAttachedUi();
        var future = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> future);
        nativeCodeMirror.requestCompletion("source", "ord", 3, true);
        nativeCodeMirror.withCompletionProvider(null);
        assertTrue(future.isCancelled());
    }

    @Test
    void whenReadOnlyThenDoNotInvokeProvider() {
        mockAttachedUi();
        var provider = mock(CompletionProvider.class);
        nativeCodeMirror.withCompletionProvider(provider);
        doReturn(true).when(nativeCodeMirror).isReadOnly();
        nativeCodeMirror.requestCompletion("readonly", "ord", 3, true);
        verifyNoInteractions(provider);
    }

    @Test
    void whenRequestIdTooLongThenDoNotInvokeProvider() {
        mockAttachedUi();
        var provider = mock(CompletionProvider.class);
        nativeCodeMirror.withCompletionProvider(provider);
        nativeCodeMirror.requestCompletion("x".repeat(33), "ord", 3, true);
        verifyNoInteractions(provider);
    }

    @Test
    void whenRapidRequestArrivesThenInvalidatePreviousResult() {
        mockAttachedUi();
        doReturn(new CompletionCoordinator(() -> 1L)).when(nativeCodeMirror).completionCoordinator();
        var future = new CompletableFuture<CompletionResult>();
        var provider = mock(CompletionProvider.class);
        when(provider.complete(any())).thenReturn(future);
        nativeCodeMirror.withCompletionProvider(provider);
        nativeCodeMirror.requestCompletion("first", "ord", 3, true);
        nativeCodeMirror.requestCompletion("second", "orde", 4, true);
        assertTrue(future.isCancelled());
        verify(provider, times(1)).complete(any());
        verify(element, never()).executeJs(eq("this.receiveCompletion($0, $1)"),
                eq("first"), any(JsonNode.class));
    }

    @Test
    void whenProviderChangesThenAllowImmediateRequest() {
        mockAttachedUi();
        var first = new CompletableFuture<CompletionResult>();
        var provider = mock(CompletionProvider.class);
        when(provider.complete(any())).thenReturn(new CompletableFuture<>());
        nativeCodeMirror.withCompletionProvider(request -> first);
        nativeCodeMirror.requestCompletion("first", "ord", 3, true);
        nativeCodeMirror.withCompletionProvider(provider);
        nativeCodeMirror.requestCompletion("second", "ord", 3, true);
        assertTrue(first.isCancelled());
        verify(provider).complete(any());
    }

    @Test
    void whenTimeoutOccursWithoutUiAccessThenCancelSource() {
        UI ui = mock(UI.class);
        doReturn(Optional.of(ui)).when(nativeCodeMirror).getUI();
        var source = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> source);
        nativeCodeMirror.requestCompletion("timeout", "ord", 3, true);
        verify(ui, timeout(3500)).access(any(Command.class));
        assertTrue(source.isCancelled());
    }

    @Test
    void whenProviderCancelsThenPublishFallback() {
        mockAttachedUi();
        var source = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> source);
        nativeCodeMirror.requestCompletion("cancelled", "ord", 3, true);
        source.cancel(false);
        verify(element).executeJs(eq("this.receiveCompletion($0, $1)"),
                eq("cancelled"), any(JsonNode.class));
    }

    @Test
    void whenInvalidIdentifierArrivesThenPreserveValidRequest() {
        mockAttachedUi();
        var source = new CompletableFuture<CompletionResult>();
        nativeCodeMirror.withCompletionProvider(request -> source);
        nativeCodeMirror.requestCompletion("valid", "ord", 3, true);
        nativeCodeMirror.requestCompletion("", "ord", 3, true);
        nativeCodeMirror.requestCompletion(null, "ord", 3, true);
        nativeCodeMirror.requestCompletion("x".repeat(33), "ord", 3, true);
        source.complete(new CompletionResult(0, 3, List.of()));
        verify(element).executeJs(eq("this.receiveCompletion($0, $1)"),
                eq("valid"), any(JsonNode.class));
    }

    private void mockAttachedUi() {
        UI ui = mock(UI.class);
        doReturn(Optional.of(ui)).when(nativeCodeMirror).getUI();
        doReturn(true).when(nativeCodeMirror).isAttached();
        doAnswer(invocation -> {
            invocation.getArgument(0, Command.class).execute();
            return null;
        }).when(ui).access(any(Command.class));
    }
}
