package org.pacos.common.view.param;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Focusable;
import com.vaadin.flow.component.Text;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import java.util.ArrayList;
import java.util.List;

import org.pacos.base.component.Theme;
import org.pacos.common.event.ValueChangeListener;
import org.pacos.common.view.grid.GridMultiSelectExtension;
import org.pacos.common.view.grid.decorator.BlurAndFocusDecorator;
import org.pacos.common.view.param.event.DeleteElementEvent;
import org.pacos.common.view.param.event.PasteFromClipboardEvent;
import org.pacos.common.view.param.event.PasteToClipboardSelectedParam;
import org.pacos.theme.PacosButtonVariant;
import org.pacos.theme.PacosColor;
import org.pacos.theme.PacosSvgIcon;

/**
 * Grid implementation for param. Enable editing, multiselect, copying and pasting
 */
public class GridParam extends Grid<Param> {

    protected Param last;
    protected transient List<Param> items;
    private final List<ValueChangeListener<Param>> listeners = new ArrayList<>();
    private boolean fixedAddRowFooter;
    private boolean addingRow;

    public GridParam(List<Param> paramList) {
        this(paramList, false);
    }

    public GridParam(List<Param> paramList, boolean withEnabledColumn) {
        super(Param.class, false);
        setParam(paramList);

        addThemeVariants(GridVariant.LUMO_COLUMN_BORDERS);
        addThemeVariants(GridVariant.LUMO_COMPACT);
        addThemeVariants(GridVariant.LUMO_WRAP_CELL_CONTENT);

        if (withEnabledColumn) {
            addThemeName(Theme.PARAMETER_GRID.getName());
        } else {
            addThemeName(Theme.VALUE_GRID.getName());
        }

        configureColumnsAndEditor(withEnabledColumn);

        setAllRowsVisible(true);
        setPartNameGenerator(item -> {
            if (item.equals(last) && !getEditor().isOpen()) {
                return "last";
            }
            return null;
        });

        GridMultiSelectExtension.extend(this);
        BlurAndFocusDecorator.configureFor(this);
    }

    public void setParam(List<Param> paramList) {
        if (paramList == null) {
            this.items = new ArrayList<>();
        } else {
            this.items = new ArrayList<>(paramList);
        }
        last = new Param();
        last.setEnabled(true);

        items.add(last);
        addingRow = false;
        refreshRows();
    }

    /**
     * Keeps the add-row action visible while the body scrolls within a bounded parent.
     * The existing empty draft is revealed only while being edited; the default
     * all-rows-visible behavior remains unchanged for existing consumers.
     */
    public void enableFixedAddRowFooter() {
        if (fixedAddRowFooter) {
            return;
        }
        Column<Param> nameColumn = getColumns().stream()
                .filter(column -> column.getEditorComponent() != null).findFirst().orElseThrow();
        Button add = new Button("Add new row", PacosSvgIcon.PLUS.create());
        add.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        add.addClassName("pacos-grid-add-row");
        add.addClickListener(event -> beginNewRow());
        appendFooterRow().getCell(nameColumn).setComponent(add);
        fixedAddRowFooter = true;
        addingRow = false;
        setAllRowsVisible(false);
        setHeightFull();
        addClassName("pacos-param-grid-bounded");
        applyRowFilter();
    }

    private void beginNewRow() {
        if (getEditor().isOpen()) {
            if (getEditor().getItem() == last || !getEditor().getBinder().validate().isOk()) {
                return;
            }
            getEditor().cancel();
        }
        addingRow = true;
        getDataProvider().refreshAll();
        scrollToItem(last);
        getEditor().editItem(last);
        getColumns().stream().map(Column::getEditorComponent)
                .filter(Focusable.class::isInstance)
                .findFirst().ifPresent(component -> ((Focusable<?>) component).focus());
    }

    private void refreshRows() {
        setItems(items);
        applyRowFilter();
    }

    private void applyRowFilter() {
        if (fixedAddRowFooter) {
            getListDataView().setFilter(param -> addingRow || !isLast(param));
        }
    }

    private void configureColumnsAndEditor(boolean withEnabledColumn) {
        if (withEnabledColumn) {
            addColumn(new ComponentRenderer<>(Checkbox::new, this::buildCheckBoxColumn)).setHeader("Enabled");
        }
        Column<Param> nameColumn = addColumn(Param::getName).setResizable(true).setHeader("Name");
        nameColumn.setRenderer(new ComponentRenderer<>(item -> {
            String value = item.getName();
            return generateValue(value);
        }));
        Column<Param> valueColumn = addColumn(Param::getValue).setResizable(true).setHeader("Value");
        valueColumn.setRenderer(new ComponentRenderer<>(item -> {
            String value = item.getValue();
            return generateValue(value);
        }));
        addColumn(new ComponentRenderer<>(Button::new, this::buildDeletionButton)).setWidth("20px").setHeader("");
        ParamEditor.createEditor(this, nameColumn, valueColumn, e -> editorCloseListener(e.getItem()));
    }

    private static Component generateValue(String value) {
        if (value == null || value.isBlank()) {
            Span placeholder = new Span("Double click to add");
            placeholder.getStyle().set("color", "var(--pacos-color-secondary)");
            placeholder.getStyle().set("font-size", "var(--aura-font-size-xs)");
            return placeholder;
        }
        return new Text(value);
    }

    private void buildCheckBoxColumn(Checkbox checkBox, Param param) {
        if (isLast(param)) {
            checkBox.setVisible(false);
        }
        checkBox.setValue(param.isEnabled());
        checkBox.addValueChangeListener(e -> changeEnabled(e.getValue(), param));
    }

    private void changeEnabled(boolean value, Param param) {
        param.setEnabled(value);
        listeners.forEach(e -> e.valueEvent(param));
    }

    void buildDeletionButton(Button button, Param param) {
        if (isLast(param)) {
            button.setVisible(false);
        }
        button.addThemeNames(PacosButtonVariant.GRID_ACTION.getVariantName(),
                    PacosButtonVariant.DANGER.getVariantName());
        button.addClassName("grid");
        button.setTooltipText("Remove [del]");
        button.addClickListener(e -> removeParam(param));
        button.setIcon(PacosSvgIcon.TRASH.create(PacosColor.ERROR));
    }

    public void editorCloseListener(Param param) {
        addingRow = false;
        if (!last.isEmpty() || !items.contains(last)) {
            last = new Param();
            last.setEnabled(true);
            items.add(last);
            refreshRows();
        }
        getDataProvider().refreshAll();
        listeners.forEach(e -> e.valueEvent(param));
    }

    private void removeParam(Param param) {
        items.remove(param);
        getDataProvider().refreshAll();
        listeners.forEach(e -> e.valueEvent(param));
    }

    public boolean isLast(Param param) {
        return last == param;
    }

    public List<Param> getItems() {
        return items.stream().filter(k -> !k.isEmpty()).toList();
    }

    public void addValueChangeListener(ValueChangeListener<Param> listener) {
        this.listeners.add(listener);
    }

    public void modifyItems(List<Param> params) {
        this.items = new ArrayList<>(params);
        editorCloseListener(null);
    }

    /**
     * Copy selected params to user clipBoard. Triggered when grid has a focus.
     *
     * @param doNotCheckFocus if set to true, the focus on grid is not checked
     * @return true when action is taken
     */
    public boolean copySelectedToClipBoard(boolean doNotCheckFocus) {
        boolean focused = isFocused() || doNotCheckFocus;
        if (focused) {
            PasteToClipboardSelectedParam.fireEvent(getSelectedItems());
        }
        return focused;
    }

    /**
     * Paste param from clipBoard. Triggered when grid has a focus.
     *
     * @param doNotCheckFocus if set to true, the focus on grid is not checked
     * @return true when action is taken
     */
    public boolean pasteFromClipBoard(boolean doNotCheckFocus) {
        boolean focused = isFocused() || doNotCheckFocus;
        if (focused) {
            PasteFromClipboardEvent.fireEvent(this);
        }
        return focused;
    }

    /**
     * Delete selected items. Triggered when grid has a focus.
     *
     * @param doNotCheckFocus if set to true, the focus on grid is not checked
     * @return true when action is taken
     */
    public boolean deleteSelectedItems(boolean doNotCheckFocus) {
        boolean focused = isFocused() || doNotCheckFocus;
        if (focused) {
            DeleteElementEvent.fireEvent(this);
        }
        return focused;
    }

    public boolean isFocused() {
        return this.getElement().hasAttribute("focused");
    }
}
