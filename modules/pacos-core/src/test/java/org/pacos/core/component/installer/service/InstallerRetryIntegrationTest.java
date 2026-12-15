package org.pacos.core.component.installer.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import javax.sql.DataSource;

import org.config.IntegrationTestContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.pacos.base.session.UserDTO;
import org.pacos.core.component.dock.domain.DockConfiguration;
import org.pacos.core.component.dock.service.DockService;
import org.pacos.core.component.installer.settings.InstallationMode;
import org.pacos.core.component.installer.settings.InstallerSettings;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.security.domain.Role;
import org.pacos.core.component.settings.view.PanelSettings;
import org.pacos.core.component.user.proxy.UserProxyService;
import org.pacos.core.component.user.repository.UserRepository;
import org.pacos.core.component.user.service.UserForm;
import org.pacos.core.component.variable.view.PanelVariable;
import org.pacos.core.system.view.login.LoginForm;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@TestPropertySource(properties = "jdbc.url=jdbc:hsqldb:mem:installer_retry;DB_CLOSE_DELAY=-1")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InstallerRetryIntegrationTest extends IntegrationTestContext {

    @Autowired
    private InstallerService installer;
    @Autowired
    private RegistryProxy registry;
    @Autowired
    private UserProxyService users;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private DockService dock;
    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void reset() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("DELETE FROM APP_DOCK_CONFIG");
        jdbc.update("DELETE FROM APP_ROLE_USER");
        jdbc.update("DELETE FROM APP_USER");
        for (RegistryName name : List.of(RegistryName.INSTALLED, RegistryName.SINGLE_MODE,
                RegistryName.REGISTRATION_PANEL, RegistryName.GUEST_MODE, RegistryName.LOG_PERMISSION,
                RegistryName.AUTO_UPDATE_ENABLED, RegistryName.AUTO_UPDATE_PLUGIN_ENABLED)) {
            registry.delete(name);
        }
    }

    @ParameterizedTest
    @CsvSource({"SINGLE,0.70", "MULTI,0.70", "SINGLE,0.95", "MULTI,0.95"})
    void whenProvisioningFailsThenRollbackAndRetryWithReservedGuestAndRootRole(
            InstallationMode mode, double failurePoint) {
        InstallerSettings settings = settings(mode);
        assertThrows(IllegalStateException.class, () -> installer.configure(settings, progress -> {
            if (progress == failurePoint) {
                throw new IllegalStateException("simulated failure");
            }
        }));

        assertFalse(registry.isInstalled());
        assertTrue(registry.readRegistry(RegistryName.SINGLE_MODE).isEmpty());
        assertEquals(0, userRepository.count());
        assertEquals(0, new JdbcTemplate(dataSource).queryForObject(
                "SELECT COUNT(*) FROM APP_DOCK_CONFIG", Integer.class));

        assertTrue(installer.configure(settings, progress -> {
            if (progress == 1) {
                assertTrue(registry.isInstalled());
            }
        }));

        UserDTO admin = assertProvisioned(settings);
        if (failurePoint == 0.95) {
            assertNotEquals(2, admin.getId());
        }
    }

    @ParameterizedTest
    @EnumSource(InstallationMode.class)
    void whenPartialAccountsAndDockAlreadyExistThenRetryPreservesIdentityAndAddsMissingConfiguration(
            InstallationMode mode) {
        InstallerSettings settings = settings(mode);
        users.getUserService().createGuestAccount(new UserForm("guest", "random-guest", "random-guest"));
        UserDTO initial = users.createAccount(mode.isSingle()
                ? new UserForm("admin", "admin", "admin") : settings.getAccountData());
        assertFalse(users.loadUserRoles(initial.getId()).contains(Role.ROOT_ROLE));
        dock.addActivator(PanelSettings.class.getSimpleName(), initial.getId());
        registry.saveRegistry(RegistryName.AUTO_UPDATE_PLUGIN_ENABLED, false);
        assertFalse(registry.isInstalled());

        assertTrue(installer.configure(settings, ignored -> {}));

        assertEquals(initial.getId(), assertProvisioned(settings).getId());
        assertFalse(registry.readBoolean(RegistryName.AUTO_UPDATE_PLUGIN_ENABLED, true));

        assertTrue(installer.configure(settings, ignored -> {}));

        assertEquals(initial.getId(), assertProvisioned(settings).getId());
    }

    @Test
    void whenExistingGroupAccountCredentialsDoNotMatchThenDoNotGrantRootOrMarkInstalled() {
        InstallerSettings settings = settings(InstallationMode.MULTI);
        users.getUserService().createGuestAccount(new UserForm("guest", "random-guest", "random-guest"));
        UserDTO existing = users.createAccount(new UserForm("operator", "different", "different"));

        assertThrows(IllegalStateException.class, () -> installer.configure(settings, ignored -> {}));

        assertFalse(registry.isInstalled());
        assertFalse(users.loadUserRoles(existing.getId()).contains(Role.ROOT_ROLE));
        assertTrue(users.isValidCredentials(new LoginForm("operator", "different")));
        assertEquals(2, userRepository.count());
    }

    @Test
    void whenAlreadyInstalledThenDoNotChangeAccountsOrRegistry() {
        InstallerSettings settings = settings(InstallationMode.SINGLE);
        installer.configure(settings, ignored -> {});
        UserDTO initial = assertProvisioned(settings);

        List<Double> progress = new ArrayList<>();
        assertTrue(installer.configure(settings(InstallationMode.MULTI), progress::add));

        assertEquals(List.of(1.0), progress);
        assertTrue(registry.isSingleMode());
        assertEquals(initial.getId(), assertProvisioned(settings).getId());
        assertTrue(users.loadUserByLogin("operator").isEmpty());
    }

    @Test
    void whenFinalProgressCallbackThrowsAfterCommitThenInstallationStillSucceeds() {
        InstallerSettings settings = settings(InstallationMode.MULTI);
        assertTrue(installer.configure(settings, progress -> {
            if (progress == 1) {
                throw new IllegalStateException("detached progress");
            }
        }));

        assertProvisioned(settings);
    }

    @Test
    void whenAdministratorLoginIsGuestThenRejectWithoutPersistingAnything() {
        InstallerSettings settings = settings(InstallationMode.MULTI);
        settings.getAccountData().setLogin("guest");

        assertThrows(IllegalArgumentException.class, () -> installer.configure(settings, ignored -> {}));

        assertFalse(registry.isInstalled());
        assertEquals(0, userRepository.count());
    }

    private UserDTO assertProvisioned(InstallerSettings settings) {
        assertTrue(registry.isInstalled());
        assertEquals(settings.getInstallationMode().isSingle(), registry.isSingleMode());
        String login = settings.getInstallationMode().isSingle() ? "admin" : "operator";
        UserDTO guest = users.loadUserByLogin("guest").orElseThrow();
        UserDTO admin = users.loadUserByLogin(login).orElseThrow();
        assertEquals(UserDTO.GUEST_ID, guest.getId());
        assertNotEquals(UserDTO.GUEST_ID, admin.getId());
        assertTrue(users.loadUserRoles(guest.getId()).contains(Role.GUEST_ROLE));
        assertFalse(users.loadUserRoles(guest.getId()).contains(Role.ROOT_ROLE));
        assertTrue(users.loadUserRoles(admin.getId()).contains(Role.ROOT_ROLE));
        assertEquals(2, userRepository.count());
        assertEquals(Set.of(PanelSettings.class.getSimpleName(), PanelVariable.class.getSimpleName()),
                dock.findByUserIdOrderByOrderNum(admin.getId()).stream()
                        .map(DockConfiguration::getActivatorClass).collect(Collectors.toSet()));
        assertEquals(2, dock.findByUserIdOrderByOrderNum(admin.getId()).size());
        return admin;
    }

    private InstallerSettings settings(InstallationMode mode) {
        InstallerSettings settings = new InstallerSettings();
        settings.setInstallationMode(mode);
        settings.getAccountData().setLogin("operator");
        settings.getAccountData().setPassword("test-password");
        settings.getAccountData().setRepeatPassword("test-password");
        return settings;
    }
}
