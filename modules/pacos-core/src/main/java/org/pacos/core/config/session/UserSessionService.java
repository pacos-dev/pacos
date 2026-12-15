package org.pacos.core.config.session;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.pacos.base.security.PermissionName;
import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.core.component.user.proxy.UserProxyService;
import org.pacos.core.system.cookie.CookieUtils;
import org.pacos.core.system.view.login.LoginForm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.server.WrappedSession;
import jakarta.servlet.http.Cookie;

@Service
public class UserSessionService {

    private static final Logger LOG = LoggerFactory.getLogger(UserSessionService.class);
    private static final AtomicInteger GUEST_COUNTER = new AtomicInteger(1);
    private final UserProxyService userProxyService;

    @Autowired
    public UserSessionService(UserProxyService userProxyService) {
        this.userProxyService = userProxyService;
    }

    public static boolean isLogIn(UserProxyService proxyService) {
        boolean logIn = VaadinSession.getCurrent().getAttribute(UserSession.class) != null;
        if (!logIn && proxyService.isSingleUserMode()) {
            Optional<UserDTO> admin = proxyService.loadUserByLogin("admin");
            if (admin.isEmpty() || admin.get().isGuestSession()) {
                return false;
            }
            Set<Integer> roles = proxyService.loadUserRoles(admin.get().getId());
            if (!roles.contains(UserSession.ROOT_ROLE)) {
                return false;
            }
            createSessionForUser(admin.get(), roles, proxyService);
            return true;
        }
        return logIn;
    }

    public static void logOut() {
        VaadinSession session = VaadinSession.getCurrent();
        CookieUtils.removeCookie(CookieUtils.TOKEN);
        destroyUserSession();
        session.close();
    }

    /**
     * Invalidates a Vaadin session when its UI system is in an unrecoverable state.
     *
     * @param reason diagnostic reason for invalidating the session
     */
    public static void invalidateCorruptedSession(String reason) {
        VaadinSession vaadinSession = VaadinSession.getCurrent();
        if (vaadinSession == null) {
            LOG.error("Cannot invalidate corrupted session because no VaadinSession is bound. Reason: {}", reason);
            return;
        }

        WrappedSession httpSession = vaadinSession.getSession();
        UserSession userSession = vaadinSession.getAttribute(UserSession.class);
        String userName = userSession == null ? "unknown" : userSession.getUserName();
        UI ui = UI.getCurrent();
        int uiId = ui == null ? -1 : ui.getUIId();

        LOG.error("Invalidating corrupted PacOS session. user={}, uiId={}, reason={}",
                userName, uiId, reason);

        logOut();

        if (ui != null) {
            ui.getPage().setLocation("login");
        }

        httpSession.invalidate();
    }

    public void initializeGuestSession() {
        if (VaadinSession.getCurrent().getAttribute(UserSession.class) == null) {
            int number = GUEST_COUNTER.getAndIncrement();
            createSessionForUser(Optional.of(new UserDTO("Guest " + number)), userProxyService);
        }
    }

    public static void destroyUserSession() {
        VaadinSession vaadin = VaadinSession.getCurrent();
        if (vaadin == null) {
            return;
        }
        UserSession session = vaadin.getAttribute(UserSession.class);
        if (session == null) {
            return;
        }
        UI previous = UI.getCurrent();
        try {
            // Logout/session destruction already owns the session lock.
            // Keep the old authenticated owner until every UI has finished cleanup.
            session.getUISystemEntries().forEach((ui, system) -> {
                try {
                    UI.setCurrent(ui);
                    if (system.getWindowManager() != null) {
                        system.getWindowManager().detachAll();
                    }
                } catch (RuntimeException exception) {
                    LOG.warn("Failed to close windows during session destruction", exception);
                }
            });
        } finally {
            UI.setCurrent(previous);
            vaadin.setAttribute(UserSession.class, null);
        }
    }

    public static boolean autoLogin(UserProxyService proxyService) {
        Optional<Cookie> token = CookieUtils.getCookie(CookieUtils.TOKEN);
        if (token.isEmpty()) {
            return false;
        }
        String tokenValue = token.get().getValue();
        Optional<UserDTO> userDTO = proxyService.loadUserByToken(tokenValue);
        createSessionForUser(userDTO, proxyService);
        return userDTO.isPresent();
    }

    private static void createSessionForUser(Optional<UserDTO> userDTO, UserProxyService userProxyService) {
        if (userDTO.isPresent()) {
            UserDTO user = userDTO.get();
            createSessionForUser(user, userProxyService.loadUserRoles(user.getId()), userProxyService);
        }
    }

    private static void createSessionForUser(UserDTO user, Set<Integer> roles, UserProxyService proxyService) {
        Set<PermissionName> permissions = proxyService.loadUserPermissions(user.getId(), roles);
        UserSession session = new UserSession(user, permissions, roles);
        VaadinSession.getCurrent().setAttribute(UserSession.class, session);
        LOG.debug("Session initialized for user {}", user);
    }

    public boolean initializeSession(LoginForm loginForm) {
        if (!userProxyService.isValidCredentials(loginForm)) {
            return false;
        }

        if (VaadinSession.getCurrent().getAttribute(UserSession.class) == null) {
            Optional<UserDTO> userDTO = userProxyService.loadUserByLogin(loginForm.getLogin());
            createSessionForUser(userDTO, userProxyService);
        }

        return VaadinSession.getCurrent().getAttribute(UserSession.class) != null;
    }

    public void storeToken(String token) {
        UserSession userSession = UserSession.getCurrent();
        userProxyService.saveToken(token, userSession.getUser());
    }

    public boolean isValidCredentials(LoginForm loginForm) {
        return userProxyService.isValidCredentials(loginForm);
    }
}