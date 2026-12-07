package org.pacos.common.view.workbench;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dnd.DragSource;
import com.vaadin.flow.component.dnd.DropEffect;
import com.vaadin.flow.component.dnd.DropTarget;
import com.vaadin.flow.component.dnd.EffectAllowed;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.shared.Registration;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;

/** Owns the rails and their native drag targets for one workbench instance. */
final class WorkbenchMenu {

    record Move(String id, WorkbenchPosition destination, int index) {
    }

    private record DragData(Object owner, String id) {
    }

    private final Object owner = new Object();
    private final Map<String, Button> buttons = new LinkedHashMap<>();
    private final Map<String, WorkbenchViewDefinition> definitions = new LinkedHashMap<>();
    private final Map<WorkbenchPosition, VerticalLayout> sections = new EnumMap<>(WorkbenchPosition.class);
    private final Map<WorkbenchPosition, VerticalLayout> fixedActions = new EnumMap<>(WorkbenchPosition.class);
    private final Map<WorkbenchPosition, Div> endTargets = new EnumMap<>(WorkbenchPosition.class);
    private final VerticalLayout leftRail;
    private final VerticalLayout rightRail;
    private final WorkbenchArrangeMenu arrangeMenu;
    private final Consumer<Move> moveListener;
    private WorkbenchState state;

    WorkbenchMenu(WorkbenchDefinition definition, Map<String, ? extends WorkbenchView<?>> views,
            WorkbenchState initial, Consumer<String> toggleListener, Consumer<Move> moveListener,
            Runnable resetLayout) {
        this.state = initial;
        this.moveListener = moveListener;
        definition.views().forEach(view -> definitions.put(view.id(), view));
        definition.topology().positions().forEach(this::createSection);
        views.values().forEach(view -> createButton(view, toggleListener));
        leftRail = rail("left", WorkbenchPosition.LEFT_TOP, WorkbenchPosition.LEFT_CENTER,
                WorkbenchPosition.LEFT_BOTTOM);
        rightRail = rail("right", WorkbenchPosition.RIGHT_TOP, WorkbenchPosition.RIGHT_CENTER,
                WorkbenchPosition.RIGHT_BOTTOM);
        arrangeMenu = new WorkbenchArrangeMenu(definition, views, () -> state, moveListener, resetLayout);
        rightRail.add(arrangeMenu.button());
        renderOrder();
        renderSelection();
    }

    Component leftRail() {
        return leftRail;
    }

    Component rightRail() {
        return rightRail;
    }

    /** Appends a fixed action below the selected dock group, outside its draggable order. */
    Registration addRailAction(WorkbenchPosition position, Component action) {
        VerticalLayout actions = fixedActions.get(position);
        if (actions == null) {
            throw new IllegalArgumentException("Unsupported rail position: " + position);
        }
        if (action.getParent().isPresent()) {
            throw new IllegalArgumentException("Rail action already belongs to a component");
        }
        actions.add(action);
        actions.setVisible(true);
        return () -> {
            if (action.getParent().orElse(null) == actions) {
                actions.remove(action);
                actions.setVisible(actions.getChildren().findAny().isPresent());
            }
        };
    }

    void render(WorkbenchState next) {
        boolean reordered = !state.positions().equals(next.positions()) || !state.orders().equals(next.orders());
        state = next;
        if (reordered) {
            renderOrder();
        }
        renderSelection();
    }

    private void createSection(WorkbenchPosition position) {
        VerticalLayout section = new VerticalLayout();
        section.setPadding(false);
        section.setSpacing(false);
        section.addClassName("pacos-workbench-rail-section");
        Div end = new Div();
        end.addClassName("pacos-workbench-drop-end");
        end.getElement().setAttribute("title", "Move view to end");
        DropTarget<Div> target = DropTarget.create(end);
        target.setActive(true);
        target.setDropEffect(DropEffect.MOVE);
        target.addDropListener(event -> event.getDragData().ifPresent(data ->
                acceptDrop(data, position, ordered(position).size())));
        VerticalLayout actions = new VerticalLayout();
        actions.setPadding(false);
        actions.setSpacing(false);
        actions.addClassName("pacos-workbench-fixed-actions");
        actions.setVisible(false);
        fixedActions.put(position, actions);
        sections.put(position, section);
        endTargets.put(position, end);
    }

    private void createButton(WorkbenchView<?> view, Consumer<String> toggleListener) {
        Button button = new Button(view.icon().get(), event -> toggleListener.accept(view.id()));
        button.addClassName("pacos-workbench-rail-button");
        button.getElement().setAttribute("title", view.label());
        button.getElement().setAttribute("aria-label", view.label());
        DragSource<Button> source = DragSource.create(button);
        source.setEffectAllowed(EffectAllowed.MOVE);
        source.setDragData(new DragData(owner, view.id()));
        DropTarget<Button> target = DropTarget.create(button);
        target.setActive(true);
        target.setDropEffect(DropEffect.MOVE);
        target.addDropListener(event -> event.getDragData().ifPresent(data ->
                acceptDrop(data, state.positions().get(view.id()), state.orders().get(view.id()))));
        buttons.put(view.id(), button);
    }

    private void acceptDrop(Object data, WorkbenchPosition destination, int insertionIndex) {
        if (!(data instanceof DragData drag) || drag.owner() != owner
                || !definitions.containsKey(drag.id())
                || !definitions.get(drag.id()).allowedPositions().contains(destination)) {
            return;
        }
        int index = insertionIndex;
        if (state.positions().get(drag.id()) == destination
                && state.orders().get(drag.id()) < insertionIndex) {
            index--;
        }
        moveListener.accept(new Move(drag.id(), destination, index));
    }

    private VerticalLayout rail(String side, WorkbenchPosition top,
            WorkbenchPosition middle, WorkbenchPosition bottom) {
        VerticalLayout rail = new VerticalLayout();
        rail.setHeightFull();
        rail.setPadding(false);
        rail.setSpacing(false);
        rail.addClassNames("pacos-workbench-rail", "pacos-workbench-rail-" + side);
        rail.add(sections.get(top), fixedActions.get(top), spacer());
        if (sections.containsKey(middle)) {
            rail.add(sections.get(middle), fixedActions.get(middle), spacer());
        }
        rail.add(sections.get(bottom), fixedActions.get(bottom));
        return rail;
    }

    private static Div spacer() {
        Div spacer = new Div();
        spacer.addClassName("pacos-workbench-rail-spacer");
        return spacer;
    }

    private List<String> ordered(WorkbenchPosition position) {
        List<String> ids = new ArrayList<>();
        state.positions().forEach((id, placed) -> {
            if (placed == position) {
                ids.add(id);
            }
        });
        ids.sort(Comparator.comparingInt(state.orders()::get));
        return ids;
    }

    private void renderOrder() {
        sections.values().forEach(VerticalLayout::removeAll);
        sections.forEach((position, section) -> {
            ordered(position).forEach(id -> section.add(buttons.get(id)));
            section.add(endTargets.get(position));
        });
    }

    /** Releases rail actions and callbacks held by the view buttons. */
    void clear() {
        arrangeMenu.clear();
        sections.values().forEach(VerticalLayout::removeAll);
        fixedActions.values().forEach(VerticalLayout::removeAll);
        fixedActions.clear();
        leftRail.removeAll();
        rightRail.removeAll();
        buttons.clear();
        definitions.clear();
        sections.clear();
        endTargets.clear();
    }

    private void renderSelection() {
        buttons.forEach((id, button) -> {
            boolean active = id.equals(state.activeViews().get(state.positions().get(id)));
            button.getElement().getClassList().set("active", active);
            button.getElement().setAttribute("aria-pressed", Boolean.toString(active));
        });
    }
}
