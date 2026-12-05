package org.pacos.core.component.variable.view.grid;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.core.component.variable.dto.UserVariableDTO;
import org.pacos.theme.PacosButtonVariant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@SuppressWarnings({"java:S1874", "java:S5738", "deprecation", "removal"})
class VariableGridColumnConfiguratorTest {

    private TestGrid grid;

    @BeforeEach
    void init() {
        VaadinMock.mockSystem();
        grid = new TestGrid();
    }

    @Test
    void whenConfigureValueColumnsThenPreserveEditabilityAndColumnOrder() {
        var configurator = grid.configurator();
        assertSame(configurator, configurator.withNameColumn(false)
                .withInitValueColumn(true).withCurrentValueColumn(false));
        assertFalse(configurator.isNameColumnEditable());
        assertTrue(configurator.isInitValueColumnEditable());
        assertFalse(configurator.isCurrentValueColumnEditable());
        assertSame(configurator.getNameColumn(), grid.getColumns().get(0));
        assertSame(configurator.getInitValueColumn(), grid.getColumns().get(1));
        assertSame(configurator.getCurrentValueColumn(), grid.getColumns().get(2));
        assertTrue(grid.getColumns().stream().allMatch(column -> column.isResizable() && column.isSortable()));
    }

    @Test
    void whenCheckboxChangedThenUpdateVariableAndNotifySave() {
        grid.configurator().withCheckBoxColumn();
        var variable = new UserVariableDTO();
        variable.setEnabled(true);
        var checkbox = (Checkbox) render(variable);
        assertTrue(checkbox.isVisible());
        assertTrue(checkbox.getValue());

        checkbox.setValue(false);

        assertFalse(variable.isEnabled());
        verify(grid.save).onSave(variable);
    }

    @Test
    void whenCheckboxRendersPlaceholderThenHideControl() {
        grid.configurator().withCheckBoxColumn();
        var placeholder = new UserVariableDTO();
        grid.placeholder = placeholder;

        assertFalse(render(placeholder).isVisible());
    }

    @Test
    void whenDeleteButtonClickedThenRemoveVariable() {
        grid.configurator().withButtonColumn();
        var variable = new UserVariableDTO();
        var button = (Button) render(variable);

        assertTrue(button.isVisible());
        assertTrue(button.getThemeNames().contains(PacosButtonVariant.DANGER.getVariantName()));
        button.click();

        verify(grid.remove).onRemove(variable);
    }

    @Test
    void whenDeleteButtonRendersPlaceholderThenHideControl() {
        grid.configurator().withButtonColumn();
        var placeholder = new UserVariableDTO();
        grid.placeholder = placeholder;

        assertFalse(render(placeholder).isVisible());
    }

    @SuppressWarnings("unchecked")
    private Component render(UserVariableDTO variable) {
        var renderer = (ComponentRenderer<Component, UserVariableDTO>) grid.getColumns().getFirst().getRenderer();
        return renderer.createComponent(variable);
    }

    private static class TestGrid extends VariableGrid {
        private final SaveEvent save = mock(SaveEvent.class);
        private final RemoveEvent remove = mock(RemoveEvent.class);
        private UserVariableDTO placeholder;

        @Override
        public boolean isLast(UserVariableDTO variable) {
            return variable == placeholder;
        }

        @Override
        public RemoveEvent onRemoveEvent() {
            return remove;
        }

        @Override
        public SaveEvent onSaveEvent() {
            return save;
        }

        @Override
        @SuppressWarnings("java:S1186")
        public void onElemStateChange() {
        }
    }
}
