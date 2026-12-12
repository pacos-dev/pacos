package org.pacos.core.component.settings.view.tab;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.MultiSelectComboBox;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.validator.StringLengthValidator;
import com.vaadin.flow.shared.Registration;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.pacos.base.component.filepicker.FilePickerField;
import org.pacos.base.component.filepicker.FilePickerRoot;
import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.InfoBox;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.impl.ModalWindowConfig;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.common.view.grid.PacosEditableGrid;
import org.pacos.core.component.filepicker.service.FilePickerPolicyService;
import org.pacos.core.component.security.dto.RoleDTO;
import org.pacos.core.component.security.service.RoleService;
import org.pacos.theme.PacosButtonVariant;
import org.pacos.theme.PacosColor;
import org.pacos.theme.PacosSvgIcon;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

@Component
@Scope("prototype")
public class FilePickerLayout extends SettingPageLayout {

    private static final String INFO = "Control which directories users can browse and select in Pacos file pickers. "
            + "Assign roles to limit a directory to those users; leaving roles empty makes it available to everyone.";
    private static final String PERMIT_ALL_HELP = "Empty role selection = PERMIT_ALL";
    private static final String BTN_DELETE = "Delete";
    private final transient FilePickerPolicyService policyService;
    private final transient List<RoleDTO> availableRoles;
    private final PacosEditableGrid<DraftRoot, UUID> grid;
    private final List<Consumer<Boolean>> stateListeners = new ArrayList<>();
    private transient List<RootSnapshot> baseline = List.of();
    private boolean lastDirty;
    private DesktopWindow owner;
    private transient CompletableFuture<Boolean> pendingClose;
    private boolean disposed;

    public FilePickerLayout(FilePickerPolicyService policyService, RoleService roleService) {
        this.policyService = policyService;
        this.availableRoles = roleService.loadAllRoles().stream().toList();
        setPadding(false);
        setSpacing(true);
        add(new InfoBox(INFO));

        grid = new PacosEditableGrid<>(DraftRoot::id, DraftRoot::new);
        configureGrid();
        loadDraft(policyService.currentRoots());
        add(grid);

        ButtonUtils save = new ButtonUtils("Save", event -> saveConfiguration()).asPrimary();
        ButtonUtils cancel = new ButtonUtils("Cancel", event -> discardConfiguration()).asNeutral();
        HorizontalLayout actions = new HorizontalLayout(save, cancel);
        actions.setJustifyContentMode(JustifyContentMode.END);
        actions.setWidthFull();
        add(actions);
    }

    private void configureGrid() {
        grid.addThemeVariants(GridVariant.LUMO_COLUMN_BORDERS, GridVariant.LUMO_WRAP_CELL_CONTENT);
        grid.setWidthFull();
        grid.setHeight("320px");

        var pathColumn = grid.addColumn(DraftRoot::path)
                .setHeader("Directory").setAutoWidth(true).setFlexGrow(2);
        grid.addColumn(this::roleNames).setHeader("Roles").setAutoWidth(true).setFlexGrow(2);
        grid.addComponentColumn(this::removeButton).setHeader("").setAutoWidth(true).setFlexGrow(0);

        Binder<DraftRoot> binder = new Binder<>(DraftRoot.class);
        FilePickerField path = new FilePickerField();
        path.setAccessRestricted(false);
        path.showOnlyDir(true);
        path.setWidthFull();
        pathColumn.setEditorComponent(path);
        binder.forField(path).asRequired("Directory is required")
                .withValidator(new StringLengthValidator("Maximum length is 4096", 1, 4096))
                .withValidator(this::isDirectory, "Directory does not exist")
                .bind(DraftRoot::path, DraftRoot::setPath);

        MultiSelectComboBox<RoleDTO> roles = new MultiSelectComboBox<>();
        roles.setItems(availableRoles);
        roles.setItemLabelGenerator(RoleDTO::getLabel);
        roles.setPlaceholder("PERMIT_ALL");
        roles.setHelperText(PERMIT_ALL_HELP);
        roles.setWidthFull();
        binder.forField(roles).bind(
                row -> availableRoles.stream().filter(role -> row.roleIds().contains(role.getId()))
                        .collect(Collectors.toSet()),
                (row, selected) -> row.setRoleIds(selected.stream().map(RoleDTO::getId).collect(Collectors.toSet())));
        grid.getColumns().get(1).setEditorComponent(roles);

        grid.configureBufferedEditor(binder);
        grid.installAddRowFooter(pathColumn);
        grid.addMutationListener(event -> publishStateChange());
    }

    private boolean isDirectory(String value) {
        try {
            return value != null && !value.isBlank() && Path.of(value).toFile().isDirectory();
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private String roleNames(DraftRoot root) {
        if (root.roleIds().isEmpty()) {
            return "PERMIT_ALL";
        }
        return availableRoles.stream().filter(role -> root.roleIds().contains(role.getId()))
                .map(RoleDTO::getLabel).sorted(String.CASE_INSENSITIVE_ORDER).collect(Collectors.joining(", "));
    }

    private Button removeButton(DraftRoot root) {
        Button btn = new Button();
        btn.addClickListener(event -> grid.removeRow(root.id()));
        btn.setEnabled(grid.isRowEditable(root));
        btn.setIcon(PacosSvgIcon.TRASH.create(PacosColor.ERROR));
        btn.setTooltipText(BTN_DELETE);
        btn.setAriaLabel(BTN_DELETE);

        btn.addThemeNames(
                PacosButtonVariant.GRID_ACTION.getVariantName(),
                PacosButtonVariant.DANGER.getVariantName()
        );

        return btn;
    }

    private void loadDraft(List<FilePickerRoot> roots) {
        grid.loadRows(roots.stream().map(DraftRoot::from).toList());
        baseline = snapshot();
        lastDirty = false;
    }

    private List<RootSnapshot> snapshot() {
        return grid.rows().stream().map(row -> new RootSnapshot(row.path(), row.roleIds())).toList();
    }

    private List<FilePickerRoot> rootsForSave() {
        return grid.rows().stream().map(row -> new FilePickerRoot(row.path(), row.roleIds())).toList();
    }

    private boolean saveConfiguration() {
        if (!grid.commitPendingEdit()) {
            return false;
        }
        try {
            policyService.save(rootsForSave());
            baseline = snapshot();
            publishStateChange();
            NotificationUtils.success("File-picker access updated");
            return true;
        } catch (RuntimeException error) {
            NotificationUtils.error(error);
            return false;
        }
    }

    private boolean discardConfiguration() {
        grid.getEditor().cancel();
        grid.loadRows(baseline.stream().map(RootSnapshot::toDraft).toList());
        publishStateChange();
        return true;
    }

    @Override
    public boolean hasUnsavedChanges() {
        return grid.getEditor().isOpen() || !snapshot().equals(baseline);
    }

    private void publishStateChange() {
        boolean dirty = hasUnsavedChanges();
        if (dirty != lastDirty) {
            lastDirty = dirty;
            List.copyOf(stateListeners).forEach(listener -> listener.accept(dirty));
        }
    }

    @Override
    public Registration addUnsavedChangesListener(Consumer<Boolean> listener) {
        stateListeners.add(listener);
        listener.accept(hasUnsavedChanges());
        return () -> stateListeners.remove(listener);
    }

    @Override
    public void setWindowOwner(DesktopWindow owner) {
        this.owner = owner;
    }

    @Override
    public boolean supportsSharedCloseDecision() {
        return true;
    }

    @Override
    public boolean canSaveChanges() {
        return !disposed;
    }

    @Override
    public CompletionStage<Boolean> requestPageClose(SettingsCloseDecision decision) {
        if (disposed || decision == null || decision == SettingsCloseDecision.CANCEL) {
            return CompletableFuture.completedFuture(false);
        }
        return CompletableFuture.completedFuture(!hasUnsavedChanges()
                || (decision == SettingsCloseDecision.SAVE ? saveConfiguration() : discardConfiguration()));
    }

    @Override
    public CompletionStage<Boolean> requestPageClose() {
        if (disposed || !hasUnsavedChanges()) {
            return CompletableFuture.completedFuture(true);
        }
        if (pendingClose != null && !pendingClose.isDone()) {
            return pendingClose;
        }
        if (owner == null) {
            return CompletableFuture.completedFuture(false);
        }
        CompletableFuture<Boolean> decision = new CompletableFuture<>();
        AtomicBoolean closingAccepted = new AtomicBoolean();
        pendingClose = decision;
        ModalWindowConfig config = new ModalWindowConfig();
        config.setTitle("Unsaved changes");
        config.setWarning(true);
        config.getWindowState().withWidth(420).withHeight(220).setCancellable(true);
        config.getContent().add(new Paragraph("Save file-picker changes before closing?"));
        ButtonUtils discard = new ButtonUtils("Discard").asNeutral();
        ButtonUtils save = new ButtonUtils("Save and close").asPrimary();
        config.getWindowState().addFooterComponent(discard);
        config.getWindowState().addFooterComponent(save);
        try {
            DesktopWindow dialog = owner.addWindow(config);
            discard.addClickListener(event -> resolveClose(dialog, decision, closingAccepted, this::discardConfiguration));
            save.addClickListener(event -> resolveClose(dialog, decision, closingAccepted, this::saveConfiguration));
            dialog.addOpenedChangeListener(event -> {
                if (!event.isOpened() && !closingAccepted.get()) {
                    decision.complete(false);
                }
            });
            dialog.addDetachListener(event -> {
                if (!closingAccepted.get()) {
                    decision.complete(false);
                }
            });
        } catch (RuntimeException error) {
            decision.completeExceptionally(error);
        }
        return decision;
    }

    private void resolveClose(DesktopWindow dialog, CompletableFuture<Boolean> decision,
                              AtomicBoolean closingAccepted, BooleanSupplier resolve) {
        if (!decision.isDone() && !disposed && resolve.getAsBoolean()) {
            closingAccepted.set(true);
            try {
                dialog.shutDown();
                decision.complete(true);
            } catch (RuntimeException error) {
                decision.completeExceptionally(error);
            } finally {
                closingAccepted.set(false);
            }
        }
    }

    @Override
    public void dispose() {
        disposed = true;
        if (pendingClose != null) {
            pendingClose.complete(false);
        }
        stateListeners.clear();
        owner = null;
    }

    public static String getSearchIndex() {
        return String.join(" ", INFO, PERMIT_ALL_HELP, "directory path role permission access");
    }

    @Override
    public void onShortCutDetected(ShortcutType shortcutType) {
        if (shortcutType.isSave()) {
            saveConfiguration();
        }
    }

    private static final class DraftRoot {
        private final UUID id = UUID.randomUUID();
        private String path = "";
        private Set<Integer> roleIds = Set.of();

        private static DraftRoot from(FilePickerRoot root) {
            DraftRoot draft = new DraftRoot();
            draft.path = root.path();
            draft.roleIds = root.roleIds();
            return draft;
        }

        public UUID id() {
            return id;
        }

        public String path() {
            return path;
        }

        public void setPath(String path) {
            this.path = path;
        }

        public Set<Integer> roleIds() {
            return roleIds;
        }

        public void setRoleIds(Set<Integer> roleIds) {
            this.roleIds = roleIds == null ? Set.of() : Set.copyOf(roleIds);
        }
    }

    private record RootSnapshot(String path, Set<Integer> roleIds) {
        private RootSnapshot {
            roleIds = roleIds == null ? Set.of() : Set.copyOf(roleIds);
        }

        private DraftRoot toDraft() {
            DraftRoot draft = new DraftRoot();
            draft.setPath(path);
            draft.setRoleIds(roleIds);
            return draft;
        }
    }
}
