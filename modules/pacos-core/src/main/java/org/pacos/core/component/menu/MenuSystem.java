package org.pacos.core.component.menu;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.SvgIcon;
import java.time.Instant;

import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.DivUtils;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.component.variable.view.plugin.VariablePlugin;
import org.pacos.core.system.event.OpenSystemInfoEvent;
import org.pacos.core.system.event.OpenVariablePluginEvent;
import org.pacos.core.system.event.ShowLogoutWindowEvent;
import org.pacos.core.system.proxy.AppProxy;
import org.pacos.theme.PacosButtonVariant;
import org.pacos.theme.PacosColor;
import org.pacos.theme.PacosIconVariant;
import org.pacos.theme.PacosStyle;
import org.pacos.theme.PacosSvgIcon;

/** Builds the desktop toolbar with application, session, user and system actions. */
public class MenuSystem extends Div {

    private final VariablePlugin variablePlugin;

    public MenuSystem(AppProxy appProxy) {
        setWidth("100%");
        setClassName(PacosStyle.MENU_SYSTEM.getStyle());

        ApplicationsModal modal = new ApplicationsModal(appProxy.getPluginState());
        final Button homeButton = new ButtonUtils("Applications", PacosSvgIcon.SEARCH.create())
                .withClickListener(e -> modal.open())
                .withThemes(PacosButtonVariant.MENU_BTN.getVariantName());
        UserSession userSession = UserSession.getCurrent();

        add(homeButton);

        final DivUtils clock = new DivUtils().withId("clock");
        String serverTime = Instant.now().toEpochMilli() + "";
        clock.getElement().setAttribute("time", serverTime);
        clock.setText("00:00");
        clock.getElement().setAttribute("title", "Server time");
        add(clock);

        UISystem uiSystem = userSession.getUISystem();
        SvgIcon powerOffBtn = PacosSvgIcon.POWER_OFF.create();
        if (appProxy.getRegistryProxy().isRestartRequired()) {
            powerOffBtn.getElement().getThemeList().add(PacosIconVariant.RED_CIRCLE.getVariantName());
        } else {
            UISystem.getCurrent().subscribe(ModuleEvent.RESTART_REQUIRED, e ->
                    getUI().ifPresent(ui -> ui.access(() -> powerOffBtn.getElement().getThemeList().add(PacosIconVariant.RED_CIRCLE.getVariantName()))));
        }

        ButtonUtils logoutButton = new ButtonUtils(powerOffBtn)
                .withThemes(PacosButtonVariant.MENU_BTN.getVariantName())
                .withTooltip("Logout")
                .withClickListener(e -> ShowLogoutWindowEvent.fireEvent(uiSystem));
        logoutButton.setId("logout-button");

        ButtonUtils userPanelButton = new ButtonUtils(PacosSvgIcon.USER.create())
                .withThemes(PacosButtonVariant.MENU_BTN.getVariantName())
                .withTooltip("User panel");
        UserPanelPopover userPanel = new UserPanelPopover(appProxy, uiSystem);
        userPanel.setTarget(userPanelButton);

        ButtonUtils buttonUtils = new ButtonUtils(PacosSvgIcon.VARIABLE.create())
                .withThemes(PacosButtonVariant.MENU_BTN.getVariantName())
                .withTooltip("User variables");

        variablePlugin = userSession.getUser().isGuestSession() ? null
                : new VariablePlugin(appProxy.getUserVariableCollectionProxy(),
                        appProxy.getUserVariableProxy(), appProxy.getUserProxyService());
        buttonUtils.addClickListener(e -> OpenVariablePluginEvent.fireEvent(uiSystem, variablePlugin, appProxy.getRegistryProxy()));

        ButtonUtils aboutButton = new ButtonUtils(PacosSvgIcon.INFO.create())
                .withThemes(PacosButtonVariant.MENU_BTN.getVariantName())
                .withClickListener(e -> OpenSystemInfoEvent.fireEvent(uiSystem));
        RegistryProxy registry = appProxy.getRegistryProxy();
        refreshAboutButton(aboutButton, registry);
        addAttachListener(event -> refreshAboutButton(aboutButton, registry));
        uiSystem.subscribeOnAttached(this, ModuleEvent.UPDATE_AVAILABLE, e ->
                getUI().ifPresent(ui -> ui.access(() -> refreshAboutButton(aboutButton, registry))));

        Div actions = new Div(new StatusBar(userSession), aboutButton, buttonUtils, userPanelButton, logoutButton);
        actions.addClassName(PacosStyle.MENU_ACTIONS.getStyle());
        add(actions, userPanel);
        if (variablePlugin != null) {
            add(variablePlugin);
        }
    }

    static void refreshAboutButton(Button button, RegistryProxy registry) {
        boolean systemUpdate = registry.isSystemToUpdate();
        boolean pluginUpdate = registry.readRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, Integer.class, 0) > 0;
        boolean available = systemUpdate || pluginUpdate;
        button.setIcon(available ? PacosSvgIcon.ARROW_CIRCLE_UP.create(PacosColor.WARNING) : PacosSvgIcon.INFO.create());
        String tooltip = updateTooltip(systemUpdate, pluginUpdate);
        button.setTooltipText(tooltip);
        button.getElement().setAttribute("aria-label", tooltip);
    }

    private static String updateTooltip(boolean systemUpdate, boolean pluginUpdate) {
        if (systemUpdate && pluginUpdate) {
            return "System and plugin updates available";
        }
        if (systemUpdate) {
            return "System update available";
        }
        return pluginUpdate ? "Plugin updates available" : "About PacOS";
    }

    @Override
    protected void onAttach(AttachEvent event) {
        super.onAttach(event);
        if (variablePlugin != null) {
            ComponentUtil.setData(event.getUI(), VariablePlugin.class, variablePlugin);
        }
    }

    @Override
    protected void onDetach(DetachEvent event) {
        UI ui = event.getUI();
        if (variablePlugin != null && ComponentUtil.getData(ui, VariablePlugin.class) == variablePlugin) {
            ComponentUtil.setData(ui, VariablePlugin.class, null);
        }
        super.onDetach(event);
    }
}
