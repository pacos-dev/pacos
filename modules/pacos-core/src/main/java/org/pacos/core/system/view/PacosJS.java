package org.pacos.core.system.view;

import com.vaadin.flow.component.UI;
import org.pacos.common.view.clipboard.ClipboardActions;

import java.time.Instant;

public final class PacosJS {

    private PacosJS() {
    }

    static void initializeScripts() {
        enableDragAndDropForDockElem();
        runSystemClock();
    }

    public static void pasteToClipboard(String value) {
        ClipboardActions.copy(value, "Copied to clipboard");
    }

    private static void enableDragAndDropForDockElem() {
        UI.getCurrent().getPage().executeJs("window.dockDraggable()");
    }

    private static void runSystemClock() {
        UI.getCurrent().getPage().executeJs("window.systemClock($0)", Instant.now().toEpochMilli() + "");
    }
}
