package org.pacos.core.component.installer.view.steps;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.data.binder.Binder;
import org.pacos.core.component.installer.settings.AdditionalSettings;
import org.pacos.base.utils.notification.NotificationUtils;
import org.springframework.test.util.ReflectionTestUtils;
import com.vaadin.flow.server.VaadinSession;
import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.installer.service.InstallerService;
import org.pacos.core.component.installer.settings.InstallationMode;
import org.pacos.core.component.installer.view.InstallerView;
import org.pacos.core.component.registry.proxy.RegistryProxy;

class Step4AdditionalSettingsTest {

    private InstallerView installerView;
    private InstallerService installerService;

    @BeforeEach
    void init() {
        VaadinMock.mockSystem();
        doNothing().when(UI.getCurrent()).navigate("");
        installerService = mock(InstallerService.class);
        installerView = new InstallerView(installerService, mock(RegistryProxy.class));
        installerView.getSettings().setInstallationMode(InstallationMode.MULTI);
    }

    @Test
    void whenCreateStep4ThenNoException() {
        assertDoesNotThrow(() -> new Step4AdditionalSettings(installerView));
    }

    @Test
    void whenNextBtnEventThenNoException() {
        Step4AdditionalSettings step = new Step4AdditionalSettings(installerView);
        when(installerService.configure(any(), any())).thenReturn(true);

        assertDoesNotThrow(step::nextBtnEvent);
        verify(installerService).configure(eq(installerView.getSettings()), any());
        verify(VaadinSession.getCurrent()).setAttribute(eq(UserSession.class), org.mockito.ArgumentMatchers.isNull());
        verify(VaadinSession.getCurrent()).close();
        verify(UI.getCurrent()).navigate("");
    }

    @Test
    void whenBinderRejectsSettingsThenDoNotProvisionOrNavigate() {
        Step4AdditionalSettings step = new Step4AdditionalSettings(installerView);
        Binder<AdditionalSettings> binder = mock(Binder.class);
        ReflectionTestUtils.setField(step, "binder", binder);
        when(binder.writeBeanIfValid(any())).thenReturn(false);

        step.nextBtnEvent();

        verify(installerService, never()).configure(any(), any());
        verify(VaadinSession.getCurrent(), never()).close();
        verify(UI.getCurrent(), never()).navigate("");
    }

    @Test
    void whenProvisioningThrowsThenKeepSessionAndAllowRetryWithoutLeakingDetails() {
        Step4AdditionalSettings step = new Step4AdditionalSettings(installerView);
        when(installerService.configure(any(), any()))
                .thenThrow(new IllegalStateException("internal database path"))
                .thenThrow(new IllegalStateException())
                .thenThrow(new IllegalStateException(" "))
                .thenReturn(true);
        try (var notifications = mockStatic(NotificationUtils.class)) {
            for (int attempt = 0; attempt < 3; attempt++) {
                assertDoesNotThrow(step::nextBtnEvent);
            }

            notifications.verify(() -> NotificationUtils.error(
                    "Installation could not be completed. Check the server logs and try again."), times(3));
            notifications.verifyNoMoreInteractions();
            verify(VaadinSession.getCurrent(), never()).close();
            verify(UI.getCurrent(), never()).navigate("");

            step.nextBtnEvent();
            verify(installerService, times(4)).configure(any(), any());
            verify(VaadinSession.getCurrent()).close();
            verify(UI.getCurrent()).navigate("");
        }
    }

    @Test
    void whenProvisioningReturnsFalseThenKeepSessionAndAllowRetry() {
        Step4AdditionalSettings step = new Step4AdditionalSettings(installerView);
        when(installerService.configure(any(), any())).thenReturn(false, true);
        try (var notifications = mockStatic(NotificationUtils.class)) {
            step.nextBtnEvent();
            notifications.verify(() -> NotificationUtils.error(
                    "Installation could not be completed. Check the server logs and try again."));
            verify(VaadinSession.getCurrent(), never()).close();

            step.nextBtnEvent();

            verify(VaadinSession.getCurrent()).close();
            verify(installerService, times(2)).configure(any(), any());
        }
    }

    @Test
    void whenBackBtnEventForMultiModeThenNoException() {
        Step4AdditionalSettings step = new Step4AdditionalSettings(installerView);

        assertDoesNotThrow(step::backBtnEvent);
    }

    @Test
    void whenBackBtnEventForSingleModeThenNoException() {
        installerView.getSettings().setInstallationMode(InstallationMode.SINGLE);
        Step4AdditionalSettings step = new Step4AdditionalSettings(installerView);

        assertDoesNotThrow(step::backBtnEvent);
    }
}
