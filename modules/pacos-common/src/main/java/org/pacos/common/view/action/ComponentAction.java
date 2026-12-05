package org.pacos.common.view.action;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import com.vaadin.flow.component.Component;

/** A component-local command. Enabled and visible policies are evaluated at invocation time. */
public record ComponentAction(String id, String label, String tooltip,
                              Supplier<? extends Component> icon,
                              BooleanSupplier visible, BooleanSupplier enabled, Runnable command) {

    public ComponentAction {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(visible, "visible");
        Objects.requireNonNull(enabled, "enabled");
        Objects.requireNonNull(command, "command");
        if (id.isBlank() || label.isBlank()) {
            throw new IllegalArgumentException("Action ID and label must not be blank");
        }
    }

    /** Creates an always visible and enabled action. */
    public ComponentAction(String id, String label, Runnable command) {
        this(id, label, label, null, () -> true, () -> true, command);
    }

    /** Invokes the command only when its current policies permit it. */
    public boolean invoke() {
        if (!visible.getAsBoolean() || !enabled.getAsBoolean()) {
            return false;
        }
        command.run();
        return true;
    }
}
