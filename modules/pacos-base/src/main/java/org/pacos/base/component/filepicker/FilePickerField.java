package org.pacos.base.component.filepicker;

import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import java.io.File;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import org.pacos.theme.PacosColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This component creates a text field with a button. After button click, modal window with explorer is displayed,
 * and user is able to choose a file. After confirmation, file name is displayed in text field.
 */
@SuppressWarnings("java:S110") // Extending Vaadin TextField is required to retain native field behavior.
public class FilePickerField extends TextField {

    private final FilePickerButton filePicker;
    private static final Logger LOG = LoggerFactory.getLogger(FilePickerField.class);
    private boolean accessRestricted = true;

    public FilePickerField() {
        this.filePicker = new FilePickerButton(e -> setValue(e.getFile().getAbsolutePath()));
        addClassName("pacos-file-picker-field");
        addToPrefix(filePicker);
        setPlaceholder("pick a file or enter path");
        setValueChangeMode(ValueChangeMode.EAGER);
        addValueChangeListener(e -> setValue(e.getValue()));
    }

    @Override
    public void setValue(String value) {
        super.setValue(value);
        boolean allowed = value.isEmpty() || isAllowedPath(value);
        setInvalid(!allowed);
        setErrorMessage(allowed ? null : "The selected path is not allowed");
        if (!value.isEmpty()) {
            try {
                filePicker.setSelectedFile(Path.of(value));
            } catch (InvalidPathException e) {
                LOG.error("Invalid path: {}", value);
            }
        }
        if (!value.isEmpty() && (!new File(value).exists() || !allowed)) {
            Icon icon = VaadinIcon.EXCLAMATION_CIRCLE.create();
            icon.setColor(PacosColor.ERROR.getColor());
            icon.getTooltip().setText("This file does not exists");
            setSuffixComponent(icon);
        } else {
            setSuffixComponent(null);
        }
    }

    @Override
    public String getValue() {
        String value = super.getValue();
        return value.isBlank() || isAllowedPath(value) ? value : "";
    }

    /** Can be used by forms that persist the field without a Binder. */
    public boolean isAllowedPath() {
        String value = super.getValue();
        return !accessRestricted || value.isBlank() || isAllowedPath(value);
    }

    /** Allows trusted administrative forms to browse the complete local filesystem. */
    public void setAccessRestricted(boolean accessRestricted) {
        this.accessRestricted = accessRestricted;
        filePicker.setAccessRestricted(accessRestricted);
    }

    private boolean isAllowedPath(String value) {
        if (!accessRestricted) {
            return true;
        }
        try {
            return RootDirsLoader.isAllowed(Path.of(value));
        } catch (InvalidPathException e) {
            return false;
        }
    }

    public void showOnlyDir(boolean showDir) {
        filePicker.showOnlyDirs(showDir);
    }

}
