package org.pacos.core.component.installer.view.steps;

import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.Binder;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.pacos.core.component.installer.settings.InstallationMode;
import org.pacos.core.component.installer.settings.InstallerSettings;
import org.pacos.core.component.installer.view.InstallerView;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Step3SetAdminPasswordTest {

    @Test
    void whenCreateStep3ThenNoException() {
        InstallerView installerView = Mockito.mock(InstallerView.class);
        when(installerView.getSettings()).thenReturn(new InstallerSettings());

        assertDoesNotThrow(() -> new Step3SetAdminPassword(installerView));
    }

    @Test
    void whenNextBtnEventThenNoException() {
        InstallerView installerView = Mockito.mock(InstallerView.class);
        InstallerSettings installerSettings = new InstallerSettings();
        installerSettings.setInstallationMode(InstallationMode.SINGLE);
        when(installerView.getSettings()).thenReturn(installerSettings);

        assertDoesNotThrow(() -> new Step3SetAdminPassword(installerView).nextBtnEvent());
    }

    @Test
    void whenPasswordsDifferThenRemainOnAccountStep() {
        InstallerView view = Mockito.mock(InstallerView.class);
        InstallerSettings settings = new InstallerSettings();
        settings.setInstallationMode(InstallationMode.MULTI);
        when(view.getSettings()).thenReturn(settings);
        var step = new Step3SetAdminPassword(view);
        fillCredentials(step, "operator", "secret", "different");

        step.nextBtnEvent();

        verify(view, never()).setView(any());
    }

    @Test
    void whenPasswordsMatchThenStoreBothValuesAndContinue() {
        InstallerView view = Mockito.mock(InstallerView.class);
        InstallerSettings settings = new InstallerSettings();
        settings.setInstallationMode(InstallationMode.MULTI);
        when(view.getSettings()).thenReturn(settings);
        var step = new Step3SetAdminPassword(view);
        fillCredentials(step, "operator", "secret", "secret");

        step.nextBtnEvent();

        assertEquals("operator", settings.getAccountData().getLogin());
        assertEquals("secret", settings.getAccountData().getPassword());
        assertEquals("secret", settings.getAccountData().getRepeatPassword());
        verify(view).setView(any(Step4AdditionalSettings.class));
    }

    private void fillCredentials(Step3SetAdminPassword step, String login, String password, String repeated) {
        Binder<?> binder = (Binder<?>) ReflectionTestUtils.getField(step, "binder");
        binder.getFields().forEach(field -> {
            if (field instanceof TextField text) {
                text.setValue(login);
            } else if (field instanceof PasswordField secret) {
                secret.setValue("Password".equals(secret.getLabel()) ? password : repeated);
            }
        });
    }

    @Test
    void whenBackBtnEventThenNoException() {
        InstallerView installerView = Mockito.mock(InstallerView.class);
        when(installerView.getSettings()).thenReturn(new InstallerSettings());

        assertDoesNotThrow(() -> new Step3SetAdminPassword(installerView).backBtnEvent());
    }
}