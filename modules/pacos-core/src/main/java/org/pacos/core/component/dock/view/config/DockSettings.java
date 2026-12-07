package org.pacos.core.component.dock.view.config;

import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Hr;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;

import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.shared.Registration;
import org.pacos.base.window.DesktopWindow;
import org.pacos.base.window.config.impl.ModalWindowConfig;

import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.CheckboxUtils;
import org.pacos.base.utils.component.DivUtils;
import org.pacos.base.utils.component.ImageUtils;
import org.pacos.base.utils.component.InfoBox;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.config.WindowConfig;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.plugin.manager.PluginResource;
import org.pacos.core.component.registry.proxy.RegistryProxy;
import org.pacos.core.component.registry.service.RegistryName;

/**
 * Dock setting panel displayed on Settings window
 */
public class DockSettings extends SettingPageLayout {

    private static final String DESCRIPTION =
            "Selected applications and modules will be pinned to the dock by default for new user accounts.";
    private final transient RegistryProxy registryProxy;
    protected final DivUtils appIconContent;
    private final Set<String> activatorConfiguration = new LinkedHashSet<>();
    private List<String> baseline;
    private final List<Consumer<Boolean>> stateListeners = new ArrayList<>();
    private final Map<String, List<CheckboxUtils>> checkboxes = new LinkedHashMap<>();
    private DesktopWindow owner;
    private transient CompletableFuture<Boolean> pendingClose;
    @SuppressWarnings("java:S1450") // Shared with value-change callbacks during restoration.
    private boolean restoring;
    @SuppressWarnings("java:S1450") // Shared with dialog close callbacks during accepted closure.
    private boolean closingAccepted;
    private boolean disposed;

    public DockSettings(RegistryProxy registryProxy) {
        this.registryProxy = registryProxy;
        add(new InfoBox(DESCRIPTION));
        this.appIconContent = new DivUtils();
        add(appIconContent);

        Optional<ActivatorConfig> config = registryProxy
                .readRegistry(RegistryName.DEFAULT_DOCK_CONFIG, ActivatorConfig.class);
        config.ifPresent(activatorConfig -> activatorConfiguration.addAll(activatorConfig.activators()));
        baseline = List.copyOf(activatorConfiguration);

        for (WindowConfig moduleConfig : PluginResource.getAllWindowConfig().stream().filter(WindowConfig::isApplication).toList()) {
            final CheckboxUtils checkbox = new CheckboxUtils(moduleConfig.title());
            appIconContent.withComponents(createIconWithCheckbox(moduleConfig, checkbox));
            final String activatorName = moduleConfig.activatorClass().getSimpleName();
            checkbox.getStyle().setPaddingLeft("10px");
            checkbox.setValue(activatorConfiguration.contains(activatorName));
            checkboxes.computeIfAbsent(activatorName, key -> new ArrayList<>()).add(checkbox);
            checkbox.addValueChangeListener(e -> {
                if (restoring || disposed) {
                    return;
                }
                boolean previous = hasUnsavedChanges();
                if (Boolean.TRUE.equals(e.getValue())) {
                    activatorConfiguration.add(activatorName);
                } else {
                    activatorConfiguration.remove(activatorName);
                }
                publishStateChange(previous);
            });
        }
        add(new Hr());
        add(new ButtonUtils("Save configuration", e -> saveConfiguration()).withVariants(ButtonVariant.PRIMARY));
    }

    private static DivUtils createIconWithCheckbox(WindowConfig moduleConfig, CheckboxUtils checkbox) {
        return new DivUtils().withStyle("display", "inline-block")
                .withStyle("width", "300px")
                .withComponents(
                        new ImageUtils(moduleConfig.icon(), moduleConfig.title()).withStyle("float", "left")
                                .withWidth(30)
                                .withHeight(30),
                        checkbox
                                .withStyle("float", "left").withStyle("margin-top", "10px"));
    }

    @Override
    public boolean hasUnsavedChanges() {
        return !activatorConfiguration.equals(Set.copyOf(baseline));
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
        var decision = new CompletableFuture<Boolean>();
        pendingClose = decision;
        ModalWindowConfig config = new ModalWindowConfig();
        config.setTitle("Unsaved changes");
        config.setWarning(true);
        config.getWindowState().withWidth(420).withHeight(220).setCancellable(true);
        config.getContent().add(new Paragraph("Save changes to the default dock configuration before closing?"));
        var discard = new ButtonUtils("Discard").asNeutral();
        var save = new ButtonUtils("Save and close").asPrimary();
        config.getWindowState().addFooterComponent(discard);
        config.getWindowState().addFooterComponent(save);
        try {
            DesktopWindow dialog = owner.addWindow(config);
            discard.addClickListener(event -> resolveClose(dialog, decision, this::discardConfiguration));
            save.addClickListener(event -> resolveClose(dialog, decision, this::saveConfiguration));
            dialog.addOpenedChangeListener(event -> {
                if (!event.isOpened() && !closingAccepted) {
                    decision.complete(false);
                }
            });
            dialog.addDetachListener(event -> {
                if (!closingAccepted) {
                    decision.complete(false);
                }
            });
        } catch (RuntimeException error) {
            decision.completeExceptionally(error);
        }
        return decision;
    }

    private void resolveClose(DesktopWindow dialog, CompletableFuture<Boolean> decision,
            BooleanSupplier resolve) {
        if (!decision.isDone() && !disposed && resolve.getAsBoolean()) {
            // Complete after closing the managed child; dismissal listeners must not reject an accepted decision.
            closingAccepted = true;
            try {
                dialog.shutDown();
                decision.complete(true);
            } catch (RuntimeException error) {
                decision.completeExceptionally(error);
            } finally {
                closingAccepted = false;
            }
        }
    }

    private boolean saveConfiguration() {
        boolean previous = hasUnsavedChanges();
        List<String> saved = List.copyOf(activatorConfiguration);
        try {
            registryProxy.saveRegistry(RegistryName.DEFAULT_DOCK_CONFIG, new ActivatorConfig(saved));
        } catch (RuntimeException error) {
            NotificationUtils.error(error);
            return false;
        }
        baseline = saved;
        publishStateChange(previous);
        NotificationUtils.success("Saved");
        return true;
    }

    private boolean discardConfiguration() {
        boolean previous = hasUnsavedChanges();
        activatorConfiguration.clear();
        activatorConfiguration.addAll(baseline);
        restoring = true;
        try {
            checkboxes.forEach((key, controls) -> controls.forEach(
                    checkbox -> checkbox.setValue(activatorConfiguration.contains(key))));
        } finally {
            restoring = false;
        }
        publishStateChange(previous);
        return true;
    }

    private void publishStateChange(boolean previous) {
        boolean modified = hasUnsavedChanges();
        if (previous != modified) {
            List.copyOf(stateListeners).forEach(listener -> listener.accept(modified));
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
        return DESCRIPTION;
    }

    @Override
    public void onShortCutDetected(ShortcutType shortcutType) {
        if (shortcutType.isSave()) {
            saveConfiguration();
        }
    }
}
