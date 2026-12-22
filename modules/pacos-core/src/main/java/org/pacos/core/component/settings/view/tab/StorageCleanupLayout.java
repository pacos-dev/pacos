package org.pacos.core.component.settings.view.tab;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import org.pacos.base.event.UISystem;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.VerticalLayoutUtils;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.core.component.security.SystemPermissions;
import org.pacos.core.system.service.StorageCleanupService;

/** Displays reclaimable library space and exposes explicit cleanup. */
public class StorageCleanupLayout extends VerticalLayout {

    private final transient StorageCleanupService service;
    private transient StorageCleanupService.Inventory inventory;
    private final Span status = new Span("Scan to calculate reclaimable disk space");
    private final ButtonUtils scan = new ButtonUtils("Refresh").asNeutral();
    private final ButtonUtils clean = new ButtonUtils("Clean").asNeutral()
            .withEnabledForPermission(SystemPermissions.SYSTEM_AUTO_UPDATE);

    public StorageCleanupLayout(StorageCleanupService service) {
        this.service = service;
        setPadding(false);
        clean.setVisible(false);
        scan.addClickListener(event -> refreshInventory());
        clean.addClickListener(event -> confirmCleanup());
        add(new H4("Storage cleanup"), status, new HorizontalLayout(scan, clean));
        addAttachListener(event -> refreshInventory());
    }

    void refreshInventory() {
        run(service.inspect(), inventory -> {
            this.inventory = inventory;
            status.setText("Library: " + format(inventory.totalBytes()) + " · " + inventory.count() + " obsolete artifacts · " + format(inventory.bytes()) + " reclaimable"
                    + " · " + inventory.unknownCount() + " unrecognized files (" + format(inventory.unknownBytes()) + ")");
            clean.setVisible(inventory.count() > 0);
        });
    }

    void confirmCleanup() {
        if (!clean.isEnabled() || !clean.isVisible()) {
            return;
        }
        var approved = inventory;
        var config = new ConfirmationWindowConfig(() -> {
            run(service.clean(approved), bytes -> {
                NotificationUtils.success("Reclaimed " + format(bytes));
                refreshInventory();
            });
            return true;
        });
        config.setWarning(true);
        config.getWindowState().withWarningMode(true);
        config.getWindowState().modal();
        config.getWindowState().withWidth(400).withHeight(210);
        config.getWindowState().withConfirmationBtnLabel("Clean");
        config.setContent(VerticalLayoutUtils.defaults(new Div("Remove obsolete library artifacts? Active installations will be preserved.")));
        UISystem.getCurrent().getWindowManager().showModalWindow(config);
    }

    private <T> void run(CompletableFuture<T> operation, Consumer<T> success) {
        UI ui = getUI().orElse(null);
        if (ui == null) {
            return;
        }
        scan.setEnabled(false);
        clean.setVisible(false);
        status.setText("Processing library artifacts…");
        operation.whenComplete((result, failure) -> ui.accessLater(() -> {
            if (getUI().orElse(null) != ui) {
                return;
            }
            scan.setEnabled(true);
            if (failure != null) {
                status.setText("Storage cleanup unavailable. Refresh to retry.");
                return;
            }
            success.accept(result);
        }, () -> {}).run());
    }

    private static String format(long bytes) {
        return String.format(Locale.ROOT, "%.2f MiB", bytes / 1048576.0);
    }
}
