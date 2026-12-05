package org.pacos.core.component.settings.view;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;

import com.vaadin.flow.component.html.Paragraph;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.impl.ModalWindowConfig;

/** Presents a single decision for changes spanning multiple settings pages. */
final class SettingsCloseConfirmation {

    private final DesktopWindow owner;

    SettingsCloseConfirmation(DesktopWindow owner) {
        this.owner = owner;
    }

    CompletionStage<SettingsCloseDecision> request(boolean canSave) {
        var result = new CompletableFuture<SettingsCloseDecision>();
        var chosen = new AtomicBoolean();
        var config = new ModalWindowConfig();
        config.setTitle("Unsaved changes");
        config.setWarning(true);
        config.getWindowState().withWidth(480).withHeight(220).setCancellable(true);
        config.getContent().add(new Paragraph(
                "There are unsaved changes in multiple settings pages. Save all changes before closing?"));
        var discard = new ButtonUtils("Discard all").asNeutral();
        var save = new ButtonUtils("Save all and close").asPrimary();
        save.setEnabled(canSave);
        config.getWindowState().addFooterComponent(discard);
        config.getWindowState().addFooterComponent(save);
        var dialog = owner.addWindow(config);
        discard.addClickListener(event -> resolve(dialog, result, chosen, SettingsCloseDecision.DISCARD));
        save.addClickListener(event -> resolve(dialog, result, chosen, SettingsCloseDecision.SAVE));
        dialog.addOpenedChangeListener(event -> {
            if (!event.isOpened() && !chosen.get()) {
                result.complete(SettingsCloseDecision.CANCEL);
            }
        });
        dialog.addDetachListener(event -> {
            if (!chosen.get()) {
                result.complete(SettingsCloseDecision.CANCEL);
            }
        });
        return result;
    }

    private void resolve(DesktopWindow dialog, CompletableFuture<SettingsCloseDecision> result,
            AtomicBoolean chosen, SettingsCloseDecision decision) {
        if (!result.isDone() && chosen.compareAndSet(false, true)) {
            try {
                dialog.shutDown();
                result.complete(decision);
            } catch (RuntimeException error) {
                result.completeExceptionally(error);
            }
        }
    }
}
