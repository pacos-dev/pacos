package org.pacos.core.component.installer.service;

import java.util.UUID;

import org.pacos.base.session.UserDTO;
import org.pacos.core.component.installer.settings.InstallerSettings;
import org.pacos.core.component.security.domain.Role;
import org.pacos.core.component.user.proxy.UserProxyService;
import org.pacos.core.component.user.service.UserForm;
import org.pacos.core.system.view.login.LoginForm;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates user configuration.
 * 'system' user is used by pacos to manage guest account
 */
@Component
public class UserConfiguration {

    private static final String ADMIN = "admin";
    private static final String GUEST = "guest";

    private final UserProxyService userProxyService;

    @Autowired
    public UserConfiguration(UserProxyService userProxyService) {
        this.userProxyService = userProxyService;
    }

    /** Creates or resumes the initial accounts without replacing existing credentials. */
    @Transactional("coreTransactionManager")
    public UserDTO configure(InstallerSettings installerSettings) {
        boolean single = installerSettings.getInstallationMode().isSingle();
        UserForm admin = single ? new UserForm(ADMIN, ADMIN, ADMIN) : installerSettings.getAccountData();
        validateAdmin(admin, single);
        String guestPassword = UUID.randomUUID().toString();
        UserDTO guest = userProxyService.loadUserByLogin(GUEST).orElseGet(
                () -> userProxyService.getUserService().createGuestAccount(
                        new UserForm(GUEST, guestPassword, guestPassword)));
        if (guest.getId() != UserDTO.GUEST_ID) {
            throw new IllegalStateException("Guest account has an unexpected reserved identity");
        }
        ensureRole(guest, Role.GUEST_ROLE);

        UserDTO user = userProxyService.loadUserByLogin(admin.getLogin())
                .orElseGet(() -> userProxyService.createAccount(admin));
        if (user.getId() == UserDTO.GUEST_ID) {
            throw new IllegalStateException("Guest account cannot become the administrator");
        }
        if (!single && !userProxyService.isValidCredentials(new LoginForm(admin.getLogin(), admin.getPassword()))) {
            throw new IllegalStateException("Initial administrator credentials do not match the existing account");
        }
        ensureRole(user, Role.ROOT_ROLE);
        return user;
    }

    private static void validateAdmin(UserForm form, boolean single) {
        String login = form.getLogin();
        String password = form.getPassword();
        if (login == null || login.isBlank() || login.length() > 200 || GUEST.equalsIgnoreCase(login)
                || (!single && (password == null || password.isBlank() || password.length() > 200
                || !password.equals(form.getRepeatPassword())))) {
            throw new IllegalArgumentException("Invalid initial administrator configuration");
        }
    }

    private void ensureRole(UserDTO user, int role) {
        userProxyService.getUserService().addRole(role, user.getId());
        if (!userProxyService.loadUserRoles(user.getId()).contains(role)) {
            throw new IllegalStateException("Required initial account role is unavailable");
        }
    }
}
