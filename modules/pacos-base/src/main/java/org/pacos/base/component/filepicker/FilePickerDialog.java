package org.pacos.base.component.filepicker;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.dialog.DialogVariant;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.treegrid.TreeGrid;
import com.vaadin.flow.data.selection.SelectionEvent;
import com.vaadin.flow.shared.Registration;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.pacos.base.component.NoContent;
import org.pacos.base.component.icon.PacosIcon;
import org.pacos.base.exception.PacosException;
import org.pacos.base.file.FileInfo;
import org.pacos.base.window.DialogJS;
import org.pacos.theme.PacosButtonVariant;

public class FilePickerDialog extends Dialog {

    private final TreeGrid<FilePickerRow> fileGrid;
    private final FilePickerDataProvider dataProvider;
    private FilePickerRow selectedItem;

    private final List<FileChangeListener<FileInfo>> valueChangeListeners = new ArrayList<>();

    public FilePickerDialog() {
        this(RootDirsLoader.getRootDirLocation(null), false, null);
    }

    public FilePickerDialog(boolean displayOnlyDir, Set<String> allowedExtension) {
        this(RootDirsLoader.getRootDirLocation(null), displayOnlyDir, allowedExtension);
    }

    /**
     * @param allowedExtension Set of string eg: ".txt",".zip",".log"
     */
    public FilePickerDialog(List<FileInfo> rootDirs, boolean displayOnlyDir, Set<String> allowedExtension) {
        this(rootDirs, displayOnlyDir, allowedExtension, true);
    }

    FilePickerDialog(List<FileInfo> rootDirs, boolean displayOnlyDir, Set<String> allowedExtension,
                     boolean accessRestricted) {
        super();

        if (rootDirs == null) {
            throw new PacosException("Root dirs not configured");
        }
        addThemeVariants(DialogVariant.LUMO_NO_PADDING);
        addThemeName("app-dialog");
        addClassName("app-window");

        setWidth(450, Unit.PIXELS);
        setHeight(620, Unit.PIXELS);
        setDraggable(true);
        setResizable(true);
        setModality(ModalityMode.STRICT);
        setCloseOnOutsideClick(true);

        getHeader().removeAll();
        Span label = new Span("Choose a file....");
        label.setClassName("no-select");
        label.addClassName("header-label");
        getHeader().add(label);

        List<FileInfo> safeRootDirs = rootDirs.stream()
                .filter(Objects::nonNull)
                .filter(root -> root.getFile() != null && root.getFile().exists())
                .toList();
        safeRootDirs = RootDirsLoader.collapseNestedRoots(safeRootDirs);

        this.fileGrid = new TreeGrid<>();
        this.fileGrid.setSizeFull();
        fileGrid.addThemeVariants(GridVariant.LUMO_NO_BORDER);
        fileGrid.addThemeVariants(GridVariant.LUMO_NO_ROW_BORDERS);

        fileGrid.addComponentHierarchyColumn(FilePickerRow::getLabel);
        dataProvider = new FilePickerDataProvider(safeRootDirs, displayOnlyDir, allowedExtension, accessRestricted);
        fileGrid.setDataProvider(dataProvider);
        fileGrid.addSelectionListener(this::selectionListenerEvent);
        fileGrid.addItemClickListener(event -> fileGrid.select(event.getItem()));

        if (safeRootDirs.isEmpty()) {
            add(new NoContent(new Image(PacosIcon.ALERT.getUrl(), "No access"),
                    "No directories available",
                    "You do not have permission to access any directory. Contact your administrator."));
        } else {
            add(fileGrid);
        }
        if (allowedExtension != null && !allowedExtension.isEmpty()) {
            getFooter().add("Extension: " + String.join(", ", allowedExtension));
        }
        for (FileInfo root : safeRootDirs) {
            fileGrid.expand(new FilePickerRow(root));
        }
        Button cancel = new Button("Cancel", e -> close());
        cancel.addThemeName(PacosButtonVariant.NEUTRAL.getVariantName());
        Button ok = new Button("Ok", e -> okButtonClickEvent());
        ok.addThemeVariants(ButtonVariant.PRIMARY);
        getFooter().add(cancel, ok);
        addOpenedChangeListener(event -> {
            if (!event.isOpened()) {
                getElement().removeFromParent();
            }
        });

    }

    private void okButtonClickEvent() {
        try {
            if (selectedItem != null) {
                List.copyOf(valueChangeListeners).forEach(listener -> listener.valueEvent(selectedItem.fileInfo()));
            }
        } finally {
            close();
        }
    }

    private void selectionListenerEvent(SelectionEvent<Grid<FilePickerRow>, FilePickerRow> e) {
        Optional<FilePickerRow> selectedFileOpt = e.getFirstSelectedItem();
        if (selectedFileOpt.isPresent()) {
            selectedItem = selectedFileOpt.get();
        } else if (selectedItem != null) {
            fileGrid.select(selectedItem);
        }
    }

    public void addValueChangeListener(FileChangeListener<FileInfo> valueChangeListener) {
        this.valueChangeListeners.add(valueChangeListener);
    }

    /**
     * Closes this reusable picker when its owner detaches. The binding persists
     * across picker openings until the returned registration is removed.
     * @param owner component owning the picker
     * @return registration for removing the ownership binding
     */
    public Registration bindToOwner(Component owner) {
        return owner.addDetachListener(event -> close());
    }

    /**
     * Registers a selection callback with an explicit removal handle.
     * @param listener callback invoked after file selection
     * @return registration for removing the callback
     */
    public Registration registerValueChangeListener(FileChangeListener<FileInfo> listener) {
        addValueChangeListener(Objects.requireNonNull(listener));
        return Registration.once(() -> valueChangeListeners.remove(listener));
    }

    void setSelectedFile(Path path) {
        if (path != null && path.toFile().exists()) {
            path = path.toAbsolutePath().normalize();
            if (dataProvider.isAccessRestricted() && !RootDirsLoader.isAllowed(path)) {
                return;
            }
            if (dataProvider.getIndexPath(path).length == 0) {
                return;
            }
            Path cursor = path;
            while (cursor != null) {
                cursor = cursor.getParent();
                if (cursor != null) {
                    FilePickerRow row = new FilePickerRow(FileInfo.of(cursor));
                    fileGrid.expand(row);
                }
            }
            FilePickerRow row = new FilePickerRow(FileInfo.of(path));
            fileGrid.select(row);
        }
    }

    @Override
    public void open() {
        if (getParent().isEmpty()) {
            UI.getCurrent().add(this);
        }
        super.open();
        DialogJS.moveToFront(this);
        if (selectedItem != null) {
            int[] indexPath = dataProvider.getIndexPath(selectedItem.fileInfo().getFile().toPath());
            if (indexPath.length > 0) {
                fileGrid.scrollToIndex(indexPath);
            }
        }
    }

}
