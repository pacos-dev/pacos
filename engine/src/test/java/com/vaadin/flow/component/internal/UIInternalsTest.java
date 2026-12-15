package com.vaadin.flow.component.internal;

import java.util.List;
import java.util.Set;

import com.vaadin.flow.component.HeartbeatListener;
import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.internal.StateNode;
import com.vaadin.flow.router.Location;
import com.vaadin.flow.server.VaadinSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UIInternalsTest {

    private final UI ui = new UI();
    private final UIInternals internals = ui.getInternals();
    private final VaadinSession session = mock(VaadinSession.class);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(internals, "session", session);
    }

    @Test
    void whenProcessNewClientMessageThenForgetPreviousResponse() {
        internals.setLastRequestResponse("previous");
        byte[] hash = {1, 2, 3};
        internals.setLastProcessedClientToServerId(7, hash);
        assertEquals(7, internals.getLastProcessedClientToServerId());
        assertArrayEquals(hash, internals.getLastProcessedMessageHash());
        assertNull(internals.getLastRequestResponse());
        internals.setLastRequestResponse("current");
        assertEquals("current", internals.getLastRequestResponse());
        int syncId = internals.getServerSyncId();
        internals.incrementServerId();
        assertEquals(syncId + 1, internals.getServerSyncId());
    }

    @Test
    void whenReceiveHeartbeatThenNotifyRegisteredListeners() {
        var first = mock(HeartbeatListener.class);
        var second = mock(HeartbeatListener.class);
        var registration = internals.addHeartbeatListener(first);
        internals.addHeartbeatListener(second);
        assertEquals(List.of(first, second), internals.getListeners(HeartbeatListener.class));
        internals.setLastHeartbeatTimestamp(123);
        assertEquals(123, internals.getLastHeartbeatTimestamp());
        verify(first).heartbeat(any());
        verify(second).heartbeat(any());
        registration.remove();
        assertEquals(List.of(second), internals.getListeners(HeartbeatListener.class));
        internals.setLastHeartbeatTimestamp(456);
        verify(first, times(1)).heartbeat(any());
        verify(second, times(2)).heartbeat(any());
    }

    @Test
    void whenChangeUndeliveredCountThenClampAndLogWarningOnlyOnce() {
        assertEquals(2, internals.addUndeliveredJsInvocations(2));
        assertEquals(1, internals.addUndeliveredJsInvocations(-1));
        assertEquals(0, internals.addUndeliveredJsInvocations(-2));
        assertTrue(internals.markUndeliveredJsInvocationsWarningLogged());
        assertFalse(internals.markUndeliveredJsInvocationsWarningLogged());
        int first = internals.nextJsInitializerId();
        assertEquals(first + 1, internals.nextJsInitializerId());
    }

    @Test
    void whenDrainInvocationsThenRetainInvisibleOwners() {
        var visible = mock(StateNode.class);
        var invisible = mock(StateNode.class);
        when(visible.isVisible()).thenReturn(true);
        var ready = invocation(visible, "ready()");
        var waiting = invocation(invisible, "waiting()");
        var canceled = invocation(visible, "canceled()");
        when(canceled.isCanceled()).thenReturn(true);
        internals.addJavaScriptInvocation(ready);
        internals.addJavaScriptInvocation(waiting);
        internals.addJavaScriptInvocation(canceled);
        assertTrue(internals.containsPendingJavascript("waiting"));
        assertFalse(internals.containsPendingJavascript("canceled"));
        assertEquals(List.of(ready), internals.dumpPendingJavaScriptInvocations());
        verify(ready).setSentToBrowser();
        verify(waiting, never()).setSentToBrowser();
        assertNotNull(internals.getLastUpdateSentTimestamp());
        when(invisible.isVisible()).thenReturn(true);
        assertEquals(List.of(waiting), internals.dumpPendingJavaScriptInvocations());
        assertTrue(internals.dumpPendingJavaScriptInvocations().isEmpty());
    }

    @Test
    void whenDiscardInvocationsThenRemoveOnlyRequestedOwner() {
        var first = mock(StateNode.class);
        var second = mock(StateNode.class);
        var a = invocation(first, "one()");
        var b = invocation(second, "two()");
        internals.addJavaScriptInvocation(a);
        internals.addJavaScriptInvocation(b);
        internals.discardPendingJavaScriptInvocations(first);
        internals.discardPendingJavaScriptInvocations(first);
        verify(a).stopCounting();
        assertFalse(internals.containsPendingJavascript("one"));
        assertTrue(internals.containsPendingJavascript("two"));
        internals.discardPendingJavaScriptInvocations();
        verify(b).stopCounting();
        assertFalse(internals.containsPendingJavascript("two"));
    }

    @Test
    void whenRecordStylesheetRemovalThenReturnIndependentSnapshot() {
        internals.removeStyleSheet("style-one");
        internals.removeStyleSheet("style-one");
        internals.removeStyleSheet(null);
        var snapshot = internals.getPendingStyleSheetRemovals();
        assertEquals(Set.of("style-one"), snapshot);
        snapshot.clear();
        assertEquals(Set.of("style-one"), internals.getPendingStyleSheetRemovals());
        internals.clearPendingStyleSheetRemovals();
        assertTrue(internals.getPendingStyleSheetRemovals().isEmpty());
    }

    @Test
    void whenRecordNavigationThenClearHandledLocation() {
        assertFalse(internals.hasLastHandledLocation());
        assertFalse(internals.isShowingErrorView());
        assertTrue(internals.getActiveRouterTargetsChain().isEmpty());
        var location = new Location("probe");
        internals.setLastHandledNavigation(location);
        assertSame(location, internals.getLastHandledLocation());
        assertTrue(internals.hasLastHandledLocation());
        internals.clearLastHandledNavigation();
        assertNull(internals.getLastHandledLocation());
        internals.setLastHandledNavigation(null);
        assertFalse(internals.hasLastHandledLocation());
    }

    @Test
    void whenChangeVisualAndStrictModalityThenTrackActiveComponents() {
        var first = new Div();
        var second = new Div();
        internals.setChildModal(first);
        assertTrue(internals.hasModalComponent());
        assertSame(first, internals.getActiveModalComponent());
        internals.setChildModal(second, ModalityMode.VISUAL);
        assertEquals(List.of(second, first), internals.getModalityComponents());
        assertSame(second, internals.getActiveModalityComponent());
        assertSame(first, internals.getActiveModalComponent());
        internals.setChildModal(second, ModalityMode.STRICT);
        assertSame(second, internals.getActiveModalComponent());
        internals.setChildModeless(second);
        assertSame(first, internals.getActiveModalComponent());
        internals.setChildModeless(first);
        assertFalse(internals.hasModalityComponent());
        assertFalse(internals.hasModalComponent());
        assertNull(internals.getActiveModalityComponent());
    }

    @Test
    void whenCreateJavascriptInvocationThenKeepImmutableParameters() {
        var invocation = new UIInternals.JavaScriptInvocation("return $0", "value", 1);
        assertEquals("return $0", invocation.getExpression());
        assertEquals(List.of("value", 1), invocation.getParameters());
        var parameters = invocation.getParameters();
        assertThrows(UnsupportedOperationException.class, () -> parameters.add("other"));
    }

    @Test
    void whenStoreClientMetadataThenExposeCurrentValues() {
        internals.setFullAppId("PROBE");
        assertEquals("PROBE", internals.getFullAppId());
        assertEquals("flow-container-probe", internals.getContainerTag());
        internals.setContextRoot("../");
        assertEquals("../", internals.getContextRootRelativePath());
        internals.setAppShellTitle("Shell");
        assertEquals("Shell", internals.getAppShellTitle());
        var details = internals.getExtendedClientDetails();
        assertSame(details, internals.getExtendedClientDetails());
        var dragSource = new Div();
        internals.setActiveDragSourceComponent(dragSource);
        assertSame(dragSource, internals.getActiveDragSourceComponent());
        assertSame(ui, internals.getUI());
        assertFalse(internals.isWakeLockListenerInstalled());
        internals.markWakeLockListenerInstalled();
        assertTrue(internals.isWakeLockListenerInstalled());
    }

    private static PendingJavaScriptInvocation invocation(StateNode owner, String expression) {
        var pending = mock(PendingJavaScriptInvocation.class);
        when(pending.getOwner()).thenReturn(owner);
        when(pending.getInvocation()).thenReturn(new UIInternals.JavaScriptInvocation(expression));
        return pending;
    }
}
