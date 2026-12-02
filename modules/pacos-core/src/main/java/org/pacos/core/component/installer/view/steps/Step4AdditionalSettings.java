package org.pacos.core.component.installer.view.steps;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.server.VaadinSession;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.core.component.installer.settings.AdditionalSettings;
import org.pacos.core.component.installer.view.InstallerView;
import org.pacos.core.component.installer.view.steps.helper.BoxContent;

/** Collects optional access, logging and automatic-update settings before installation. */
@SuppressWarnings("squid:S110")
public class Step4AdditionalSettings extends Box {


    private final Binder<AdditionalSettings> binder;

    public Step4AdditionalSettings(InstallerView installerView) {
        super(installerView, "Additional settings");
        setProgressBarValue(1.0);
        AdditionalSettings settings = installerView.getSettings().getAdditionalSettings();
        BoxContent content = new BoxContent();
        add(content);

        this.binder = new Binder<>();
        binder.setBean(settings);


        VerticalLayout vl = new VerticalLayout();
        vl.setPadding(false);
        vl.setWidthFull();
        vl.addClassName("installer-settings");
        content.add(vl);

        if (installerView.getSettings().getInstallationMode().isMulti()) {
            addSection(vl, "User access");
            Checkbox registration = new Checkbox();
            registration.setLabel("Enable user registration");
            vl.add(registration);

            Checkbox guestAccount = new Checkbox();
            guestAccount.setLabel("Enable guest access");
            vl.add(guestAccount);

            binder.forField(registration)
                    .bind(AdditionalSettings::isRegistrationEnabled, AdditionalSettings::setRegistrationEnabled);
            binder.forField(guestAccount)
                    .bind(AdditionalSettings::isGuestAccountEnabled, AdditionalSettings::setGuestAccountEnabled);
        }
        addSection(vl, "Diagnostics");
        Checkbox permission = new Checkbox();
        permission.setLabel("Automatically send application error reports");
        vl.add(permission);

        binder.forField(permission)
                .bind(AdditionalSettings::isSendingErrorLogAllowed, AdditionalSettings::setSendingErrorLogAllowed);

        addSection(vl, "Updates");
        Checkbox autoUpdate = new Checkbox();
        autoUpdate.setLabel("Enable automatic updates");
        vl.add(autoUpdate);
        Span description = new Span(
                "Automatically update the system and extensions. The system may restart after updates.");
        description.addClassName("setting-description");
        vl.add(description);

        binder.forField(autoUpdate)
                .bind(AdditionalSettings::isAutoUpdateEnabled, AdditionalSettings::setAutoUpdateEnabled);


        addBackBtn();
        addNextBtn("Finish configuration");
    }

    @Override
    protected void nextBtnEvent() {
        binder.writeBeanIfValid(installerView.getSettings().getAdditionalSettings());
        try {
            installerView.getInstallerService().configure(installerView.getSettings(), progress -> { });
            VaadinSession.getCurrent().setAttribute(UserSession.class, null);
            VaadinSession.getCurrent().close();
            UI.getCurrent().navigate("");
        } catch (Exception e) {
            NotificationUtils.error(e.getMessage());
            throw new IllegalStateException("Unable to complete PacOS installation", e);
        }
    }

    @Override
    protected void backBtnEvent() {
        binder.writeBeanIfValid(installerView.getSettings().getAdditionalSettings());
        if (installerView.getSettings().getInstallationMode().isSingle()) {
            installerView.setView(new Step2ChooseInstallationMode(installerView));
        } else {
            installerView.setView(new Step3SetAdminPassword(installerView));
        }
    }

    private void addSection(VerticalLayout layout, String title) {
        Span heading = new Span(title);
        heading.addClassName("setting-section");
        layout.add(heading);
    }

}
