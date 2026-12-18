package org.pacos.base.session;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.VaadinSession;
import java.io.Serializable;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.pacos.base.event.UISystem;
import org.pacos.base.security.Permission;
import org.pacos.base.security.PermissionName;
import org.pacos.base.security.PermissionScope;
import org.pacos.base.security.SecurityManager;
import org.pacos.base.utils.notification.NotificationUtils;

/**
 * This object represents the user's session.
 * It provides the ability to associate any data with a given session
 * Contains also information about opened browser window
 */
public class UserSession implements SecurityManager, Serializable {

    public static final int ROOT_ROLE = 2;

    /* Session owner */
    private final transient UserDTO user;
    /* User session data */
    private final Map<String, Object> objectMap = new HashMap<>();

    /*UI map. Each browser window is a single entry in this map */
    private final Map<UI, UISystem> uiSystems = new HashMap<>();
    private final Set<PermissionName> permissions;
    private final Set<Integer> roles;

    public UserSession(UserDTO user) {
        this(user, Set.of(), Set.of());
    }

    public UserSession(UserDTO user, Set<PermissionName> permissions) {
        this(user, permissions, Set.of());
    }

    public UserSession(UserDTO user, Set<PermissionName> permissions, Set<Integer> roles) {
        this.user = user;
        this.permissions = Set.copyOf(permissions);
        this.roles = Set.copyOf(roles);
    }

    public static UserSession getCurrent() {
        return VaadinSession.getCurrent().getAttribute(UserSession.class);
    }

    public int getUserId() {
        return user.getId();
    }

    public void setUiSystem(UISystem uiSystem) {
        UI current = UI.getCurrent();
        if (current != null && uiSystem != null) {
            uiSystems.entrySet().removeIf(entry -> entry.getKey() != current && entry.getValue() == uiSystem);
        }
        uiSystems.put(current, uiSystem);
    }

    public UISystem getUISystem() {
        return uiSystems.get(UI.getCurrent());
    }

    public UISystem getUISystem(UI ui) {
        return uiSystems.get(ui);
    }

    /** Snapshot of all UI owners, including minimized or temporarily detached windows. */
    public Map<UI, UISystem> getUISystemEntries() {
        Map<UI, UISystem> snapshot = new HashMap<>(uiSystems);
        snapshot.entrySet().removeIf(entry -> entry.getKey() == null || entry.getValue() == null);
        return Map.copyOf(snapshot);
    }

    public Collection<UISystem> getUISystems() {
        return uiSystems.values();
    }

    public Set<UI> getUIs() {
        return uiSystems.keySet().stream().filter(ui -> ui.isVisible() && ui.isAttached()).collect(Collectors.toSet());
    }

    public String getUserName() {
        return user.getUserName();
    }

    public void addToSession(String key, Object value) {
        objectMap.put(key, value);
    }

    public Object getFromSession(String key) {
        return objectMap.get(key);
    }

    public void removeFromSession(String key) {
        objectMap.remove(key);
    }

    public UserDTO getUser() {
        return user;
    }

    public Set<Integer> getRoles() {
        return roles;
    }

    public boolean hasRole(Integer roleId) {
        return roles.contains(roleId);
    }

    /** Administrative privileges depend on role membership, never on a user ID. */
    public boolean isAdminSession() {
        return user != null && !user.isGuestSession() && hasRole(ROOT_ROLE);
    }

    public Set<PermissionName> getPermissions() {
        return permissions;
    }

    public void restoreUISystem(UI detachedUI) {
        if (detachedUI == null) {
            return;
        }
        UI current = UI.getCurrent();
        if (current == null) {
            return;
        }
        UISystem system = uiSystems.remove(detachedUI);
        if (system != null) {
            setUiSystem(system);
        }
    }

    public boolean hasActionPermission(Permission permission) {
        boolean result = hasPermission(permission);
        if (!result && VaadinSession.getCurrent() != null) {
            NotificationUtils.info("You don't have permission for this action: " + permission.getKey());
        }
        return result;
    }

    public boolean hasPermission(Permission permission) {
        UserDTO currentUser = getUser();
        return permission.getScope() == PermissionScope.UI && currentUser != null && (isAdminSession() || permissions.stream().anyMatch(e ->
                e.key().equals(permission.getKey())));
    }
}