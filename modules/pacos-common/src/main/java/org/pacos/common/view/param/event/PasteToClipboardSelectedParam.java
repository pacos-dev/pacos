package org.pacos.common.view.param.event;

import java.util.Set;

import org.pacos.common.view.clipboard.ClipboardActions;
import org.pacos.common.view.param.Param;
import org.pacos.common.view.param.ParamParser;

public final class PasteToClipboardSelectedParam {

    private PasteToClipboardSelectedParam() {
    }

    public static void fireEvent(Set<Param> selected) {
        if (selected.isEmpty()) {
            return;
        }
        String value = ParamParser.mapToString(selected.stream().toList());
        ClipboardActions.copy(value, "Copied " + selected.size() + " variables to Clipboard");
    }
}
