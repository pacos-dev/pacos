package org.pacos.common.view.workbench;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dnd.DragSource;
import com.vaadin.flow.component.dnd.DropEffect;
import com.vaadin.flow.component.dnd.DropEvent;
import com.vaadin.flow.component.dnd.DropTarget;
import com.vaadin.flow.component.dnd.EffectAllowed;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.orderedlayout.FlexComponent.Alignment;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.shared.Registration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.pacos.base.component.workbench.WorkbenchDefinition;
import org.pacos.base.component.workbench.WorkbenchPosition;
import org.pacos.base.component.workbench.WorkbenchState;
import org.pacos.base.component.workbench.WorkbenchView;
import org.pacos.base.component.workbench.WorkbenchViewDefinition;

/** Owns the rails and their native drag targets for one workbench instance. */
final class WorkbenchMenu {

    record Move(String id, WorkbenchPosition destination, int index) {
    }

    private record DragData(String id) {
    }

    private final Map<Component, String> dragSources = new IdentityHashMap<>();
    private final Map<String, Button> buttons = new LinkedHashMap<>();
    private final Map<String, WorkbenchViewDefinition> definitions = new LinkedHashMap<>();
    private final Map<WorkbenchPosition, VerticalLayout> sections = new EnumMap<>(WorkbenchPosition.class);
    private final Map<WorkbenchPosition, VerticalLayout> fixedActions = new EnumMap<>(WorkbenchPosition.class);
    private final Set<WorkbenchPosition> positions;
    private final VerticalLayout leftRail;
    private final VerticalLayout rightRail;
    private final Map<String, WorkbenchViewMenu> viewMenus = new LinkedHashMap<>();
    private final Consumer<Move> moveListener;
    private WorkbenchState state;

    WorkbenchMenu(WorkbenchDefinition definition, Map<String, ? extends WorkbenchView<?>> views,
            WorkbenchState initial, Consumer<String> toggleListener, Consumer<Move> moveListener,
            Runnable resetLayout) {
        this.state = initial;
        this.moveListener = moveListener;
        this.positions = definition.topology().positions();
        definition.views().forEach(view -> definitions.put(view.id(), view));
        definition.topology().positions().forEach(this::createSection);
        views.values().forEach(view -> createButton(view, toggleListener, resetLayout));
        leftRail = rail("left", WorkbenchPosition.LEFT_TOP, WorkbenchPosition.LEFT_CENTER,
                WorkbenchPosition.LEFT_BOTTOM);
        rightRail = rail("right", WorkbenchPosition.RIGHT_TOP, WorkbenchPosition.RIGHT_CENTER,
                WorkbenchPosition.RIGHT_BOTTOM);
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
        VerticalLayout actions = new VerticalLayout();
        actions.setPadding(false);
        actions.setSpacing(false);
        actions.addClassName("pacos-workbench-fixed-actions");
        actions.setVisible(false);
        fixedActions.put(position, actions);
        sections.put(position, section);
    }

    private void createButton(WorkbenchView<?> view, Consumer<String> toggleListener, Runnable resetLayout) {
        Button button = new Button(view.icon().get(), event -> toggleListener.accept(view.id()));
        button.addThemeVariants(ButtonVariant.TERTIARY);
        button.addClassName("pacos-workbench-rail-button");
        button.getElement().setAttribute("title", view.label() + " (right-click for panel options)");
        button.getElement().setAttribute("aria-label", view.label());
        DragSource<Button> source = DragSource.create(button);
        source.setEffectAllowed(EffectAllowed.MOVE);
        source.setDragData(new DragData(view.id()));
        dragSources.put(button, view.id());
        allowedPositions(definitions.get(view.id())).forEach(position ->
                button.addClassName("pacos-workbench-allow-" + position.name()));
        DropTarget<Button> target = DropTarget.create(button);
        target.setActive(true);
        target.setDropEffect(DropEffect.MOVE);
        target.addDropListener(event -> acceptDrop(event,
                state.positions().get(view.id()), state.orders().get(view.id())));
        buttons.put(view.id(), button);
        viewMenus.put(view.id(), new WorkbenchViewMenu(button, definitions.get(view.id()),
                allowedPositions(definitions.get(view.id())),
                () -> state, moveListener, resetLayout));
    }

    /**
     * Resolves a drag source from this menu or another menu in the same UI.
     * Vaadin only exposes drag data for sources in the current UI; unknown views
     * and forbidden destinations never reach the layout model.
     */
    private void acceptDrop(DropEvent<?> event, WorkbenchPosition destination, int insertionIndex) {
        String id = dragSources.get(event.getDragSourceComponent().orElse(null));
        if (id == null) {
            id = event.getDragData()
                    .filter(DragData.class::isInstance)
                    .map(DragData.class::cast)
                    .map(DragData::id)
                    .orElse(null);
        }
        if (id == null || !definitions.containsKey(id)
                || !allowedPositions(definitions.get(id)).contains(destination)) {
            return;
        }
        int index = insertionIndex;
        if (state.positions().get(id) == destination
                && state.orders().get(id) < insertionIndex) {
            index--;
        }
        moveListener.accept(new Move(id, destination, index));
    }

    private Set<WorkbenchPosition> allowedPositions(WorkbenchViewDefinition definition) {
        return definition.allowedPositions().isEmpty() ? positions : definition.allowedPositions();
    }

    private VerticalLayout rail(String side, WorkbenchPosition top,
            WorkbenchPosition middle, WorkbenchPosition bottom) {
        VerticalLayout rail = new VerticalLayout();
        rail.setHeightFull();
        rail.setAlignItems(Alignment.CENTER);
        rail.setPadding(false);
        rail.setSpacing(false);
        rail.addClassNames("pacos-workbench-rail", "pacos-workbench-rail-" + side);
        rail.add(sections.get(top), fixedActions.get(top));
        if (sections.containsKey(middle)) {
            addDropGap(rail, top, middle);
            rail.add(sections.get(middle), fixedActions.get(middle));
            addDropGap(rail, middle, bottom);
        } else {
            addDropGap(rail, top, bottom);
        }
        rail.add(sections.get(bottom), fixedActions.get(bottom));
        return rail;
    }

    /**
     * Splits unused rail space between adjacent docking regions. Both halves
     * accept an append operation, even when the corresponding region has no buttons.
     */
    private void addDropGap(VerticalLayout rail, WorkbenchPosition before, WorkbenchPosition after) {
        rail.add(createDropZone(before), createDropZone(after));
    }

    private Div createDropZone(WorkbenchPosition position) {
        Div zone = new Div();
        zone.addClassNames("pacos-workbench-drop-zone", "pacos-workbench-rail-spacer");
        zone.getElement().setAttribute("data-workbench-position", position.name());
        zone.getElement().setAttribute("aria-hidden", "true");
        DropTarget<Div> target = DropTarget.create(zone);
        target.setActive(true);
        target.setDropEffect(DropEffect.MOVE);
        target.addDropListener(event -> acceptDrop(event, position, ordered(position).size()));
        return zone;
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

    /**
     * Reconciles the existing rail children instead of detaching every button and
     * native drop target. A move across rails only reparents the moved button.
     */
    private void renderOrder() {
        buttons.forEach((id, button) -> {
            WorkbenchPosition destination = state.positions().get(id);
            Component parent = button.getParent().orElse(null);
            if (parent instanceof VerticalLayout section && section != sections.get(destination)) {
                section.remove(button);
            }
        });
        sections.forEach(this::renderSection);
        viewMenus.values().forEach(WorkbenchViewMenu::refresh);
    }

    private void renderSection(WorkbenchPosition position, VerticalLayout section) {
        List<String> ids = ordered(position);
        for (int index = 0; index < ids.size(); index++) {
            Button button = buttons.get(ids.get(index));
            button.getElement().setAttribute("data-workbench-position", position.name());
            if (section.getComponentCount() <= index || section.getComponentAt(index) != button) {
                section.addComponentAtIndex(index, button);
            }
        }
    }

    /** Releases rail actions and callbacks held by the view buttons. */
    void clear() {
        viewMenus.values().forEach(WorkbenchViewMenu::clear);
        viewMenus.clear();
        sections.values().forEach(VerticalLayout::removeAll);
        fixedActions.values().forEach(VerticalLayout::removeAll);
        fixedActions.clear();
        leftRail.removeAll();
        rightRail.removeAll();
        buttons.clear();
        definitions.clear();
        sections.clear();
        dragSources.clear();
    }

    private void renderSelection() {
        buttons.forEach((id, button) -> {
            boolean active = id.equals(state.activeViews().get(state.positions().get(id)));
            button.getElement().getClassList().set("active", active);
            button.getElement().setAttribute("aria-pressed", Boolean.toString(active));
        });
    }
}
