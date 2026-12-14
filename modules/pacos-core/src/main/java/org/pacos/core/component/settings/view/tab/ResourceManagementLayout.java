package org.pacos.core.component.settings.view.tab;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.shared.Registration;
import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.component.setting.SettingsCloseDecision;
import org.pacos.base.component.tab.EditorTabLimit;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.InfoBox;
import org.pacos.base.utils.notification.NotificationUtils;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.settings.service.ResourceManagementService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Administrator settings for workspace resource limits. */
public class ResourceManagementLayout extends SettingPageLayout {

    private static final Logger LOG = LoggerFactory.getLogger(ResourceManagementLayout.class);
    private static final String INFO = "Configure resource limits to maintain system performance and stability.";
    private static final String LIMIT_LABEL = "Maximum open tabs";
    private static final String HELP = "Maximum open tabs per editor workspace. Unmodified tabs are closed "
            + "when opening new documents. Unsaved changes are preserved. Restoring tabs is not limited.";

    private final transient ResourceManagementService service;
    private final IntegerField maximumOpenTabs = new IntegerField(LIMIT_LABEL);
    private final List<Consumer<Boolean>> stateListeners = new ArrayList<>();
    private int baseline;
    private boolean disposed;

    public ResourceManagementLayout(ResourceManagementService service) {
        this.service = service;
        baseline = service.maximumOpenTabs();
        setPadding(false);
        add(new InfoBox(INFO), new H4("Editor tabs"));
        maximumOpenTabs.addThemeName("small");
        maximumOpenTabs.setMin(EditorTabLimit.MIN);
        maximumOpenTabs.setMax(EditorTabLimit.MAX);
        maximumOpenTabs.setStepButtonsVisible(true);
        maximumOpenTabs.setRequiredIndicatorVisible(true);
        maximumOpenTabs.setHelperText(HELP);
        maximumOpenTabs.setMaxWidth("600px");
        maximumOpenTabs.setWidthFull();
        maximumOpenTabs.setValue(baseline);
        maximumOpenTabs.addValueChangeListener(event -> publishState());
        add(maximumOpenTabs);

        ButtonUtils save = new ButtonUtils("Save", event -> saveConfiguration()).asPrimary();
        ButtonUtils cancel = new ButtonUtils("Cancel", event -> discardConfiguration()).asNeutral();
        HorizontalLayout actions = new HorizontalLayout(save, cancel);
        actions.setWidthFull();
        actions.setJustifyContentMode(JustifyContentMode.END);
        add(actions);
    }

    boolean saveConfiguration() {
        Integer limit = maximumOpenTabs.getValue();
        if (disposed) {
            return false;
        }
        if (limit == null || !EditorTabLimit.isValid(limit)) {
            maximumOpenTabs.setInvalid(true);
            maximumOpenTabs.setErrorMessage("Enter a value between 1 and 100.");
            return false;
        }
        try {
            service.saveMaximumOpenTabs(limit);
            baseline = limit;
            maximumOpenTabs.setInvalid(false);
            publishState();
            NotificationUtils.success("Resource limits updated");
            return true;
        } catch (RuntimeException exception) {
            LOG.warn("Could not save resource limits", exception);
            NotificationUtils.error("Could not save resource limits");
            return false;
        }
    }

    private boolean discardConfiguration() {
        if (disposed) {
            return false;
        }
        maximumOpenTabs.setValue(baseline);
        maximumOpenTabs.setInvalid(false);
        return true;
    }

    @Override
    public boolean hasUnsavedChanges() {
        return !Objects.equals(maximumOpenTabs.getValue(), baseline);
    }

    @Override
    public Registration addUnsavedChangesListener(Consumer<Boolean> listener) {
        stateListeners.add(listener);
        listener.accept(hasUnsavedChanges());
        return () -> stateListeners.remove(listener);
    }

    private void publishState() {
        List.copyOf(stateListeners).forEach(listener -> listener.accept(hasUnsavedChanges()));
    }

    @Override
    public boolean supportsSharedCloseDecision() {
        return true;
    }

    @Override
    public boolean canSaveChanges() {
        Integer value = maximumOpenTabs.getValue();
        return !disposed && value != null && EditorTabLimit.isValid(value);
    }

    @Override
    public CompletionStage<Boolean> requestPageClose() {
        if (!disposed && hasUnsavedChanges()) {
            NotificationUtils.info("Save or cancel resource management changes before closing Settings.");
            return CompletableFuture.completedFuture(false);
        }
        return CompletableFuture.completedFuture(true);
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
    public void onShortCutDetected(ShortcutType shortcutType) {
        if (shortcutType.isSave()) {
            saveConfiguration();
        }
    }

    @Override
    public void dispose() {
        disposed = true;
        stateListeners.clear();
    }

    public static String getSearchIndex() {
        return String.join(" ", INFO, LIMIT_LABEL, HELP, "retention LRU memory");
    }
}
