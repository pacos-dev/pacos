package org.pacos.common.view.tab;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Paragraph;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import org.pacos.base.component.tab.document.CloseDecision;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.impl.ModalWindowConfig;

/** Opens a managed child confirmation and completes every dismissal path. */
public final class EditorCloseConfirmation<K>
        implements Function<List<EditorDocument<K>>, CompletionStage<CloseDecision>> {

    private final DesktopWindow owner;

    public EditorCloseConfirmation(DesktopWindow owner) {
        this.owner = Objects.requireNonNull(owner, "owner");
    }

    @Override
    public CompletionStage<CloseDecision> apply(List<EditorDocument<K>> documents) {
        if (documents.isEmpty()) {
            return CompletableFuture.completedFuture(CloseDecision.DISCARD);
        }
        CompletableFuture<CloseDecision> decision = new CompletableFuture<>();
        ModalWindowConfig config = new ModalWindowConfig();
        config.setTitle("Unsaved changes");
        config.setWarning(true);
        config.getWindowState().withWidth(480).withHeight(220).setCancellable(true);
        config.getContent().add(new Paragraph(documents.size() == 1
                ? "Save changes to " + documents.getFirst().displayName() + " before closing?"
                : "Save changes to " + documents.size() + " documents before closing?"));
        config.getContent().setPadding(false);
        Button discard = new ButtonUtils("Discard").asNeutral();
        Button save = new ButtonUtils("Save and close").asPrimary();
        save.setEnabled(documents.stream().allMatch(EditorDocument::canSave));
        config.getWindowState().addFooterComponent(discard);
        config.getWindowState().addFooterComponent(save);
        DesktopWindow dialog = owner.addWindow(config);
        AtomicBoolean chosen = new AtomicBoolean();
        discard.addClickListener(event -> resolve(dialog, decision, chosen, CloseDecision.DISCARD));
        save.addClickListener(event -> resolve(dialog, decision, chosen, CloseDecision.SAVE));
        dialog.addOpenedChangeListener(event -> {
            if (!event.isOpened() && !chosen.get()) {
                decision.complete(CloseDecision.CANCEL);
            }
        });
        dialog.addDetachListener(event -> {
            if (!chosen.get()) {
                decision.complete(CloseDecision.CANCEL);
            }
        });
        return decision;
    }

    private void resolve(DesktopWindow dialog, CompletableFuture<CloseDecision> decision,
            AtomicBoolean chosen, CloseDecision choice) {
        if (!decision.isDone() && chosen.compareAndSet(false, true)) {
            try {
                dialog.shutDown();
                decision.complete(choice);
            } catch (RuntimeException exception) {
                decision.completeExceptionally(exception);
            }
        }
    }
}
