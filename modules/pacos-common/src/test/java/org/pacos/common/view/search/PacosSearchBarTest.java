package org.pacos.common.view.search;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.textfield.TextFieldVariant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.search.FieldMatch;
import org.pacos.base.component.search.SearchField;
import org.pacos.base.component.search.SearchMatch;
import org.pacos.base.component.search.SearchNavigationMode;
import org.pacos.base.component.search.SearchState;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacosSearchBarTest {

    private final List<String> queries = new ArrayList<>();
    private final PacosSearchBar bar = new PacosSearchBar("Search", queries::add,
            (query, direction) -> { });
    private final TextField field = (TextField) bar.getComponentAt(0);
    private final HorizontalLayout suffix = (HorizontalLayout) field.getSuffixComponent();
    private final Span counter = (Span) suffix.getComponentAt(0);
    private final Button previous = (Button) suffix.getComponentAt(1);
    private final Button next = (Button) suffix.getComponentAt(2);

    @Test
    void whenCreatedThenNavigationIsHidden() {
        assertFalse(suffix.isVisible());
        assertTrue(field.isClearButtonVisible());
        assertEquals(250, field.getValueChangeTimeout());
    }

    @Test
    void whenFieldThemeVariantAddedThenApplyItToSearchField() {
        bar.addFieldThemeVariant(TextFieldVariant.LUMO_SMALL);

        assertTrue(field.getThemeNames().contains(TextFieldVariant.LUMO_SMALL.getVariantName()));
    }

    @Test
    void whenQueryEnteredThenShowNavigationAndNotifySearch() {
        bar.setQuery("user");

        assertTrue(suffix.isVisible());
        assertEquals(List.of("user"), queries);
    }

    @Test
    void whenQueryClearedThenHideNavigation() {
        bar.setQuery("user");
        bar.setQuery(" ");

        assertFalse(suffix.isVisible());
        assertEquals(List.of("user", " "), queries);
    }

    @Test
    void whenRenderResultsThenUpdateCounterAndEnableButtons() {
        bar.setQuery("user");
        var match = new SearchMatch<>(1, "row", List.of(
                new FieldMatch("name", "Name", SearchField.Kind.ROW, null, 0, 4)));
        bar.render(new SearchState<>("user", List.of(match), 0, -1,
                SearchNavigationMode.ITEM, false, null));

        assertEquals("1 / 1", counter.getText());
        assertTrue(previous.isEnabled());
        assertTrue(next.isEnabled());
    }

    @Test
    void whenRenderPendingOrEmptyThenDisableNavigation() {
        bar.setQuery("user");
        bar.render(new SearchState<>("user", List.of(), -1, -1,
                SearchNavigationMode.ITEM, true, null));

        assertTrue(suffix.isVisible());
        assertFalse(previous.isEnabled());
        assertFalse(next.isEnabled());
        bar.render(new SearchState<>("user", List.of(), -1, -1,
                SearchNavigationMode.ITEM, false, null));
        assertEquals("0 / 0", counter.getText());
        assertFalse(next.isEnabled());
    }

    @Test
    void whenCloseThenHideControlsAndRemoveSearchListener() {
        bar.setQuery("user");
        bar.close();
        bar.close();
        field.setValue("other");

        assertFalse(suffix.isVisible());
        assertFalse(field.isEnabled());
        assertEquals(List.of("user"), queries);
    }
}
