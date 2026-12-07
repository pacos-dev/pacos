package org.pacos.base.component.workbench;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

import com.vaadin.flow.component.Component;

/**
 * Presentation and content factory for a plugin-defined dockable view.
 * Workspace factories are evaluated once. Context factories are evaluated on activation
 * and on context changes; the plugin owns any per-document caching and domain cleanup.
 */
public record WorkbenchView<C>(String id, String label, Supplier<? extends Component> icon,
                               Function<? super C, ? extends Component> content,
                               boolean contextDependent) {

    public WorkbenchView {
        id = WorkbenchKey.requireIdentifier(id, "view id");
        label = Objects.requireNonNull(label, "label");
        if (label.isBlank()) {
            throw new IllegalArgumentException("View label must not be blank");
        }
        Objects.requireNonNull(icon, "icon");
        Objects.requireNonNull(content, "content");
    }

    /** Registers a context-independent component factory. */
    public static <C> WorkbenchView<C> workspace(String id, String label,
            Supplier<? extends Component> icon, Supplier<? extends Component> content) {
        Objects.requireNonNull(content, "content");
        return new WorkbenchView<>(id, label, icon, ignored -> content.get(), false);
    }

    /** Registers a context-dependent factory; a null context denotes no selected document. */
    public static <C> WorkbenchView<C> contextual(String id, String label,
            Supplier<? extends Component> icon, Function<? super C, ? extends Component> content) {
        return new WorkbenchView<>(id, label, icon, content, true);
    }
}
