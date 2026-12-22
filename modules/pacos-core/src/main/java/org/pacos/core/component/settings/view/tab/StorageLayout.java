package org.pacos.core.component.settings.view.tab;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.progressbar.ProgressBar;

import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.utils.component.InfoBox;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.system.service.StorageCleanupService;
import org.pacos.core.system.service.StorageInfoService;

public class StorageLayout extends SettingPageLayout {
    private static final String INFO = "Monitor available disk space and manage system and plugin libraries. "
            + "Reclaim storage by removing obsolete artifacts or unrecognized files after confirmation.";

    private final Div volumes = new Div();
    private final transient StorageInfoService storageInfo;

    public StorageLayout(StorageCleanupService cleanup, StorageInfoService info) {
        this.storageInfo = info;
        setPadding(false);
        addClassName("storage-page");
        setWidthFull();
        getStyle().set("overflow", "auto");
        volumes.setWidthFull();
        volumes.addClassName("storage-volumes");
        add(new InfoBox(INFO), new H3("Storage volumes"), volumes, new StorageCleanupLayout(cleanup, this::refreshVolumes));
        addAttachListener(event -> {
            event.getUI().getPage().addStyleSheet("/css/element/storage.css?v=3");
            refreshVolumes();
        });
    }

    void refreshVolumes() {
        UI ui = getUI().orElse(null);
        if (ui == null) {
            return;
        }
        volumes.removeAll();
        volumes.add(new Span("Reading storage capacity…"));
        storageInfo.inspect().whenComplete((result, failure) -> ui.accessLater(() -> {
            if (getUI().orElse(null) != ui) {
                return;
            }
            volumes.removeAll();
            if (failure != null) {
                volumes.add(new Span("Storage capacity unavailable"));
                return;
            }
            result.forEach(volume -> volumes.add(volumeCard(volume)));
        }, () -> {}).run());
    }

    private Div volumeCard(StorageInfoService.Volume volume) {
        var card = new Div();
        card.addClassName("storage-volume");
        var title = new Span(volume.name() + "  " + volume.type());
        title.addClassName("storage-volume-title");
        card.add(title);
        if (volume.total() > 0) {
            var capacity = new Div(new Span(StorageCleanupLayout.format(volume.available()) + " available"));
            capacity.addClassName("storage-capacity");
            var bar = new ProgressBar();
            double used = Math.clamp(1.0 - (double) volume.available() / volume.total(), 0, 1);
            bar.setValue(used);
            bar.addThemeName("brand-progress");
            bar.getStyle().set("--pacos-progress-accent", used >= .9 ? "var(--pacos-color-error)" : "var(--aura-accent-color)");
            bar.getStyle().set("--pacos-progress-track", "var(--pacos-border-color)");
            bar.setWidthFull();
            card.add(capacity, bar, new Div(new Span(StorageCleanupLayout.format(volume.total()) + " capacity")));
        }
        for (String path : volume.paths()) {
            var label = new Div(new Span(path));
            label.addClassName("storage-path");
            card.add(label);
        }
        return card;
    }

    @Override
    public void onShortCutDetected(ShortcutType shortcutType) {
        // This settings page does not define keyboard shortcuts.
    }
}
