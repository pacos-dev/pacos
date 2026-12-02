package org.pacos.core.component.menu;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.icon.VaadinIcon;
import java.time.Instant;

import org.pacos.base.component.Style;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.DivUtils;
import org.pacos.core.component.variable.view.plugin.VariablePlugin;
import org.pacos.core.system.event.OpenSystemInfoEvent;
import org.pacos.core.system.event.OpenVariablePluginEvent;
import org.pacos.core.system.event.ShowLogoutWindowEvent;
import org.pacos.core.system.proxy.AppProxy;
import org.pacos.theme.PacosIconVariant;
import org.pacos.theme.PacosStyle;

/** Builds the desktop toolbar with application, session, user and system actions. */
public class MenuSystem extends Div {

    public MenuSystem(AppProxy appProxy) {
        setWidth("100%");
        setClassName(PacosStyle.MENU_SYSTEM.getStyle());

        ApplicationsModal modal = new ApplicationsModal(appProxy.getPluginState());
        final Button homeButton = new ButtonUtils("Applications", new Icon(VaadinIcon.SEARCH))
                .withClickListener(e -> modal.open())
                .withStyle(Style.USER_SELECT.value(), "none")
                .withClassName(PacosStyle.MENU_BTN.getStyle());
        UserSession userSession = UserSession.getCurrent();

        add(homeButton);

        final DivUtils clock = new DivUtils().withId("clock");
        String serverTime = Instant.now().toEpochMilli() + "";
        clock.getElement().setAttribute("time", serverTime);
        clock.setText("00:00");
        clock.getElement().setAttribute("title", "Server time");
        add(clock);

        final String btnClassName = PacosStyle.MENU_BTN.getStyle();

        UISystem uiSystem = userSession.getUISystem();
        Icon powerOffBtn = VaadinIcon.POWER_OFF.create();
        if (appProxy.getRegistryProxy().isRestartRequired()) {
            PacosIconVariant.RED_CIRCLE.applyTo(powerOffBtn);
        } else {
            UISystem.getCurrent().subscribe(ModuleEvent.RESTART_REQUIRED, e ->
                    getUI().ifPresent(ui -> ui.access(() -> PacosIconVariant.RED_CIRCLE.applyTo(powerOffBtn))));
        }

        ButtonUtils logoutButton = new ButtonUtils(powerOffBtn).withClassName(btnClassName)
                .floatRight()
                .withTooltip("Logout")
                .withClickListener(e -> ShowLogoutWindowEvent.fireEvent(uiSystem));
        logoutButton.setId("logout-button");
        add(logoutButton);

        ButtonUtils userPanelButton = new ButtonUtils(VaadinIcon.USER.create()).withClassName(btnClassName)
                .floatRight()
                .withTooltip("User panel");
        UserPanelPopover userPanel = new UserPanelPopover(appProxy, uiSystem);
        userPanel.setTarget(userPanelButton);
        add(userPanelButton, userPanel);

        ButtonUtils buttonUtils = new ButtonUtils(new SvgIcon("icons/variable.svg", "Variable")).withClassName(btnClassName)
                .floatRight()
                .withTooltip("User variables");
        add(buttonUtils);

        VariablePlugin variablePlugin = new VariablePlugin(appProxy.getUserVariableCollectionProxy(),
                appProxy.getUserVariableProxy(), appProxy.getUserProxyService());
        ComponentUtil.setData(UI.getCurrent(), VariablePlugin.class, variablePlugin);
        add(variablePlugin);

        buttonUtils.addClickListener(e -> OpenVariablePluginEvent.fireEvent(uiSystem, variablePlugin, appProxy.getRegistryProxy()));

        boolean updateAvailable = appProxy.getRegistryProxy().isSystemToUpdate();
        Icon icon = VaadinIcon.INFO_CIRCLE.create();
        if (updateAvailable) {
            PacosIconVariant.RED_CIRCLE.applyTo(icon);
        }
        UISystem.getCurrent().subscribe(ModuleEvent.UPDATE_AVAILABLE, e -> PacosIconVariant.RED_CIRCLE.applyTo(icon));
        add(new ButtonUtils(icon).withClassName(btnClassName)
                .floatRight()
                .withTooltip("About PacOS")
                .withClickListener(e -> OpenSystemInfoEvent.fireEvent(uiSystem)));
    }

}
