package org.pacos.core.component.settings.view.tab;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.pacos.base.event.UISystem;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.VerticalLayoutUtils;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.core.component.security.SystemPermissions;
import org.pacos.core.system.service.StorageCleanupService;

/** Displays reclaimable library space and exposes explicit cleanup. */
public class StorageCleanupLayout extends VerticalLayout {

    private static final String CLEAN_LABEL = "Clean";
    private static final String FILES_SIZE_SEPARATOR = " files · ";

    private final transient StorageCleanupService service;
    private transient StorageCleanupService.Inventory inventory;
    private final Span status = new Span("Scan to calculate reclaimable disk space");
    private final ButtonUtils scan = new ButtonUtils("Refresh").asNeutral();
    private final ButtonUtils clean = new ButtonUtils(CLEAN_LABEL).asNeutral()
            .withEnabledForPermission(SystemPermissions.SYSTEM_AUTO_UPDATE);

    private final Div composition = new Div();
    private final ButtonUtils showFiles = new ButtonUtils("Show files").asNeutral();
    private final ButtonUtils preview = new ButtonUtils("Show files").asNeutral();
    private final ButtonUtils cleanUnknown = new ButtonUtils(CLEAN_LABEL).asNeutral();

    public StorageCleanupLayout(StorageCleanupService service) {
        this(service, () -> {});
    }

    public StorageCleanupLayout(StorageCleanupService service, Runnable refreshVolumes) {
        this.service = service;
        setPadding(false);
        addClassName("storage-library");
        clean.setEnabled(false);
        scan.addClickListener(event -> {
            refreshVolumes.run();
            refreshInventory();
        });
        clean.addClickListener(event -> confirmCleanup());
        showFiles.setEnabled(false);
        preview.setEnabled(false);
        showFiles.addClickListener(event -> showFiles(false));
        preview.addClickListener(event -> showFiles(true));
        composition.setWidthFull();
        scan.setText("");
        scan.setIcon(com.vaadin.flow.component.icon.VaadinIcon.REFRESH.create());
        scan.getElement().setAttribute("aria-label", "Refresh storage");
        scan.setTooltipText("Refresh storage");
        scan.addClassName("storage-link");
        showFiles.setWidth("100px");
        preview.setWidth("100px");
        clean.setWidth("75px");
        cleanUnknown.setWidth("75px");
        cleanUnknown.setEnabled(false);
        cleanUnknown.addClickListener(event -> confirmUnknownCleanup());
        var heading = new HorizontalLayout(new H3("Library management"), scan);
        heading.setWidthFull();
        heading.setJustifyContentMode(com.vaadin.flow.component.orderedlayout.FlexComponent.JustifyContentMode.BETWEEN);
        add(heading, composition, status);
        addAttachListener(event -> refreshInventory());
    }

    void refreshInventory() {
        run(service.inspect(), inspected -> {
            this.inventory = inspected;
            status.setText("Library: " + format(inspected.totalBytes()) + " · " + inspected.count() + " obsolete artifacts · " + format(inspected.bytes()) + " reclaimable"
                    + " · " + inspected.unknownCount() + " unrecognized files (" + format(inspected.unknownBytes()) + ")");
            clean.setEnabled(inspected.count() > 0 && org.pacos.base.session.UserSession.getCurrent() != null
                    && org.pacos.base.session.UserSession.getCurrent().hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE));
            showFiles.setEnabled(inspected.unknownCount() > 0);
            preview.setEnabled(inspected.count() > 0);
            cleanUnknown.setEnabled(inspected.unknownCount() > 0
                    && org.pacos.base.session.UserSession.getCurrent() != null
                    && org.pacos.base.session.UserSession.getCurrent().isAdminSession()
                    && org.pacos.base.session.UserSession.getCurrent().hasPermission(SystemPermissions.SYSTEM_AUTO_UPDATE));
            renderComposition(inspected);
            status.setVisible(false);
        });
    }

    private void renderComposition(StorageCleanupService.Inventory data) {
        composition.removeAll();
        var bar = new Div();
        bar.addClassName("storage-composition");
        long protectedBytes = Math.max(0, data.totalBytes() - data.bytes() - data.unknownBytes());
        String[] labels = { "Protected", "Unrecognized", "Obsolete" };
        String[] colors = { "var(--aura-accent-color)", "var(--pacos-color-warning)", "var(--pacos-color-success)" };
        long[] sizes = { protectedBytes, data.unknownBytes(), data.bytes() };
        var legend = new VerticalLayout();
        legend.setPadding(false);
        legend.setSpacing(false);
        legend.addClassName("storage-legend");
        for (int i = 0; i < sizes.length; i++) {
            var segment = new Div();
            segment.getStyle().set("background", colors[i]).set("width", (data.totalBytes() == 0 ? 0 : 100.0 * sizes[i] / data.totalBytes()) + "%");
            bar.add(segment);
            var label = new Span(labels[i]);
            label.getStyle().set("border-left", "4px solid " + colors[i]).set("padding-left", "8px");
            var value = new Span(format(sizes[i]));
            var row = new HorizontalLayout(label, value);
            row.addClassName("storage-detail");
            row.setWidthFull();
            row.setAlignItems(com.vaadin.flow.component.orderedlayout.FlexComponent.Alignment.CENTER);
            row.expand(label);
            if (i == 1) {
                value.setText(data.unknownCount() + FILES_SIZE_SEPARATOR + format(sizes[i]));
                row.add(showFiles, cleanUnknown);
            } else if (i == 2) {
                value.setText(data.count() + FILES_SIZE_SEPARATOR + format(sizes[i]));
                row.add(preview, clean);
            }
            legend.add(row);
        }
        var total = new Div(new Span(format(data.totalBytes())), new Span("Total library size"));
        total.addClassName("storage-total");
        composition.add(total, bar, legend);
    }

    void showFiles(boolean obsolete) {
        UI ui = getUI().orElse(null);
        if (ui == null) {
            return;
        }
        service.files(obsolete).whenComplete((files, failure) -> ui.accessLater(() -> {
            if (getUI().orElse(null) != ui) {
                return;
            }
            if (failure != null) {
                NotificationUtils.error("Unable to read library files");
                return;
            }
            var config = new ModalWindowConfig();
            config.setTitle(obsolete ? "Obsolete artifacts" : "Unrecognized files");
            config.setIcon(org.pacos.base.component.icon.PacosIcon.SYSTEM_INFO.getUrl());
            config.getWindowState().withWidth(850).withHeight(480).modal();
            config.getWindowState().setCancellable(false);
            config.getWindowState().withConfirmationBtnLabel("Close");
            config.getContent().setSizeFull();
            config.getContent().addClassName("storage-file-modal");
            var grid = new Grid<StorageCleanupService.LibraryFile>();
            grid.addColumn(StorageCleanupService.LibraryFile::path).setHeader("Relative path").setSortable(true).setFlexGrow(1);
            grid.addColumn(file -> format(file.bytes())).setHeader("Size").setComparator(StorageCleanupService.LibraryFile::bytes).setWidth("130px").setFlexGrow(0);
            grid.addThemeName("compact");
            grid.setItems(files);
            var search = new TextField();
            search.setPlaceholder("Search files");
            search.setWidthFull();
            search.setValueChangeMode(com.vaadin.flow.data.value.ValueChangeMode.EAGER);
            search.addValueChangeListener(event -> grid.setItems(files.stream().filter(file -> file.path().toLowerCase(Locale.ROOT)
                    .contains(event.getValue().toLowerCase(Locale.ROOT))).toList()));
            grid.setSizeFull();
            grid.getStyle().set("min-height", "0");
            config.getContent().add(search, grid, new Span(files.size() + FILES_SIZE_SEPARATOR + format(files.stream().mapToLong(StorageCleanupService.LibraryFile::bytes).sum())));
            config.getContent().expand(grid);
            UISystem.getCurrent().getWindowManager().showModalWindow(config);
        }, () -> {}).run());
    }

    void confirmUnknownCleanup() {
        if (!cleanUnknown.isEnabled() || inventory == null) {
            return;
        }
        var approved = inventory;
        var config = new ConfirmationWindowConfig(() -> {
            run(service.cleanUnknown(approved), bytes -> {
                NotificationUtils.success("Reclaimed " + format(bytes));
                refreshInventory();
            });
            return true;
        });
        config.setWarning(true);
        config.getWindowState().withWarningMode(true);
        config.getWindowState().modal();
        config.getWindowState().withWidth(450).withHeight(220);
        config.getWindowState().withConfirmationBtnLabel(CLEAN_LABEL);
        config.setContent(VerticalLayoutUtils.defaults(new Div("Permanently remove "
                + approved.unknownCount() + " unrecognized files (" + format(approved.unknownBytes())
                + ")? These files may be required by the system.")));
        UISystem.getCurrent().getWindowManager().showModalWindow(config);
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
        config.getWindowState().withConfirmationBtnLabel(CLEAN_LABEL);
        config.setContent(VerticalLayoutUtils.defaults(new Div(
                "Remove " + approved.count() + " obsolete library artifacts (" + format(approved.bytes()) + ")? Active installations will be preserved.")));
        UISystem.getCurrent().getWindowManager().showModalWindow(config);
    }

    private <T> void run(CompletableFuture<T> operation, Consumer<T> success) {
        UI ui = getUI().orElse(null);
        if (ui == null) {
            return;
        }
        scan.setEnabled(false);
        clean.setEnabled(false);
        cleanUnknown.setEnabled(false);
        status.setVisible(true);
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

    static String format(long bytes) {
        if (bytes == 0) {
            return "0.00 MiB";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1048576) {
            return String.format(Locale.ROOT, "%.2f KiB", bytes / 1024.0);
        }
        if (bytes >= 1073741824L) {
            return String.format(Locale.ROOT, "%.2f GiB", bytes / 1073741824.0);
        }
        return String.format(Locale.ROOT, "%.2f MiB", bytes / 1048576.0);
    }
}
