package org.pacos.common.view.tab;

import java.util.function.BiConsumer;

import com.vaadin.flow.component.dnd.DragSource;
import com.vaadin.flow.component.dnd.DropEffect;
import com.vaadin.flow.component.dnd.DropTarget;
import com.vaadin.flow.component.dnd.EffectAllowed;
import com.vaadin.flow.dom.Element;

/** Moves only tab headers, leaving their live content attached to the sheet. */
final class EditorTabReordering {

    private EditorTabReordering() {
    }

    static void enable(EditorTabHeader header, BiConsumer<EditorTabHeader, EditorTabHeader> onMove) {
        DragSource<EditorTabHeader> source = DragSource.create(header);
        source.setDragData(header);
        source.setEffectAllowed(EffectAllowed.MOVE);
        DropTarget<EditorTabHeader> target = DropTarget.create(header);
        target.setDropEffect(DropEffect.MOVE);
        target.addDropListener(event -> event.getDragData().filter(EditorTabHeader.class::isInstance)
                .map(EditorTabHeader.class::cast).ifPresent(dragged -> onMove.accept(dragged, header)));
    }

    static boolean canMove(EditorTabHeader source, EditorTabHeader target) {
        if (source == null || target == null || source == target) {
            return false;
        }
        Element strip = source.getElement().getParent();
        return strip != null && strip.equals(target.getElement().getParent());
    }

    static boolean move(EditorTabHeader source, int from, int to) {
        Element header = source.getElement();
        Element parent = header.getParent();
        if (parent == null) {
            return false;
        }
        parent.insertChild(from < to ? to + 1 : to, header);
        return true;
    }
}
