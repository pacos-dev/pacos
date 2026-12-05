package org.pacos.core.system.window;

import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.AnchorTarget;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import java.time.LocalDateTime;

import org.pacos.base.utils.TimeToStringUtils;
import org.pacos.base.component.setting.SettingTabId;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.core.component.security.SystemPermissions;
import org.pacos.core.component.settings.view.config.SettingsConfig;
import org.pacos.base.window.DesktopWindow;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.system.window.config.SystemInfoConfig;
import org.pacos.theme.PacosBrand;
import org.pacos.theme.PacosSvgIcon;
import org.springframework.context.annotation.Scope;

/** Displays the installed version, system timestamps and available updates. */
@Scope("prototype")
public class SystemInfoConfigPanel extends DesktopWindow {

    private static final String INFO_SECTION = "info-section";

    private static final String START_TIME = TimeToStringUtils.format(LocalDateTime.now());

    public SystemInfoConfigPanel(SystemInfoConfig moduleConfig, RegistryProxy registryProxy) {
        super(moduleConfig);
        removeThemeName("app-dialog");
        getHeader().removeAll();
        setDraggable(false);
        setResizable(false);
        setModality(ModalityMode.STRICT);
        allowCloseOnEsc();
        allowCloseOnOutsideClick();
        setWidth(370, Unit.PIXELS);
        setMaxWidth("calc(100vw - 24px)");
        setHeight("auto");

        VerticalLayout panel = new VerticalLayout();
        panel.addClassName("pacos-system-info");
        panel.setWidthFull();
        panel.setPadding(false);
        panel.setSpacing(false);

        Anchor brandLink = new Anchor("https://pacos.dev", new PacosBrand(48));
        brandLink.addClassName("pacos-brand-link");
        brandLink.setTarget(AnchorTarget.BLANK);

        Span versionLabel = new Span("Version");
        versionLabel.addClassName("info-label");
        Span version = new Span(registryProxy.readRegistry(RegistryName.SYSTEM_VERSION).orElse("1.0"));
        version.addClassName("info-version-value");
        Div versionBlock = new Div(versionLabel, version);
        versionBlock.addClassName("info-version");

        HorizontalLayout header = new HorizontalLayout(brandLink, versionBlock);
        header.addClassName("info-header");
        header.setWidthFull();
        header.setPadding(false);
        header.setSpacing(false);
        panel.add(header);

        Div information = new Div();
        information.addClassNames(INFO_SECTION, "info-details", "info-timestamps");
        information.add(label("Started at"), value(START_TIME),
                label("Last updated"), value(registryProxy.readTime(RegistryName.LAST_UPDATE_TIME, "—")));
        panel.add(information);

        boolean systemUpdate = registryProxy.isSystemToUpdate();
        int pluginUpdates = registryProxy.readRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, Integer.class, 0);
        Div updates = new Div();
        updates.addClassNames(INFO_SECTION, "info-updates");
        UserSession session = UserSession.getCurrent();
        boolean settingsAllowed = new SettingsConfig().isAllowedForCurrentSession(session);
        updates.add(updateRow("System", PacosSvgIcon.SETTINGS, systemUpdate,
                        systemUpdate ? "Version " + registryProxy.readRegistryOrDefault(
                                RegistryName.AVAILABLE_SYSTEM_VERSION, "—") + " available" : "Up to date",
                        settingsAllowed && session.hasPermission(SystemPermissions.SYSTEM_RESTART)),
                updateRow("Plugins", PacosSvgIcon.PUZZLE, pluginUpdates > 0,
                        pluginUpdates > 0 ? pluginUpdates + " updates available" : "Up to date",
                        settingsAllowed && session.hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE)));
        panel.add(updates);

        Anchor website = externalLink("https://pacos.dev", "pacos.dev");
        website.addClassName("info-website");
        Anchor releaseNotes = externalLink("https://pacos.dev/whats-new", "Release notes");
        releaseNotes.addClassName("info-release-link");
        releaseNotes.removeAll();
        releaseNotes.add(PacosSvgIcon.FILE_TEXT.create(), new Span("Release notes"),
                new Span("↗"));
        HorizontalLayout footer = new HorizontalLayout(website, releaseNotes);
        footer.addClassNames(INFO_SECTION, "info-footer");
        footer.setWidthFull();
        footer.setPadding(false);
        footer.setSpacing(false);
        panel.add(footer);

        add(panel);
    }

    private Span label(String text) {
        Span label = new Span(text);
        label.addClassName("info-label");
        return label;
    }

    private Anchor externalLink(String url, String text) {
        Anchor link = new Anchor(url, text);
        link.setTarget(AnchorTarget.BLANK);
        link.getElement().setAttribute("rel", "noopener noreferrer");
        return link;
    }

    private Div iconLabel(String text, PacosSvgIcon icon) {
        Div label = new Div(icon.create(), new Span(text));
        label.addClassName("info-icon-label");
        return label;
    }

    private Span value(String text) {
        Span value = new Span(text);
        value.addClassName("info-value");
        return value;
    }

    private Div updateRow(String title, PacosSvgIcon icon, boolean available, String text, boolean allowed) {
        Div row = new Div();
        row.addClassName("info-update-row");
        Span status = value(available ? text : "✓ " + text);
        status.addClassName(available ? "update-available" : "update-current");
        Div summary = new Div(iconLabel(title, icon), status);
        summary.addClassName("info-update-summary");
        row.add(summary);
        if (available) {
            row.addClassName("info-update-pending");
            if (allowed) {
                ButtonUtils action = new ButtonUtils("Manage updates", PacosSvgIcon.ARROW_CIRCLE_UP.create())
                        .asNeutral()
                        .withClickListener(event -> uiSystem.openSettings(
                                SettingTabId.SYSTEM_UPDATE.getId(), this));
                action.addClassName("info-update-action");
                row.add(action);
            }
        }
        return row;
    }

}
