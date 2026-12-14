package org.pacos.core.component.token.view;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.Shortcuts;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.Scroller;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import org.pacos.base.exception.PacosException;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.impl.ConfirmationWindowConfig;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.core.component.security.dto.AppPermissionConfig;
import org.pacos.core.component.token.dto.ApiTokenPermissionSnapshot;
import org.pacos.core.component.token.service.ApiTokenPermissionService;
import org.pacos.theme.PacosSvgIcon;

/** Buffered editor of the explicit API grants assigned to one token. */
final class ApiTokenPermissionDialog extends VerticalLayout {

    private final transient ApiTokenPermissionService service;
    private final transient ApiTokenPermissionSnapshot snapshot;
    private final transient Runnable onSaved;
    private final Map<Integer, Checkbox> selection = new LinkedHashMap<>();
    private final List<PermissionGroup> groups = new ArrayList<>();
    private final Span empty = new Span("No API permissions found.");
    private final Span count = new Span();
    private final TextField search = new TextField();
    private DesktopWindow window;
    private boolean discardPending;

    ApiTokenPermissionDialog(ApiTokenPermissionService service, String tokenName, Runnable onSaved) {
        this.service = service;
        this.snapshot = service.loadPermissionsConfig(tokenName);
        this.onSaved = onSaved;

        setSizeFull();
        setPadding(false);
        setSpacing(true);

        Span hint = new Span("Select API permissions and save to apply the changes. Cancel discards unsaved changes.");
        search.setPlaceholder("Search permissions...");
        search.setPrefixComponent(PacosSvgIcon.SEARCH.create());
        search.setAriaLabel("Search API permissions");
        search.setClearButtonVisible(true);
        search.setWidthFull();
        search.setValueChangeMode(ValueChangeMode.EAGER);

        var content = new VerticalLayout();
        content.setPadding(false);
        content.setSpacing(true);
        content.setWidthFull();
        buildGroups(content, snapshot.permissions());
        content.add(empty);

        var scroller = new Scroller(content);
        scroller.setSizeFull();
        add(hint, search, scroller, count);
        setFlexGrow(1, scroller);
        search.addValueChangeListener(event -> filter(event.getValue()));
        filter("");
        updateCount();
    }

    private void buildGroups(VerticalLayout content, List<AppPermissionConfig> permissions) {
        Map<String, List<AppPermissionConfig>> byCategory = permissions.stream()
                .collect(Collectors.groupingBy(p -> Objects.toString(p.getCategory(), "Other"),
                        LinkedHashMap::new, Collectors.toList()));
        byCategory.forEach((category, entries) -> {
            var section = new VerticalLayout();
            section.setPadding(false);
            section.setSpacing(false);
            section.setWidthFull();
            var heading = new Span(category);
            heading.getStyle().set("font-weight", "600");
            section.add(heading);
            List<PermissionRow> rows = entries.stream()
                    .map(permission -> createRow(section, category, permission))
                    .toList();
            groups.add(new PermissionGroup(section, rows));
            content.add(section);
        });
    }

    private PermissionRow createRow(VerticalLayout section, String category, AppPermissionConfig permission) {
        Checkbox checkbox = new Checkbox(Objects.toString(permission.getLabel(), permission.getKey()), permission.isActive());
        checkbox.setTooltipText(permission.getKey());
        checkbox.addValueChangeListener(event -> updateCount());
        selection.put(permission.getId(), checkbox);
        String descriptionText = Objects.toString(permission.getDescription(), "");
        Span description = new Span(descriptionText);
        description.getStyle().set("font-size", "0.85em").set("opacity", "0.75");
        description.setVisible(!descriptionText.isBlank());
        var row = new VerticalLayout(checkbox, description);
        row.setPadding(false);
        row.setSpacing(false);
        row.setWidthFull();
        section.add(row);
        String searchable = String.join(" ", category, permission.getKey(),
                Objects.toString(permission.getLabel(), ""), descriptionText).toLowerCase(Locale.ROOT);
        return new PermissionRow(row, searchable);
    }

    private void filter(String query) {
        String normalized = query.strip().toLowerCase(Locale.ROOT);
        boolean found = false;
        for (PermissionGroup group : groups) {
            boolean visible = false;
            for (PermissionRow row : group.rows()) {
                boolean matches = row.searchable().contains(normalized);
                row.layout().setVisible(matches);
                visible |= matches;
            }
            group.layout().setVisible(visible);
            found |= visible;
        }
        empty.setVisible(!found);
    }

    private Set<Integer> selectedPermissions() {
        return selection.entrySet().stream()
                .filter(entry -> entry.getValue().getValue())
                .map(Map.Entry::getKey).collect(Collectors.toUnmodifiableSet());
    }

    private void updateCount() {
        count.setText("Selected permissions: " + selectedPermissions().size());
    }

    ModalWindowConfig toWindowConfig() {
        var config = new ModalWindowConfig();
        config.setTitle("API permissions — " + snapshot.tokenName());
        config.setContent(this);
        config.getWindowState().withWidth(680).withHeight(520)
                .setCancellable(false).withConfirmEvent(this::save);
        config.getWindowState().addFooterComponent(new ButtonUtils("Cancel", event -> requestClose()).asNeutral());
        config.getWindowState().withConfirmationBtnLabel("Save");
        return config;
    }

    void bindWindow(DesktopWindow window) {
        this.window = Objects.requireNonNull(window);
        window.setCloseOnEsc(false);
        var close = new Button(PacosSvgIcon.CLOSE.create(), event -> requestClose());
        close.setClassName("header-btn btn-close");
        close.setAriaLabel("Close window");
        window.getWindowHeader().addCloseButton(close);
        var escape = Shortcuts.addShortcutListener(window, this::requestClose, Key.ESCAPE).listenOn(window);
        window.addCloseAction(() -> {
            escape.remove();
            this.window = null;
        });
    }

    void requestClose() {
        DesktopWindow current = window;
        if (current == null || discardPending) {
            return;
        }
        if (snapshot.assignedIds().equals(selectedPermissions())) {
            current.shutDown();
            return;
        }
        discardPending = true;
        var confirmation = new ConfirmationWindowConfig(() -> {
            current.shutDown();
            return false;
        });
        confirmation.setTitle("Discard permission changes?");
        confirmation.setWarning(true);
        confirmation.getWindowState().withWidth(420).withHeight(200);
        confirmation.getWindowState().withConfirmationBtnLabel("Discard");
        confirmation.getWindowState().withWarningMode(true);
        confirmation.getContent().add(new Span("Unsaved permission changes will be lost."));
        try {
            current.addWindow(confirmation).addCloseAction(() -> discardPending = false);
        } catch (RuntimeException exception) {
            discardPending = false;
            throw exception;
        }
    }

    boolean save() {
        try {
            service.replacePermissions(snapshot, selectedPermissions());
        } catch (PacosException exception) {
            NotificationUtils.error(exception.getMessage());
            return false;
        }
        onSaved.run();
        return true;
    }

    private record PermissionGroup(VerticalLayout layout, List<PermissionRow> rows) {
    }

    private record PermissionRow(VerticalLayout layout, String searchable) {
    }
}
