package org.pacos.core.system.window;

import java.time.LocalDateTime;

import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.AnchorTarget;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import org.pacos.base.event.ModuleEvent;
import org.pacos.base.event.UISystem;
import org.pacos.base.utils.TimeToStringUtils;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;
import org.pacos.core.system.window.config.ReleaseNoteConfig;
import org.pacos.core.system.window.config.SystemInfoConfig;
import org.pacos.theme.PacosBrand;
import org.pacos.theme.PacosSvgIcon;
import org.springframework.context.annotation.Scope;

/** Displays the installed version, system timestamps and available updates. */
@Scope("prototype")
public class SystemInfoConfigPanel extends DesktopWindow {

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
        setWidth(420, Unit.PIXELS);
        setMaxWidth("calc(100vw - 24px)");
        setHeight("auto");
        getContent().setHeightUndefined();

        VerticalLayout panel = new VerticalLayout();
        panel.addClassName("pacos-system-info");
        panel.setWidthFull();
        panel.setPadding(false);
        panel.setSpacing(false);

        Anchor brandLink = new Anchor("https://pacos.dev", new PacosBrand(56));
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
        information.addClassNames("info-section", "info-details");
        information.add(label("Started at"), value(START_TIME),
                label("Last updated"), value(registryProxy.readTime(RegistryName.LAST_UPDATE_TIME, "—")));
        panel.add(information);

        boolean systemUpdate = registryProxy.isSystemToUpdate();
        int pluginUpdates = registryProxy.readRegistry(RegistryName.AVAILABLE_PLUGINS_COUNT_TO_UPDATE, Integer.class, 0);
        Div updates = new Div();
        updates.addClassNames("info-section", "info-details");
        updates.add(label("System"), updateStatus(systemUpdate,
                        systemUpdate ? registryProxy.readRegistryOrDefault(RegistryName.AVAILABLE_SYSTEM_VERSION, "Update available")
                                : "Up to date"),
                label("Plugins"), updateStatus(pluginUpdates > 0,
                        pluginUpdates > 0 ? pluginUpdates + " available" : "Up to date"));
        panel.add(updates);

        ButtonUtils releaseNotes = new ButtonUtils("View release notes").asNeutral()
                .withClickListener(e -> openReleaseNotWindow(uiSystem));
        releaseNotes.setIcon(PacosSvgIcon.FILE_TEXT.create());
        HorizontalLayout footer = new HorizontalLayout(new Span("Release notes"), releaseNotes);
        footer.addClassNames("info-section", "info-footer");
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

    private Span value(String text) {
        Span value = new Span(text);
        value.addClassName("info-value");
        return value;
    }

    private Span updateStatus(boolean available, String text) {
        Span status = value(text);
        status.addClassName(available ? "update-available" : "update-current");
        return status;
    }

    void openReleaseNotWindow(UISystem uiSystem) {
        uiSystem.notify(ModuleEvent.MODULE_SHUTDOWN, this);
        uiSystem.getWindowManager().showWindow(ReleaseNoteConfig.class);
    }
}
