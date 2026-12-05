package org.pacos.base.window;

import java.util.Objects;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;

import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.theme.PacosSvgIcon;

public class WindowHeader extends Div {

    private final Div left = new Div();
    private final Div right = new Div();
    private final Div center = new Div();
    private final DesktopWindow desktopWindow;
    private final UISystem uiSystem;
    private final Span titleLabel;
    private Button expandBtn;
    private Button minimizeBtn;
    private Button closeBtn;

    public WindowHeader(String title, DesktopWindow desktopWindow, UISystem uiSystem) {
        this.uiSystem = uiSystem;
        left.setClassName("header-left");
        right.setClassName("header-right");
        center.setClassName("header-center");


        setClassName("header");
        addClassName("pacos-window-header");
        this.titleLabel = new Span(title);
        titleLabel.setClassName("header-label");
        add(left, center, right);
        addToCenter(titleLabel);
        this.desktopWindow = desktopWindow;

        addCloseButton(buildCloseButton());
        addMinimizeButton(buildMinimizeButton());
        addExpandButton(buildExpandButton());

    }

    public void addToLeftSide(Component component) {
        left.add(component);
    }

    public void addToCenter(Component component) {
        center.add(component);
    }

    public void addToRightSide(Component component) {
        right.add(component);
    }

    public void addCloseButton(Button closeBtn) {
        replaceControl(this.closeBtn, closeBtn);
        this.closeBtn = closeBtn;
        orderControls();
    }

    public void addExpandButton(Button expandBtn) {
        replaceControl(this.expandBtn, expandBtn);
        this.expandBtn = expandBtn;
        orderControls();
    }

    public void addMinimizeButton(Button minimizeBtn) {
        replaceControl(this.minimizeBtn, minimizeBtn);
        this.minimizeBtn = minimizeBtn;
        orderControls();
    }

    private void replaceControl(Button previous, Button replacement) {
        Objects.requireNonNull(replacement, "window control");
        if (previous != null && previous != replacement && previous.getParent().orElse(null) == left) {
            left.remove(previous);
        }
        if (replacement.getParent().orElse(null) != left) {
            left.add(replacement);
        }
    }

    private void orderControls() {
        int index = 0;
        for (Button control : new Button[]{closeBtn, minimizeBtn, expandBtn}) {
            if (control != null && control.getParent().orElse(null) == left) {
                left.addComponentAtIndex(index++, control);
            }
        }
    }

    public void onHeaderDblClick() {
        expandEvent(expandBtn);
    }
    private Button buildExpandButton() {
        Button btn = new Button(PacosSvgIcon.WINDOW_MAXIMIZE.create());
        btn.addClickListener(e -> expandEvent(btn));
        btn.setClassName("header-btn btn-expand");
        btn.getElement().setAttribute("aria-label", "Maximize window");
        return btn;
    }

    private void expandEvent(Button btn) {
        expandOrRestore();
        if (desktopWindow.getExpandInfo().isExpanded()) {
            btn.setIcon(PacosSvgIcon.WINDOW_RESTORE.create());
            btn.getElement().setAttribute("aria-label", "Restore window");
        } else {
            btn.setIcon(PacosSvgIcon.WINDOW_MAXIMIZE.create());
            btn.getElement().setAttribute("aria-label", "Maximize window");
        }
    }

    private void expandOrRestore() {
        desktopWindow.getExpandInfo().expand();
        if (desktopWindow.getExpandInfo().isExpanded()) {
            desktopWindow.addThemeName("no-radius");
            desktopWindow.addThemeName("expanded_window");
        } else {
            desktopWindow.removeThemeName("no-radius");
            desktopWindow.removeThemeName("expanded_window");
        }
    }

    private Button buildMinimizeButton() {
        var btn = new Button(PacosSvgIcon.MINUS.create(),
                e -> uiSystem.getWindowManager().showOrHideAlreadyCreatedWindow(desktopWindow, false));
        btn.setClassName("header-btn btn-minimize");
        btn.getElement().setAttribute("aria-label", "Minimize window");
        return btn;
    }

    private Button buildCloseButton() {
        var btn = new Button(PacosSvgIcon.CLOSE.create(), e -> uiSystem.notify(ModuleEvent.MODULE_SHUTDOWN, desktopWindow));
        btn.setClassName("header-btn btn-close");
        btn.getElement().setAttribute("aria-label", "Close window");
        return btn;
    }


    public Div getLeft() {
        return left;
    }

    public Div getRight() {
        return right;
    }

    public Div getCenter() {
        return center;
    }

    public Button getExpandBtn() {
        return expandBtn;
    }

    public Button getMinimizeBtn() {
        return minimizeBtn;
    }

    public Button getCloseBtn() {
        return closeBtn;
    }

    public Span getTitleLabel() {
        return titleLabel;
    }
}
