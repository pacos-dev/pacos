package com.vaadin.flow.component.internal;

import java.util.List;
import java.util.Set;

import com.vaadin.flow.component.HeartbeatListener;
import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.geolocation.GeolocationAvailability;
import com.vaadin.flow.component.geolocation.GeolocationClient;
import com.vaadin.flow.component.page.Page;
import com.vaadin.flow.component.page.PendingJavaScriptResult;
import com.vaadin.flow.component.webshare.WebShareSupport;
import com.vaadin.flow.component.wakelock.WakeLockAvailability;
import com.vaadin.flow.component.screenorientation.ScreenOrientationType;
import com.vaadin.flow.component.screenorientation.ScreenOrientationData;
import com.vaadin.flow.function.DeploymentConfiguration;
import com.vaadin.flow.router.RouterLayout;
import com.vaadin.flow.router.RouterState;
import com.vaadin.flow.router.RouteParameters;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.shared.Registration;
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

    @Test
    void whenSwitchRouteInsideSameLayoutThenReplaceOnlyPreviousContent() {
        var updater = mock(UIInternalUpdater.class);
        var runtime = new UIInternals(ui, updater);
        configureSession(runtime);
        var layout = new TestLayout();
        var first = new Div();
        var second = new Div();
        runtime.showRouteTarget(new Location("one"), first, List.of(layout));
        assertEquals(List.of(first, layout), runtime.getActiveRouterTargetsChain());
        assertSame(first, layout.getChildren().findFirst().orElseThrow());
        var location = new Location("two");
        runtime.showRouteTarget(location, second, List.of(layout));
        assertEquals(List.of(second, layout), runtime.getActiveRouterTargetsChain());
        assertEquals(List.of(second), layout.getChildren().toList());
        assertSame(location, runtime.getActiveViewLocation());
        verify(updater).updateRoot(ui, layout, layout);
    }

    @Test
    void whenReplaceNestedRouteRootThenRemoveOldLayoutContent() {
        var updater = mock(UIInternalUpdater.class);
        var runtime = new UIInternals(ui, updater);
        configureSession(runtime);
        var outer = new TestLayout();
        var inner = new TestLayout();
        var old = new Div();
        runtime.showRouteTarget(new Location("old"), old, List.of(inner, outer));
        var replacement = new Div();
        runtime.showRouteTarget(new Location("new"), replacement, null);
        assertTrue(inner.getChildren().findAny().isEmpty());
        assertTrue(outer.getChildren().findAny().isEmpty());
        assertEquals(List.of(replacement), runtime.getActiveRouterTargetsChain());
        verify(updater).updateRoot(ui, outer, replacement);
    }

    @Test
    void whenSetInitialRouterChainThenKeepExistingChain() {
        var layout = new TestLayout();
        internals.setRouterTargetChain(List.of(layout));
        internals.setRouterTargetChain(List.of(new TestLayout()));
        assertEquals(List.of(layout), internals.getActiveRouterTargetsChain());
        var chain = internals.getActiveRouterTargetsChain();
        assertThrows(UnsupportedOperationException.class, chain::clear);
    }

    @Test
    void whenUpdateRouterStateThenPublishThroughStableReadOnlySignal() {
        var signal = internals.getRouterStateSignal();
        var state = new RouterState(new Location("new"), RouteParameters.empty(), List.of(), null);
        internals.updateRouterState(state);
        assertSame(signal, internals.getRouterStateSignal());
        assertSame(state, signal.peek());
    }

    @Test
    void whenCreateWrapperThenReuseExistingElement() {
        internals.setFullAppId("PROBE");
        assertNull(internals.getWrapperElement());
        internals.createWrapperElement();
        var wrapper = internals.getWrapperElement();
        assertEquals("flow-container-probe", wrapper.getTag());
        internals.createWrapperElement();
        assertSame(wrapper, internals.getWrapperElement());
    }

    @Test
    void whenReplaceGeolocationClientThenReleasePreviousRegistration() {
        var first = mock(GeolocationClient.class);
        var second = mock(GeolocationClient.class);
        var registration = mock(Registration.class);
        when(first.currentAvailability()).thenReturn(GeolocationAvailability.UNKNOWN);
        when(first.subscribeAvailability(any())).thenReturn(registration);
        when(second.currentAvailability()).thenReturn(GeolocationAvailability.UNKNOWN);
        when(second.subscribeAvailability(any())).thenReturn(mock(Registration.class));
        internals.setGeolocationClient(first);
        assertSame(first, internals.getGeolocationClient());
        internals.setGeolocationClient(second);
        verify(first).close();
        verify(registration).remove();
        assertSame(second, internals.getGeolocationClient());
        assertEquals(GeolocationAvailability.UNKNOWN, internals.getGeolocationAvailabilitySignal().peek());
    }

    @Test
    void whenUpdateBrowserCapabilitiesThenPublishLatestValues() {
        internals.setWebShareSupport(WebShareSupport.UNKNOWN);
        assertEquals(WebShareSupport.UNKNOWN, internals.getWebShareSupportSignalReadOnly().peek());
        internals.setWakeLockAvailability(WakeLockAvailability.UNKNOWN);
        assertEquals(WakeLockAvailability.UNKNOWN, internals.getWakeLockAvailabilitySignalReadOnly().peek());
        internals.setWakeLockActive(true);
        assertEquals(Boolean.TRUE, internals.getWakeLockActiveSignalReadOnly().peek());
        internals.setWakeLockActive(false);
        assertEquals(Boolean.FALSE, internals.getWakeLockActiveSignalReadOnly().peek());
    }

    @Test
    void whenReadScreenOrientationThenIgnoreInvalidTypeAndDefaultInvalidAngle() {
        var signal = internals.getScreenOrientationSignalReadOnly();
        internals.setScreenOrientationFromClient("portrait-primary", "90");
        var expected = new ScreenOrientationData(ScreenOrientationType.fromClientValue("portrait-primary"), 90);
        assertEquals(expected, signal.peek());
        internals.setScreenOrientationFromClient("invalid", "180");
        assertEquals(expected, signal.peek());
        internals.setScreenOrientationFromClient(null, null);
        assertEquals(expected, signal.peek());
        internals.setScreenOrientationFromClient("landscape-primary", "invalid");
        assertEquals(new ScreenOrientationData(ScreenOrientationType.fromClientValue("landscape-primary"), 0), signal.peek());
    }

    @Test
    void whenSetPageTitleThenAllowCancellationOnlyOnce() {
        var target = spy(new UI());
        var page = mock(Page.class);
        doReturn(page).when(target).getPage();
        var runtime = new UIInternals(target, mock(UIInternalUpdater.class));
        configureSession(runtime);
        var config = mock(DeploymentConfiguration.class);
        when(session.getConfiguration()).thenReturn(config);
        var pending = mock(PendingJavaScriptResult.class);
        var titleJs = mock(UIInternals.TitleJs.class);
        when(page.executeJs(UIInternals.TitleJs.class)).thenReturn(titleJs);
        when(titleJs.setTitle("Title")).thenReturn(pending);
        when(pending.cancelExecution()).thenReturn(true);
        assertFalse(runtime.cancelPendingTitleUpdate());
        runtime.setTitle("Title");
        assertEquals("Title", runtime.getTitle());
        assertTrue(runtime.cancelPendingTitleUpdate());
        assertFalse(runtime.cancelPendingTitleUpdate());
        verify(pending).cancelExecution();
    }

    @Test
    void whenSetSessionTwiceThenRejectSecondAssignment() {
        var service = mock(VaadinService.class);
        when(session.getService()).thenReturn(service);
        when(service.getServiceName()).thenReturn("probe");
        assertSame(session, internals.getSession());
        assertThrows(IllegalStateException.class, () -> internals.setSession(session));
    }

    @Test
    void whenDetachUnassignedSessionThenRejectInvalidState() {
        var runtime = new UIInternals(new UI());
        assertThrows(IllegalStateException.class, () -> runtime.setSession(null));
    }

    private void configureSession(UIInternals runtime) {
        var service = mock(VaadinService.class);
        var configuration = mock(DeploymentConfiguration.class);
        when(session.getService()).thenReturn(service);
        when(service.getDeploymentConfiguration()).thenReturn(configuration);
        ReflectionTestUtils.setField(runtime, "session", session);
    }

    private static class TestLayout extends Div implements RouterLayout {
    }

    private static PendingJavaScriptInvocation invocation(StateNode owner, String expression) {
        var pending = mock(PendingJavaScriptInvocation.class);
        when(pending.getOwner()).thenReturn(owner);
        when(pending.getInvocation()).thenReturn(new UIInternals.JavaScriptInvocation(expression));
        return pending;
    }
}
