package org.pacos.common.view.search;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.KeyModifier;
import com.vaadin.flow.component.ShortcutRegistration;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.Autocomplete;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.textfield.TextFieldVariant;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.shared.Registration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.pacos.base.component.search.SearchState;
import org.pacos.theme.PacosSvgIcon;

/** Compact search field with navigation controls shown only for a non-blank query.
 * The owning view supplies query and navigation callbacks and publishes search state.
 */
public final class PacosSearchBar extends HorizontalLayout implements AutoCloseable {

    private static final String FIELD_VALUE = "element.value";
    private static final String SHIFT_KEY = "event.shiftKey";
    private static final String BUTTON_FIELD_VALUE = "element.closest(\'vaadin-text-field\').value";
    private final List<Registration> navigationRegistrations = new ArrayList<>();
    private final TextField field = new TextField();
    private final Span counter = new Span("0 / 0");
    private final HorizontalLayout suffix = new HorizontalLayout();
    private final Button previous;
    private final Button next;
    private final transient Consumer<String> search;
    private final transient BiConsumer<String, Integer> navigate;
    private final Registration valueRegistration;
    private final Registration keyRegistration;
    private final Registration attachRegistration;
    private final Registration detachRegistration;
    private Component shortcutScope;
    private ShortcutRegistration controlShortcut;
    private ShortcutRegistration metaShortcut;
    private boolean closed;
    private String displayedQuery = "";
    private int resultCount;
    private boolean pending;

    public PacosSearchBar(String placeholder, Consumer<String> search,
            BiConsumer<String, Integer> navigate) {
        this.search = Objects.requireNonNull(search);
        this.navigate = Objects.requireNonNull(navigate);
        addClassName("pacos-search-bar");
        setPadding(false);
        setSpacing(false);
        setWidthFull();
        setAlignItems(Alignment.CENTER);
        field.addClassName("pacos-search-field");
        field.setPlaceholder(Objects.requireNonNull(placeholder));
        field.setAriaLabel(placeholder);
        field.setWidthFull();
        field.setAutocomplete(Autocomplete.OFF);
        field.getElement().setAttribute("spellcheck", "false");
        field.setAutoselect(true);
        field.setClearButtonVisible(true);
        field.setPrefixComponent(PacosSvgIcon.SEARCH.create());
        field.setValueChangeMode(ValueChangeMode.LAZY);
        field.setValueChangeTimeout(250);
        counter.addClassName("pacos-search-counter");
        counter.getElement().setAttribute("aria-live", "polite");
        counter.getElement().setAttribute("aria-atomic", "true");
        previous = navigationButton(PacosSvgIcon.ARROW_UP, "Previous match (Shift+Enter or Up)", -1);
        next = navigationButton(PacosSvgIcon.ARROW_DOWN, "Next match (Enter or Down)", 1);
        suffix.addClassName("pacos-search-suffix");
        suffix.setPadding(false);
        suffix.setSpacing(false);
        suffix.setAlignItems(Alignment.CENTER);
        suffix.add(counter, previous, next);
        field.setSuffixComponent(suffix);
        add(field);
        setFlexGrow(1, field);
        updateControls();
        valueRegistration = field.addValueChangeListener(event -> {
            if (!closed) {
                updateControls();
                this.search.accept(event.getValue());
            }
        });
        keyRegistration = field.getElement().addEventListener("keydown", event -> {
            if (closed) {
                return;
            }
            String key = event.getEventData().path("event.key").asString();
            boolean shift = event.getEventData().path(SHIFT_KEY).asBoolean(false);
            String value = event.getEventData().path(FIELD_VALUE).asString("");
            navigate(value, "ArrowUp".equals(key) || ("Enter".equals(key) && shift) ? -1 : 1);
        }).addEventData("event.key").addEventData(SHIFT_KEY).addEventData(FIELD_VALUE)
                .setFilter("(event.key === 'Enter' || event.key === 'ArrowUp' || event.key === 'ArrowDown')"
                        + " && !event.isComposing && !event.ctrlKey && !event.metaKey && !event.altKey"
                        + " && event.composedPath()[0].tagName === 'INPUT' && !!element.value.trim()");
        attachRegistration = addAttachListener(event -> registerShortcuts());
        detachRegistration = addDetachListener(event -> removeShortcuts());
    }

    private Button navigationButton(PacosSvgIcon icon, String label, int direction) {
        Button button = new Button(icon.create());
        navigationRegistrations.add(button.getElement().addEventListener("click", event ->
                navigate(event.getEventData().path(BUTTON_FIELD_VALUE).asString(field.getValue()), direction))
                .addEventData(BUTTON_FIELD_VALUE));
        button.addClassName("pacos-search-navigation");
        button.setAriaLabel(label);
        button.setTooltipText(label);
        return button;
    }

    /** Uses a component-local focus shortcut, not a global window registration. */
    public void setShortcutScope(Component scope) {
        if (closed) {
            return;
        }
        removeShortcuts();
        shortcutScope = scope;
        if (isAttached()) {
            registerShortcuts();
        }
    }

    private void registerShortcuts() {
        if (!closed && shortcutScope != null && controlShortcut == null) {
            controlShortcut = field.addFocusShortcut(Key.KEY_F, KeyModifier.CONTROL).listenOn(shortcutScope);
            metaShortcut = field.addFocusShortcut(Key.KEY_F, KeyModifier.META).listenOn(shortcutScope);
        }
    }

    private void removeShortcuts() {
        if (controlShortcut != null) {
            controlShortcut.remove();
            controlShortcut = null;
        }
        if (metaShortcut != null) {
            metaShortcut.remove();
            metaShortcut = null;
        }
    }

    /** Applies a controller snapshot; pending and empty searches have no navigable results. */
    public void render(SearchState<?, ?> state) {
        if (closed) {
            return;
        }
        displayedQuery = state.query();
        resultCount = state.resultCount();
        pending = state.pending();
        counter.setText(state.resultNumber() + " / " + resultCount);
        updateControls();
    }

    private void updateControls() {
        updateControls(field.getValue());
    }

    private void updateControls(String value) {
        boolean active = !value.isBlank();
        suffix.setVisible(active);
        boolean current = value.strip().equals(displayedQuery);
        if (!current) {
            counter.setText("0 / 0");
        }
        boolean canNavigate = active && (!current || (!pending && resultCount > 0));
        previous.setEnabled(canNavigate);
        next.setEnabled(canNavigate);
    }

    private void navigate(String value, int direction) {
        if (!closed && !value.isBlank()) {
            navigate.accept(value, direction);
        }
    }

    public String query() {
        return field.getValue();
    }

    /** Adds a Vaadin theme variant to the internal search field. */
    public void addFieldThemeVariant(TextFieldVariant variant) {
        field.addThemeVariants(Objects.requireNonNull(variant));
    }

    public void setQuery(String query) {
        if (!closed) {
            field.setValue(query == null ? "" : query);
        }
    }

    public void focusSearch() {
        if (!closed) {
            field.focus();
        }
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            removeShortcuts();
            navigationRegistrations.forEach(Registration::remove);
            navigationRegistrations.clear();
            valueRegistration.remove();
            keyRegistration.remove();
            attachRegistration.remove();
            detachRegistration.remove();
            suffix.setVisible(false);
            field.setEnabled(false);
            shortcutScope = null;
        }
    }
}
