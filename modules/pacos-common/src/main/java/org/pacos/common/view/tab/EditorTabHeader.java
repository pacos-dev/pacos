package org.pacos.common.view.tab;

import java.util.Objects;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.tabs.Tab;
import org.pacos.common.view.tab.document.EditorDocument;
import org.pacos.theme.PacosSvgIcon;

/** Presentation of a document; never acts as the source of document state. */
final class EditorTabHeader extends Tab {

    private final Span title = new Span();
    private Component titleContent;
    private final Span marker = new Span();
    private final Button close = new Button(PacosSvgIcon.CLOSE.create());

    EditorTabHeader(Component decoration, Runnable onClose) {
        addClassName("pacos-editor-tab");
        title.addClassName("pacos-tab-label");
        marker.addClassName("pacos-editor-tab-marker");
        close.addClassName("pacos-editor-tab-close");
        close.setAriaLabel("Close tab");
        close.setTooltipText("Close tab");
        close.getElement().addEventListener("click", event -> {}).stopPropagation();
        close.addClickListener(event -> onClose.run());
        if (decoration != null) {
            add(decoration);
        }
        add(title, marker, close);
    }

    void refresh(EditorDocument<?> document, boolean busy) {
        var state = document.state();
        refreshTitle(document);
        setTooltipText(document.displayName());
        getElement().setAttribute("aria-label", document.displayName());
        marker.setText(state.conflict() || state.recoverable() ? "!" : state.dirty() ? "*" : "");
        marker.setVisible(state.conflict() || state.recoverable() || state.dirty());
        marker.getElement().setAttribute("aria-label", state.conflict() ? "Conflict"
                : state.recoverable() ? "Recovery required" : "Unsaved changes");
        close.setVisible(document.canClose());
        close.setEnabled(!busy && document.canClose());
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
