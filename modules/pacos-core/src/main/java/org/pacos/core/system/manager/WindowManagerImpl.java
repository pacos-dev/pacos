package org.pacos.core.system.manager;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.pacos.base.event.ModuleEvent;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.ModalWindow;
import org.pacos.base.window.WarningWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.base.window.config.impl.WarningWindowConfig;
import org.pacos.base.window.manager.WindowInitializingException;
import org.pacos.base.window.manager.WindowManager;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.system.event.OpenWindowEvent;
import org.springframework.context.ApplicationContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.vaadin.flow.component.UI;

public class WindowManagerImpl implements WindowManager, Serializable {

    private static final Logger LOG = LoggerFactory.getLogger(WindowManagerImpl.class);

    private final Map<Class<?>, List<DesktopWindow>> createdWindows = new HashMap<>();
    private final LinkedHashSet<DesktopWindow> windowQueue = new LinkedHashSet<>();

    @Override
    public boolean isActive(WindowConfig config) {
        return getActiveWindow(config).isPresent();
    }

    @Override
    public void detachAll() {
        // Snapshot because closing a parent may synchronously remove its children.
        for (DesktopWindow window : getAllInitializedWindows()) {
            if (!getAllInitializedWindows().contains(window)) {
                continue;
            }
            try {
                window.disposeWindowResources();
                window.close();
            } catch (RuntimeException exception) {
                LOG.warn("Window cleanup failed during session shutdown", exception);
            } finally {
                try {
                    window.getElement().removeFromTree();
                } catch (RuntimeException exception) {
                    LOG.warn("Failed to detach closed window", exception);
                }
            }
        }
        createdWindows.clear();
        windowQueue.clear();
    }

    @Override
    public List<DesktopWindow> getAllInitializedWindows() {
        return createdWindows.values().stream().flatMap(List::stream).toList();
    }

    @Override
    public void close(DesktopWindow dw) {
        try {
            dw.disposeWindowResources();
            dw.close();
            if (createdWindows.containsKey(dw.getConfig().activatorClass())) {
                createdWindows.get(dw.getConfig().activatorClass()).remove(dw);
                if (createdWindows.get(dw.getConfig().activatorClass()).isEmpty()) {
                    createdWindows.remove(dw.getConfig().activatorClass());
                }
            }
            windowQueue.remove(dw);
            //If manually programed close action is triggered, (and dif window is open in the same thread)
            //then the wrong window is moved to front
            Optional<DesktopWindow> nextOnFront = getWindowDisplayedOnFront();
            nextOnFront.ifPresent(DesktopWindow::moveToFront);
        } catch (Exception e) {
            NotificationUtils.error(e);
        }
    }

    @Override
    public <T extends WindowConfig> DesktopWindow showWindow(Class<T> clazz) throws WindowInitializingException {
        try {
            var owner = PluginResource.findWindowOwner(clazz)
                    .orElseThrow(() -> new IllegalStateException("Window configuration is unavailable: " + clazz.getName()));
            var moduleConfig = owner.resolveWindowConfig(clazz);

            return initializeAndShow(moduleConfig, () -> owner.createWindow(moduleConfig));
        } catch (Exception e) {
            throw new WindowInitializingException(e);
        }
    }

    @Override
    public DesktopWindow showWindow(DesktopWindow window) throws WindowInitializingException {
        requireWindowAvailable(window.getConfig());
        DesktopWindow dw = manageExistingWindow(window.getConfig());
        if (dw != null) {
            return dw;
        }
        return showCreatedWindow(window);
    }

    public <T extends WindowConfig> DesktopWindow showWindow(Class<T> clazz, ApplicationContext context)
            throws WindowInitializingException {
        try {
            WindowConfig moduleConfig = context.getAutowireCapableBeanFactory().getBean(clazz);

            return initializeAndShow(moduleConfig,
                    () -> context.getAutowireCapableBeanFactory().createBean(moduleConfig.activatorClass()));
        } catch (Exception e) {
            throw new WindowInitializingException(e);
        }
    }

    @Override
    public DesktopWindow showModalWindow(ModalWindowConfig moduleConfig) {
        DesktopWindow dw = manageExistingWindow(moduleConfig);
        if (dw != null) {
            return dw;
        }
        dw = new ModalWindow(moduleConfig);
        return showCreatedWindow(dw);
    }

    @Override
    public DesktopWindow showWarningWindow(WarningWindowConfig windowConfig) {
        DesktopWindow dw = manageExistingWindow(windowConfig);
        if (dw != null) {
            return dw;
        }
        dw = new WarningWindow(windowConfig);
        return showCreatedWindow(dw);
    }

    @Override
    public void showAndMoveToFront(DesktopWindow desktopWindow) {
        showOrHideAlreadyCreatedWindow(desktopWindow, true);
    }

    @Override
    public void showOrHideAlreadyCreatedWindow(DesktopWindow dw, boolean forceShow) {
        if (!dw.isOpened()) {
            OpenWindowEvent.fireEvent(dw, UI.getCurrent());
        } else {
            Optional<DesktopWindow> windowDisplayedOnFront = getWindowDisplayedOnFront();
            if (!forceShow) {
                if(windowDisplayedOnFront.isPresent() && dw.equals(windowDisplayedOnFront.get())) {
                    dw.minimize();
                    //remove from tree to force detach event
                    dw.getElement().removeFromTree();
                }else{
                    dw.moveToFront();
                }
            } else if(windowDisplayedOnFront.isPresent() && !dw.equals(windowDisplayedOnFront.get())) {
                dw.moveToFront();
            }
        }
    }

    @Override
    public List<DesktopWindow> getInitializedWindows(WindowConfig moduleConfig) {
        return createdWindows.get(moduleConfig.activatorClass());
    }

    @Override
    public List<DesktopWindow> getInitializedWindowsOfClass(Class<?> windowClass) {
        return createdWindows.get(windowClass);
    }

    @Override
    public Optional<DesktopWindow> getWindowDisplayedOnFront() {
        if (windowQueue.isEmpty()) {
            return Optional.empty();
        } else {
            DesktopWindow last = null;
            for (DesktopWindow elem : windowQueue) {
                last = elem;
            }
            return Optional.ofNullable(last);
        }
    }

    /**
     * Called by client when switch window on browser
     */
    @Override
    public void markWindowOnTop(DesktopWindow dw) {
        windowQueue.remove(dw);
        windowQueue.add(dw);
    }

    @Override
    public void closeAllInstances(WindowConfig windowConfig) {
        for (DesktopWindow window : getAllInitializedWindows()) {
            if (windowConfig.equals(window.getConfig())) {
                UI owner = window.getUI().orElse(null);
                if (owner == null || owner == UI.getCurrent()) {
                    close(window);
                } else {
                    owner.access(() -> close(window));
                }
            }
        }

    }

    private DesktopWindow showCreatedWindow(DesktopWindow window) {
        OpenWindowEvent.fireEvent(window, UI.getCurrent());
        createdWindows.computeIfAbsent(window.getClass(), e -> new ArrayList<>()).add(window);
        UserSession.getCurrent().getUISystem().notify(ModuleEvent.MODULE_OPENED, window);
        markWindowOnTop(window);
        return window;
    }

    private DesktopWindow manageExistingWindow(WindowConfig moduleConfig) {
        final Optional<DesktopWindow> activeWindow = getActiveWindow(moduleConfig);
        if (!moduleConfig.isAllowMultipleInstance() && activeWindow.isPresent()) {
            final DesktopWindow dw = activeWindow.get();
            if (moduleConfig.isAllowedForMinimize()) {
                showOrHideAlreadyCreatedWindow(dw, false);
            } else {
                dw.moveToFront();
            }
            return dw;
        }
        return null;
    }

    private DesktopWindow initializeAndShow(WindowConfig moduleConfig, Supplier<DesktopWindow> windowFactory) {
        requireWindowAvailable(moduleConfig);
        DesktopWindow dw = manageExistingWindow(moduleConfig);
        if (dw != null) {
            return dw;
        }

        DesktopWindow window = switch (moduleConfig) {
            case ModalWindowConfig config -> new ModalWindow(config);
            case WarningWindowConfig config -> new WarningWindow(config);
            default -> windowFactory.get();
        };
        return showCreatedWindow(window);
    }

    private static void requireWindowAvailable(WindowConfig config) {
        if (PluginResource.isWindowClosing(config.getClass())) {
            throw new WindowInitializingException(new IllegalStateException("Plugin is stopping"));
        }
    }

    Optional<DesktopWindow> getActiveWindow(WindowConfig config) {
        List<DesktopWindow> activeWindowOpt = createdWindows.get(config.activatorClass());
        return activeWindowOpt != null && !activeWindowOpt.isEmpty()
                ? Optional.ofNullable(activeWindowOpt.getFirst()) : Optional.empty();
    }
}