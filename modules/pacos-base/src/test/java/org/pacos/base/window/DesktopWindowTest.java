package org.pacos.base.window;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.ShortcutEventListener;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.page.Page;
import com.vaadin.flow.server.Command;
import com.vaadin.flow.server.VaadinSession;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.exception.PacosException;
import org.pacos.base.mock.VaadinMock;
import org.pacos.base.session.UserSession;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.base.window.config.impl.WarningWindowConfig;
import org.pacos.base.window.manager.ShortcutManager;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.theme.PacosButtonVariant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DesktopWindowTest {

    private DesktopWindowTestImpl window;
    private WindowConfigTest config;

    @BeforeEach
    void init() {
        VaadinMock.mockSystem();
        assertNotNull(UserSession.getCurrent());
        assertNotNull(UISystem.getCurrent());
        this.config = new WindowConfigTest();
        this.window = spy(new DesktopWindowTestImpl(config));
    }

    @Test
    void whenOwnedDialogOpenThenWindowDisposalClosesIt() {
        var dialog = new Dialog();
        OwnedDialogs.open(window, dialog);
        window.disposeWindowResources();
        assertFalse(dialog.isOpened());
        assertTrue(dialog.getParent().isEmpty());
    }

    @Test
    void whenOwnedDialogClosesThenCanReopenAndDispose() {
        var dialog = new Dialog();
        for (int i = 0; i < 30; i++) {
            OwnedDialogs.open(window, dialog);
            dialog.close();
            assertTrue(dialog.getParent().isEmpty());
        }
        OwnedDialogs.open(window, dialog);
        window.disposeWindowResources();
        assertFalse(dialog.isOpened());
    }

    @Test
    void whenDialogOwnerDetachesThenCloseDialog() {
        var owner = new Div();
        var dialog = new Dialog();
        OwnedDialogs.open(owner, dialog);

        ComponentUtil.fireEvent(owner, new DetachEvent(owner));

        assertFalse(dialog.isOpened());
        assertTrue(dialog.getParent().isEmpty());
    }

    @Test
    void whenDialogClosesThenReleaseOwnerListener() {
        var owner = new Div();
        var dialog = new Dialog();
        int baseline = ComponentUtil.getListeners(owner, DetachEvent.class).size();
        for (int i = 0; i < 30; i++) {
            OwnedDialogs.open(owner, dialog);
            dialog.close();
        }

        assertEquals(baseline, ComponentUtil.getListeners(owner, DetachEvent.class).size());
    }

    @Test
    void whenWindowMinimizedThenKeepCloseActionsUntilDefinitiveClose() {
        AtomicInteger calls = new AtomicInteger();
        window.addCloseAction(calls::incrementAndGet);

        window.minimize();
        assertEquals(0, calls.get());

        window.close();
        window.close();

        assertEquals(1, calls.get());
    }

    @Test
    void whenCloseActionFailsThenContinueCleaningRemainingResources() {
        AtomicInteger calls = new AtomicInteger();
        window.addCloseAction(() -> {
            throw new IllegalStateException("Cleanup failure");
        });
        window.addCloseAction(calls::incrementAndGet);

        window.close();

        assertEquals(1, calls.get());
        assertFalse(window.isOpened());
    }

    @Test
    void whenCloseActionRegistrationRemovedThenDoNotInvokeIt() {
        AtomicInteger calls = new AtomicInteger();
        var registration = window.addCloseAction(calls::incrementAndGet);
        registration.remove();

        window.close();

        assertEquals(0, calls.get());
    }

    @Test
    void whenInitializeSuperConstructorThenNoException() {
        assertNotNull(UserSession.getCurrent());
        assertDoesNotThrow(() -> new DesktopWindowTestImpl(config));
    }
    @Test
    void whenInitializeWithNullContentThenThrowException(){
        assertThrows(PacosException.class, ()->new DesktopWindowTestImpl(config,null));
    }

    @Test
    void whenRegisterShortcutThenCallShortCutManager() {

        ShortcutEventListener shortcutEventListener = e -> {
        };
        window.registerShortcut(ShortcutType.CUT, shortcutEventListener);
        //then
        ShortcutManager manager = UserSession.getCurrent().getUISystem().getShortcutManager();
        verify(manager).registerShortcutSequences(window, ShortcutType.CUT.getSequences(), shortcutEventListener);
    }

    @Test
    void whenCloseThenUnregisterAllShortcuts() {
        //when
        window.close();
        //then
        verify(UISystem.getCurrent().getShortcutManager()).unregisterAll(window);
    }

    @Test
    void whenAddThenAddComponentToContent() {
        //given
        Component comp = new VerticalLayout();
        //when
        window.add(comp);
        //then
        assertEquals(comp, window.getContent().getComponentAt(0));
    }

    @Test
    void whenSetSizeThenWindowSizeIsChanged() {
        //given
        window.setSize(100, 200);
        //then
        assertEquals("100.0px", window.getWidth());
        assertEquals("200.0px", window.getHeight());
    }


    @Test
    void whenGetConfigThenReturnPassedObject() {
        assertEquals(config, window.getConfig());
    }


    @Test
    void whenMoveToFrontThenCallJsScript() {
        try (MockedStatic<DialogJS> dialogJS = mockStatic(DialogJS.class)) {
            dialogJS.when(() -> DialogJS.moveToFront(any()))
                    .thenAnswer(inv -> null);
            //when
            window.moveToFront();
            //then
            dialogJS.verify(() -> DialogJS.moveToFront(window));
        }
    }

    @Test
    void whenClientCallbackForHeaderDblClickThenExpandWindow() {
        //when
        window.onHeaderDoubleClick();
        //then
        assertTrue(window.getExpandInfo().isExpanded());
    }

    @Test
    void whenClientCallbackForHeaderDblClickThenRestoreWindow() {
        //when
        window.onHeaderDoubleClick();
        window.onHeaderDoubleClick();
        //then
        assertFalse(window.getExpandInfo().isExpanded());
    }

    @Test
    void whenGetWindowHeaderThenReturnInitializedObject() {
        assertNotNull(window.getWindowHeader());
    }

    @Test
    void whenGetExpandInfoThenReturnInitializedObject() {
        assertNotNull(window.getExpandInfo());
    }

    @Test
    void wheSetCloseOnOutsideToTrueThenPropertyIsSet() {
        window.allowCloseOnOutsideClick();
        //then
        assertTrue(window.isCloseOnOutsideClick());
    }

    @Test
    void whenInitializedWindowThenIsCloseOnOutsideClickIsFalse() {
        assertFalse(window.isCloseOnOutsideClick());
    }

    @Test
    void whenAllowCloseOnEscThenPropertyIsSet() {
        window.allowCloseOnEsc();
        //then
        assertTrue(window.isCloseOnEsc());
    }

    @Test
    void whenInitializedWindowThenIsCloseOnEscIsFalse() {
        assertFalse(window.isCloseOnEsc());
    }

    @Test
    void whenToStringThenFormatOutput() {
        assertEquals("DesktopWindow{\"Test window\"}", window.toString());
    }

    @Test
    void whenWithConfirmationFooterBtnThenAddComponentToWindowFooter() {
        //when
        window.withConfirmationFooterBtn(() -> true);
        //then
        assertEquals(1, window.getFooter().getElement().getChildren().count());
    }

    @Test
    void whenWithCancelFooterBtnThenAddComponentToWindowFooter() {
        //when
        window.withCancelFooterBtn();
        //then
        assertEquals(1, window.getFooter().getElement().getChildren().count());
    }

    @Test
    void whenWithCancelFooterBtnThenApplyNeutralVariant() {
        window.withCancelFooterBtn();
        assertTrue(window.getFooter().getElement().getChild(0).getThemeList()
                .contains(PacosButtonVariant.NEUTRAL.getVariantName()));
    }

    @Test
    void whenAddWindowToMasterWindowThenChildListContainsWindow() {
        //given
        ModalWindowConfig modalConfig = new ModalWindowConfig();
        ModalWindow childModal = new ModalWindow(modalConfig);
        when(UISystem.getCurrent().getWindowManager().showModalWindow(modalConfig))
                .thenReturn(childModal);
        //when
        window.addWindow(modalConfig);
        //then
        assertTrue(window.getChildWindow().contains(childModal));
        assertEquals(childModal.getParentWindow(), window);
    }

    @Test
    void whenReusedChildClosesThenRemoveBothOwnershipReferences() {
        ModalWindowConfig modalConfig = new ModalWindowConfig();
        ModalWindow child = new ModalWindow(modalConfig);
        when(UISystem.getCurrent().getWindowManager().showModalWindow(modalConfig)).thenReturn(child);

        window.addWindow(modalConfig);
        window.addWindow(modalConfig);
        assertEquals(1, window.getChildWindow().size());

        child.minimize();
        assertSame(window, child.getParentWindow());
        assertTrue(window.getChildWindow().contains(child));

        child.close();
        assertNull(child.getParentWindow());
        assertTrue(window.getChildWindow().isEmpty());
    }

    @Test
    void whenReusedChildChangesOwnerThenRemoveItFromPreviousParent() {
        ModalWindowConfig modalConfig = new ModalWindowConfig();
        ModalWindow child = new ModalWindow(modalConfig);
        DesktopWindow newOwner = new DesktopWindowTestImpl(config);
        when(UISystem.getCurrent().getWindowManager().showModalWindow(modalConfig)).thenReturn(child);

        window.addWindow(modalConfig);
        newOwner.addWindow(modalConfig);

        assertTrue(window.getChildWindow().isEmpty());
        assertSame(newOwner, child.getParentWindow());
        assertTrue(newOwner.getChildWindow().contains(child));
    }

    @Test
    void whenParentClosesThenRequestShutdownOnceForEachRegisteredChild() {
        ModalWindowConfig modalConfig = new ModalWindowConfig();
        ModalWindow child = new ModalWindow(modalConfig);
        UISystem uiSystem = UISystem.getCurrent();
        when(uiSystem.getWindowManager().showModalWindow(modalConfig)).thenReturn(child);

        window.addWindow(modalConfig);
        window.addWindow(modalConfig);
        window.close();

        verify(uiSystem).notify(ModuleEvent.MODULE_SHUTDOWN, child);
        assertTrue(window.getChildWindow().isEmpty());
    }

    @Test
    void whenAddWarningWindowToMasterWindowThenChildListContainsWindow() {
        //given
        WarningWindowConfig warningConfig = new WarningWindowConfig("warning","");
        WarningWindow childModal = new WarningWindow(warningConfig);
        when(UISystem.getCurrent().getWindowManager().showWarningWindow(warningConfig))
                .thenReturn(childModal);
        //when
        window.addWarningModal(warningConfig);
        //then
        assertTrue(window.getChildWindow().contains(childModal));
        assertEquals(childModal.getParentWindow(), window);
    }

    @Test
    void whenMinimizeThenClose(){
        //when
        window.minimize();
        //then
        assertFalse(window.isOpened());
    }
    @Test
    void whenWindowOpenedThenMonitorOnFront(){
        //when
        try(MockedStatic<DialogJS> mock = mockStatic(DialogJS.class)){
            //when
            window.monitorWindowOnFront(true);
            //then
            mock.verify(()->DialogJS.monitorWindowOnFront(window));
        }
    }

    @Test
    void whenWindowClosedThenRemoveMonitorOnFront(){
        //when
        try(MockedStatic<DialogJS> mock = mockStatic(DialogJS.class)){
            //when
            window.monitorWindowOnFront(false);
            //then
            mock.verify(()->DialogJS.cleanUpWindowOnFront(window));
        }
    }

    @Test
    void whenInitializeWindowHeaderThenControlsArePlacedOnCorrectSides() {
        WindowHeader header = window.getWindowHeader();
        assertSame(header.getLeft(), header.getCloseBtn().getParent().orElseThrow());
        assertSame(header.getLeft(), header.getExpandBtn().getParent().orElseThrow());
        assertSame(header.getLeft(), header.getMinimizeBtn().getParent().orElseThrow());
        assertSame(header.getCenter(), header.getTitleLabel().getParent().orElseThrow());
        assertSame(header.getCloseBtn(), header.getLeft().getComponentAt(0));
        assertSame(header.getMinimizeBtn(), header.getLeft().getComponentAt(1));
        assertSame(header.getExpandBtn(), header.getLeft().getComponentAt(2));
    }

    @Test
    void whenToggleExpandedWindowThenChangeControlIcon() {
        WindowHeader header = window.getWindowHeader();
        assertEquals("icons/window-maximize.svg", ((SvgIcon) header.getExpandBtn().getIcon()).getSrc());
        header.onHeaderDblClick();
        assertEquals("icons/window-restore.svg", ((SvgIcon) header.getExpandBtn().getIcon()).getSrc());
        header.onHeaderDblClick();
        assertEquals("icons/window-maximize.svg", ((SvgIcon) header.getExpandBtn().getIcon()).getSrc());
    }

    @Test
    void whenWindowConfigHasNoStylesheetsThenReturnEmptyList() {
        assertTrue(config.stylesheets().isEmpty());
    }

    @Test
    void whenWindowAttachesThenRegisterStylesheetsInDeclaredOrder() {
        WindowConfigTest styledConfig = new WindowConfigTest() {
            @Override
            public List<String> stylesheets() {
                return List.of("/css/first.css", "/css/second.css");
            }
        };
        DesktopWindow styledWindow = new DesktopWindowTestImpl(styledConfig);
        UI attachedUi = mock(UI.class);
        Page page = mock(Page.class);
        when(attachedUi.getPage()).thenReturn(page);

        verifyNoInteractions(page);
        AttachEvent event = mock(AttachEvent.class);
        when(event.getSource()).thenReturn(styledWindow);
        when(event.getUI()).thenReturn(attachedUi);
        ComponentUtil.fireEvent(styledWindow, event);

        var order = inOrder(page);
        order.verify(page).addStyleSheet("/css/first.css");
        order.verify(page).addStyleSheet("/css/second.css");
    }

    @Test
    void whenWindowReattachesThenRegisterStylesheetsInNewUi() {
        WindowConfigTest styledConfig = new WindowConfigTest() {
            @Override
            public List<String> stylesheets() {
                return List.of("/css/window.css");
            }
        };
        DesktopWindow styledWindow = new DesktopWindowTestImpl(styledConfig);
        UI firstUi = mock(UI.class);
        UI secondUi = mock(UI.class);
        Page firstPage = mock(Page.class);
        Page secondPage = mock(Page.class);
        when(firstUi.getPage()).thenReturn(firstPage);
        when(secondUi.getPage()).thenReturn(secondPage);

        AttachEvent firstEvent = mock(AttachEvent.class);
        when(firstEvent.getSource()).thenReturn(styledWindow);
        when(firstEvent.getUI()).thenReturn(firstUi);
        AttachEvent secondEvent = mock(AttachEvent.class);
        when(secondEvent.getSource()).thenReturn(styledWindow);
        when(secondEvent.getUI()).thenReturn(secondUi);
        ComponentUtil.fireEvent(styledWindow, firstEvent);
        ComponentUtil.fireEvent(styledWindow, secondEvent);

        verify(firstPage).addStyleSheet("/css/window.css");
        verify(secondPage).addStyleSheet("/css/window.css");
    }

    @Test
    void whenExecutorUsedAfterRefreshThenRunOnReplacementOwner() {
        DesktopWindow owner = new DesktopWindowTestImpl(config);
        Executor executor = owner::executeOnOwnerUi;
        UI previous = UI.getCurrent();
        UI replacement = mock(UI.class);
        VaadinSession session = mock(VaadinSession.class);
        when(replacement.getSession()).thenReturn(session);
        when(session.hasLock()).thenReturn(true);
        owner.restoreUiOwner(replacement);
        UI.setCurrent(replacement);
        try {
            Runnable command = mock(Runnable.class);
            executor.execute(command);
            verify(command).run();
        } finally {
            UI.setCurrent(previous);
        }
    }

    @Test
    void whenExecutorUsedWithoutOwnerLockThenScheduleOnReplacementOwner() {
        DesktopWindow owner = new DesktopWindowTestImpl(config);
        Executor executor = owner::executeOnOwnerUi;
        UI replacement = mock(UI.class);
        owner.restoreUiOwner(replacement);
        Runnable command = mock(Runnable.class);

        executor.execute(command);

        verify(replacement).access(any());
        verifyNoInteractions(command);
    }

    @Test
    void whenQueuedCommandRunsAfterRefreshThenDispatchToReplacementOwner() {
        DesktopWindow owner = new DesktopWindowTestImpl(config);
        UI previous = mock(UI.class);
        UI replacement = mock(UI.class);
        owner.restoreUiOwner(previous);
        Runnable command = mock(Runnable.class);
        owner.executeOnOwnerUi(command);
        var queued = ArgumentCaptor.forClass(Command.class);
        verify(previous).access(queued.capture());
        owner.restoreUiOwner(replacement);

        queued.getValue().execute();

        verify(replacement).access(any());
        verifyNoInteractions(command);
    }

    @Test
    void whenScheduleOnOwnerUiThenDeferEvenWithOwnerLock() {
        DesktopWindow owner = new DesktopWindowTestImpl(config);
        UI current = UI.getCurrent();
        Runnable command = mock(Runnable.class);

        owner.scheduleOnOwnerUi(command);

        verify(current).access(any());
        verifyNoInteractions(command);
    }

    @Test
    void whenWindowAttachesToNewUiThenUpdateOwner() {
        DesktopWindow attachedWindow = new DesktopWindowTestImpl(config);
        UI replacement = mock(UI.class);
        when(replacement.getPage()).thenReturn(mock(Page.class));
        AttachEvent event = mock(AttachEvent.class);
        when(event.getSource()).thenReturn(attachedWindow);
        when(event.getUI()).thenReturn(replacement);

        ComponentUtil.fireEvent(attachedWindow, event);

        assertSame(replacement, attachedWindow.getUi());
    }

    @Test
    void whenWindowDetachesWithoutCurrentUiThenPreserveOwner() {
        DesktopWindow detachedWindow = new DesktopWindowTestImpl(config);
        UI owner = detachedWindow.getUi();
        UI.setCurrent(null);
        try {
            ComponentUtil.fireEvent(detachedWindow, new DetachEvent(detachedWindow));
            assertSame(owner, detachedWindow.getUi());
        } finally {
            UI.setCurrent(owner);
        }
    }

    static class WindowConfigTest implements WindowConfig {

        @Override
        public String title() {
            return "Test window";
        }

        @Override
        public String icon() {
            return "icon";
        }

        @Override
        public Class<? extends DesktopWindow> activatorClass() {
            return null;
        }

        @Override
        public boolean isApplication() {
            return false;
        }

        @Override
        public boolean isAllowMultipleInstance() {
            return false;
        }
    }

    static class DesktopWindowTestImpl extends DesktopWindow {
        protected DesktopWindowTestImpl(WindowConfigTest config) {
            super(config);
        }
        protected DesktopWindowTestImpl(WindowConfigTest config,VerticalLayout content) {
            super(config,content);
        }
    }
}