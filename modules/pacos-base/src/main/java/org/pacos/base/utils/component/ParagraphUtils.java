package org.pacos.base.utils.component;

import com.vaadin.flow.component.html.Paragraph;

public class ParagraphUtils extends Paragraph {

    public ParagraphUtils(String text) {
        super(text);
    }

    public ParagraphUtils withStyle(String prop, String val) {
        getStyle().set(prop, val);
        return this;
    }

    public ParagraphUtils withMarginAuto() {
        this.getStyle().set("margin", "auto");
        return this;
    }
}
