package org.pacos.core.system.window;

import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Paragraph;
import java.util.ArrayList;
import java.util.List;

import org.pacos.base.component.Theme;
import org.pacos.base.component.icon.PacosIcon;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.DivUtils;
import org.pacos.base.utils.component.ImageUtils;
import org.pacos.base.utils.component.ParagraphUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.config.session.UserSessionService;
import org.pacos.core.system.event.RestartSystemEvent;
import org.pacos.core.system.window.config.LogoutWindowConfig;
import org.pacos.theme.PacosButtonVariant;
import org.springframework.context.annotation.Scope;

@Scope("prototype")
public class LogoutWindow extends DesktopWindow {

    public LogoutWindow(LogoutWindowConfig moduleConfig, RegistryProxy registryProxy) {
        super(moduleConfig);
        allowCloseOnEsc();
        addThemeName(Theme.BLACK_WINDOW.getName());
        this.removeThemeName("app-dialog");
        getHeader().removeAll();
        setDraggable(false);
        setResizable(false);
        setModality(ModalityMode.STRICT);
        setWidth("450px");
        setMaxWidth("calc(100vw - 32px)");
        setHeight("auto");
        setMaxHeight("calc(100dvh - 32px)");
        setCloseOnOutsideClick(false);

        Button cancel = new ButtonUtils("Cancel")
                .asNeutral()
                .withClickListener(e -> onCancel());

        Button logOut = new ButtonUtils("Log out")
                .withThemes(PacosButtonVariant.DANGER.getVariantName())
                .withClickListener(e -> {
                    onCancel();
                    UserSessionService.logOut();
                });

        if (!UserSession.getCurrent().getUser().isGuestSession() && registryProxy.isRestartRequired()) {
            Button restart = new ButtonUtils("Restart server")
                    .withThemes(PacosButtonVariant.DANGER.getVariantName())
                    .withClickListener(e -> RestartSystemEvent.fireEvent());
            restart.setTooltipText("Restart server is required to apply configuration changes. " +
                    "Click this button if you want to restart the server now.");
            getFooter().add(restart);
        }
        getFooter().add(cancel, logOut);


        List<WindowConfig> runningWindows = new ArrayList<>();
        uiSystem.getWindowManager().getAllInitializedWindows().forEach(w -> runningWindows.add(w.getConfig()));
        DivUtils windowBlock = new DivUtils();
        if (!runningWindows.isEmpty()) {
            windowBlock.add(new Paragraph("The following apps are still running:"));
            DivUtils icons = new DivUtils().withStyle("display", "flex")
                    .withStyle("flex-wrap", "wrap").withStyle("gap", "10px");
            windowBlock.add(icons);
            for (WindowConfig config : runningWindows) {
                final Image icon = getImage(config.icon());
                icons.add(icon);
            }
        }
        add(new DivUtils().withStyle("padding", "20px")
                .withStyle("display", "flex").withStyle("align-items", "flex-start")
                .withStyle("gap", "16px").withStyle("box-sizing", "border-box")
                .withComponents(
                        getImage(PacosIcon.POWER_OFF.getUrl()),
                        new DivUtils().withStyle("flex", "1").withStyle("min-width", "0")
                                .withComponents(
                                        new Paragraph("Are you sure you want to Log Out?"),
                                        new ParagraphUtils("This will close any open apps and destroy your session")
                                                .withStyle("color", "rgb(149 149 149)")
                                                .withStyle("margin-top", "-7px"),
                                        windowBlock
                                )
                ));
    }

    private static Image getImage(String iconPath) {
        final Image icon = new ImageUtils(iconPath, "icon");
        icon.setWidth(40, Unit.PIXELS);
        icon.setHeight(40, Unit.PIXELS);
        icon.getStyle().set("flex-shrink", "0");
        return icon;
    }

    public void onCancel() {
        uiSystem.notify(ModuleEvent.MODULE_SHUTDOWN, this);
    }

}