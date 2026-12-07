package org.pacos.base.component.workbench;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

import com.vaadin.flow.component.Component;

/**
 * Presentation and content factory for a plugin-defined dockable view.
 * A workspace factory is evaluated lazily once per workbench instance. Contextual factories
 * are evaluated when a view is first needed for a context. The plugin owns per-document
 * caching and domain cleanup. Factories run under the owning UI lock and must not mutate
 * the workbench recursively or return components owned by unrelated parents.
 *
 * @param id stable identifier matching a view definition
 * @param label nonblank user-visible label
 * @param icon factory for a fresh rail icon component
 * @param content factory for non-null view content
 * @param contextDependent whether the view is rebound when the context changes
 * @param <C> plugin-owned context type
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

    /**
     * Registers a context-independent component factory.
     *
     * @param id registered view identifier
     * @param label display label
     * @param icon fresh icon factory
     * @param content lazy content factory
     * @param <C> plugin context type, ignored by the content factory
     * @return workspace view registration
     */
    public static <C> WorkbenchView<C> workspace(String id, String label,
            Supplier<? extends Component> icon, Supplier<? extends Component> content) {
        Objects.requireNonNull(content, "content");
        return new WorkbenchView<>(id, label, icon, ignored -> content.get(), false);
    }

    /**
     * Registers a context-dependent factory; a null context denotes no selected document.
     *
     * @param id registered view identifier
     * @param label display label
     * @param icon fresh icon factory
     * @param content factory accepting the current or null context
     * @param <C> plugin context type
     * @return contextual view registration
     */
    public static <C> WorkbenchView<C> contextual(String id, String label,
            Supplier<? extends Component> icon, Function<? super C, ? extends Component> content) {
        return new WorkbenchView<>(id, label, icon, content, true);
    }
}
