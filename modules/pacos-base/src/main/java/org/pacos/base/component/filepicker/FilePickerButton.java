package org.pacos.base.component.filepicker;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.icon.VaadinIcon;
import java.nio.file.Path;
import java.util.List;

import org.pacos.base.file.FileInfo;
import org.pacos.theme.PacosButtonVariant;

/**
 * Opens the shared file chooser from a compact, neutral field prefix.
 */
class FilePickerButton extends Button {

    private final transient FileChangeListener<FileInfo> fileListener;
    private final transient List<FileInfo> startPoint;
    private transient Path selectedFile;
    private FilePickerDialog filePickerDialog;
    private boolean showOnlyDirs;
    private boolean accessRestricted = true;

    FilePickerButton(FileChangeListener<FileInfo> fileListener) {
        this(fileListener, null);
    }

    FilePickerButton(FileChangeListener<FileInfo> fileListener, List<FileInfo> rootDirs) {
        this.fileListener = fileListener;
        this.startPoint = rootDirs;
        setIcon(VaadinIcon.FILE_TREE.create());
        addClickListener(e -> openDialog());
        addThemeVariants(ButtonVariant.SMALL, ButtonVariant.LUMO_ICON, ButtonVariant.LUMO_TERTIARY);
        addClassName("pacos-file-picker-button");
        setAriaLabel("Choose a file");
        addThemeName(PacosButtonVariant.NEUTRAL.getVariantName());
    }

    void openDialog() {
        if (filePickerDialog == null) {
            List<FileInfo> roots = accessRestricted
                    ? RootDirsLoader.getRootDirLocation(startPoint)
                    : RootDirsLoader.getUnrestrictedRootDirLocation(startPoint);
            filePickerDialog = new FilePickerDialog(roots, showOnlyDirs, null, accessRestricted);
            filePickerDialog.bindToOwner(this);
            filePickerDialog.addValueChangeListener(fileListener);
            filePickerDialog.addValueChangeListener(e -> setSelectedFile(e.getFile().toPath()));
        }
        filePickerDialog.setSelectedFile(selectedFile);
        filePickerDialog.open();
    }

    /**
     * Whether file picker should display only directories
     */
    void showOnlyDirs(boolean showOnlyDirs) {
        this.showOnlyDirs = showOnlyDirs;
    }

    void setAccessRestricted(boolean accessRestricted) {
        this.accessRestricted = accessRestricted;
    }

    void setSelectedFile(Path path) {
        this.selectedFile = path;
    }


    public Path getSelectedFile() {
        return selectedFile;
    }

    public boolean isShowOnlyDirs() {
        return showOnlyDirs;
    }

}
