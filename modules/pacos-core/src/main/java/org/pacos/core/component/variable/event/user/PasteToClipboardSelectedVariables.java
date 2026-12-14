package org.pacos.core.component.variable.event.user;

import java.util.Set;

import org.pacos.common.view.clipboard.ClipboardActions;
import org.pacos.common.view.param.ParamParser;
import org.pacos.core.component.variable.dto.UserVariableDTO;

public final class PasteToClipboardSelectedVariables {
    private PasteToClipboardSelectedVariables() {
    }

    public static void fireEvent(Set<UserVariableDTO> selected) {
        if (selected.isEmpty()) {
            return;
        }
        String value = ParamParser.mapToString(selected.stream().map(UserVariableDTO::toParam).toList());
        ClipboardActions.copy(value, "Copied " + selected.size() + " variables to Clipboard");
    }
}
