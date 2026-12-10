package org.pacos.common.view.workbench;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.splitlayout.SplitLayout;

import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchSplitter;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchTopology;

/** Renders the supported dock trees without rebuilding unaffected content or splitters. */
final class WorkbenchContentLayout extends Div {

    private final Map<WorkbenchPosition, Slot> slots = new EnumMap<>(WorkbenchPosition.class);
    private final transient Node root;
    private transient Slot fixedCenter;
    private final transient BiConsumer<WorkbenchSplitter, Double> resizeListener;

    WorkbenchContentLayout(WorkbenchTopology topology, Component center,
            BiConsumer<WorkbenchSplitter, Double> resizeListener) {
        this.resizeListener = Objects.requireNonNull(resizeListener);
        setSizeFull();
        addClassName("pacos-workbench-content");
        topology.positions().forEach(position -> slots.put(position, new Slot()));
        root = switch (topology) {
            case STANDARD -> standard();
            case EXTENDED -> extended(Objects.requireNonNull(center, "center"));
        };
        add(root.component());
    }

    private Node standard() {
        Node left = vertical(WorkbenchSplitter.LEFT_VERTICAL,
                slot(WorkbenchPosition.LEFT_TOP), slot(WorkbenchPosition.LEFT_BOTTOM));
        Node right = vertical(WorkbenchSplitter.RIGHT_VERTICAL,
                slot(WorkbenchPosition.RIGHT_TOP), slot(WorkbenchPosition.RIGHT_BOTTOM));
        return horizontal(WorkbenchSplitter.MAIN_HORIZONTAL, left, right);
    }

    private Node extended(Component center) {
        Node left = vertical(WorkbenchSplitter.LEFT_VERTICAL,
                slot(WorkbenchPosition.LEFT_TOP), slot(WorkbenchPosition.LEFT_CENTER));
        Node right = vertical(WorkbenchSplitter.RIGHT_VERTICAL,
                slot(WorkbenchPosition.RIGHT_TOP), slot(WorkbenchPosition.RIGHT_CENTER));
        fixedCenter = new Slot();
        fixedCenter.show(center);
        Node centerAndRight = horizontal(WorkbenchSplitter.RIGHT_DOCK, fixedCenter, right);
        Node upper = horizontal(WorkbenchSplitter.LEFT_DOCK, left, centerAndRight);
        Node bottom = horizontal(WorkbenchSplitter.BOTTOM_HORIZONTAL,
                slot(WorkbenchPosition.LEFT_BOTTOM), slot(WorkbenchPosition.RIGHT_BOTTOM));
        return vertical(WorkbenchSplitter.BOTTOM_DOCK, upper, bottom);
    }

    private Slot slot(WorkbenchPosition position) {
        return slots.get(position);
    }

    private Node vertical(WorkbenchSplitter id, Node primary, Node secondary) {
        return new SplitNode(id, SplitLayout.Orientation.VERTICAL, primary, secondary);
    }

    private Node horizontal(WorkbenchSplitter id, Node primary, Node secondary) {
        return new SplitNode(id, SplitLayout.Orientation.HORIZONTAL, primary, secondary);
    }

    /** Removes changed content first so a move cannot detach its newly rendered destination. */
    void render(WorkbenchState state, Map<WorkbenchPosition, Component> content, BooleanSupplier active) {
        slots.forEach((position, slot) -> {
            if (active.getAsBoolean() && slot.content != content.get(position)) {
                slot.show(null);
            }
        });
        slots.forEach((position, slot) -> {
            if (active.getAsBoolean()) {
                slot.show(content.get(position));
            }
        });
        if (active.getAsBoolean()) {
            root.refresh(state);
        }
    }

    void clear() {
        slots.values().forEach(slot -> slot.show(null));
        if (fixedCenter != null) {
            fixedCenter.show(null);
        }
        removeAll();
    }

    private interface Node {

        Component component();

        boolean refresh(WorkbenchState state);
    }

    private static final class Slot implements Node {

        private final Div area = new Div();
        private Component content;

        private Slot() {
            area.setSizeFull();
            area.addClassName("pacos-workbench-area");
        }

        private void show(Component next) {
            if (content == next) {
                return;
            }
            area.removeAll();
            content = next;
            if (next != null) {
                area.add(next);
            }
        }

        @Override
        public Component component() {
            return area;
        }

        @Override
        public boolean refresh(WorkbenchState state) {
            boolean visible = content != null;
            area.setVisible(visible);
            return visible;
        }
    }

    private final class SplitNode implements Node {

        private final WorkbenchSplitter id;
        private final Node primary;
        private final Node secondary;
        private final SplitLayout split;
        private boolean expanded;

        private SplitNode(WorkbenchSplitter id, SplitLayout.Orientation orientation,
                Node primary, Node secondary) {
            this.id = id;
            this.primary = primary;
            this.secondary = secondary;
            split = new SplitLayout();
            split.setOrientation(orientation);
            split.setSizeFull();
            split.addClassName("pacos-workbench-split");
            split.addToPrimary(primary.component());
            split.addToSecondary(secondary.component());
            split.addSplitterDragEndListener(event -> {
                if (expanded) {
                    double position = Math.clamp(split.getSplitterPosition(), 1.0, 99.0);
                    if (Double.isFinite(position)) {
                        resizeListener.accept(id, position);
                    }
                }
            });
        }

        @Override
        public Component component() {
            return split;
        }

        @Override
        public boolean refresh(WorkbenchState state) {
            boolean first = primary.refresh(state);
            boolean second = secondary.refresh(state);
            expanded = first && second;
            split.setVisible(first || second);
            split.getElement().getClassList().set("pacos-workbench-split-single", !expanded);
            if (expanded) {
                split.setSplitterPosition(state.splitters().get(id));
            } else if (first) {
                split.setSplitterPosition(100);
            } else if (second) {
                split.setSplitterPosition(0);
            }
            return first || second;
        }
    }
}
