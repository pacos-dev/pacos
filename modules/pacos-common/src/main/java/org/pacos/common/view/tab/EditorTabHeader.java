package org.pacos.common.view.tab;

import java.util.Objects;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.tabs.Tab;
import org.pacos.base.component.tab.document.DocumentState;
import org.pacos.base.component.tab.document.EditorDocument;
import org.pacos.theme.PacosSvgIcon;

/** Presentation of a document; never acts as the source of document state. */
final class EditorTabHeader extends Tab {

    private final Span title = new Span();
    private Component titleContent;
    private final Button close = new Button(PacosSvgIcon.CLOSE.create());

    EditorTabHeader(Component decoration, Runnable onClose) {
        addClassName("pacos-editor-tab");
        title.addClassName("pacos-tab-label");
        close.addClassName("pacos-editor-tab-close");
        close.addThemeNames("icon", "tertiary", "tab-close");
        close.setAriaLabel("Close tab");
        close.setTooltipText("Close tab");
        close.getElement().addEventListener("click", event -> {}).stopPropagation();
        close.addClickListener(event -> onClose.run());
        if (decoration != null) {
            add(decoration);
        }
        add(title, close);
    }

    void refresh(EditorDocument<?> document, boolean busy) {
        var state = document.state();
        refreshTitle(document);
        setClassName("pacos-editor-tab-dirty", state.dirty());
        setClassName("pacos-editor-tab-conflict", state.conflict());
        setClassName("pacos-editor-tab-recoverable", state.recoverable());
        String accessibleTitle = document.displayName() + statusSuffix(state);
        setTooltipText(accessibleTitle);
        getElement().setAttribute("aria-label", accessibleTitle);
        close.setVisible(document.canClose());
        close.setEnabled(!busy && document.canClose());
    }

    private static String statusSuffix(DocumentState state) {
        if (state.conflict()) {
            return " — Conflict";
        }
        if (state.recoverable()) {
            return " — Recovery required";
        }
        return state.dirty() ? " — Unsaved changes" : "";
    }

    private void refreshTitle(EditorDocument<?> document) {
        Component next = Objects.requireNonNull(document.title(), "document title");
        if (next != titleContent) {
            title.removeAll();
            title.add(next);
            titleContent = next;
        }
    }
}
