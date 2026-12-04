package org.pacos.base.window.config.impl;

import java.util.List;

import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.ModalWindow;
import org.pacos.base.window.WindowState;
import org.pacos.base.window.config.WindowConfig;

import com.vaadin.flow.component.orderedlayout.VerticalLayout;

/**
 * Basic implementation of ModuleConfig for {@link ModalWindow}.
 * Content must be set before this class will be used by {@link org.pacos.base.window.manager.WindowManager}
 */
public class ModalWindowConfig implements WindowConfig {

    private VerticalLayout content = new VerticalLayout();
    private String icon;
    private List<String> stylesheets = List.of();
    private String title = "Window";
    private boolean warning = false;
    private boolean allowMultipleInstance = true;
    private final WindowState windowState = new WindowState();

    public ModalWindowConfig() {
        windowState.modal();
    }
    @Override
    public String title() {
        return title;
    }

    @Override
    public String icon() {
        return icon;
    }

    @Override
    public Class<? extends DesktopWindow> activatorClass() {
        return ModalWindow.class;
    }

    @Override
    public boolean isApplication() {
        return false;
    }

    @Override
    public boolean isAllowMultipleInstance() {
        return allowMultipleInstance;
    }

    @Override
    public boolean isAllowedForMinimize() {return false;}

    @Override
    public List<String> stylesheets() {
        return stylesheets;
    }

    /**
     * Sets the ordered stylesheet URLs required by this modal.
     *
     * @param stylesheets non-null list of stylesheet URLs
     */
    public void setStylesheets(List<String> stylesheets) {
        this.stylesheets = List.copyOf(stylesheets);
    }

    public void setContent(VerticalLayout content) {
        this.content = content;
    }

    public void setIcon(String icon) {
        this.icon = icon;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public void setAllowMultipleInstance(boolean allowMultipleInstance) {
        this.allowMultipleInstance = allowMultipleInstance;
    }

    public VerticalLayout getContent() {
        return content;
    }

    public WindowState getWindowState() {
        return windowState;
    }

    public boolean isWarning() {
        return warning;
    }

    public void setWarning(boolean warning) {
        this.warning = warning;
    }
}
