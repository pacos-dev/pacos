package org.pacos.base.component.filepicker;

import com.vaadin.flow.data.provider.hierarchy.AbstractBackEndHierarchicalDataProvider;
import com.vaadin.flow.data.provider.hierarchy.HierarchicalQuery;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.pacos.base.file.FileInfo;

public class FilePickerDataProvider extends AbstractBackEndHierarchicalDataProvider<FilePickerRow, Long> {

    private final Set<FilePickerRow> rootDirs;
    private final boolean displayOnlyDir;
    private final Set<String> allowedExtensions;
    private final boolean accessRestricted;

    public FilePickerDataProvider(List<FileInfo> rootDir, boolean displayOnlyDir,Set<String> allowedExtensions) {
        this(rootDir, displayOnlyDir, allowedExtensions, true);
    }

    public FilePickerDataProvider(List<FileInfo> rootDir, boolean displayOnlyDir,
                                  Set<String> allowedExtensions, boolean accessRestricted) {
        this.rootDirs = rootDir.stream()
                .filter(Objects::nonNull)
                .map(FilePickerRow::new)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        this.displayOnlyDir = displayOnlyDir;
        this.allowedExtensions = allowedExtensions;
        this.accessRestricted = accessRestricted;
    }

    @Override
    protected Stream<FilePickerRow> fetchChildrenFromBackEnd(HierarchicalQuery<FilePickerRow, Long> query) {
        return children(query.getParent())
                .skip(query.getOffset())
                .limit(query.getLimit());
    }

    private Stream<FilePickerRow> children(FilePickerRow parent) {
        return parent == null ? rootDirs.stream()
                : parent.getChild().filter(row -> !accessRestricted || row.fileInfo().getFile() == null
                        || RootDirsLoader.isAllowed(row.fileInfo().getFile().toPath()))
                .filter(this::isToDisplay);
    }

    int[] getIndexPath(Path path) {
        Path target = path.toAbsolutePath().normalize();
        List<Integer> indexes = new ArrayList<>();
        FilePickerRow parent = null;
        while (true) {
            List<FilePickerRow> rows = children(parent).toList();
            int index = -1;
            for (int i = 0; i < rows.size(); i++) {
                Path candidate = rows.get(i).fileInfo().getFile().toPath().toAbsolutePath().normalize();
                if (target.startsWith(candidate)
                        && (index < 0 || candidate.getNameCount() > rows.get(index).fileInfo()
                        .getFile().toPath().toAbsolutePath().normalize().getNameCount())) {
                    index = i;
                }
            }
            if (index < 0) {
                return new int[0];
            }
            indexes.add(index);
            parent = rows.get(index);
            if (target.equals(parent.fileInfo().getFile().toPath().toAbsolutePath().normalize())) {
                return indexes.stream().mapToInt(Integer::intValue).toArray();
            }
        }
    }

    @Override
    public int getChildCount(HierarchicalQuery<FilePickerRow, Long> hierarchicalQuery) {
        if (hierarchicalQuery.getParentOptional().isEmpty()) {
            return rootDirs.size();
        }
        return getChildCount(hierarchicalQuery.getParent());
    }


    @Override
    public boolean hasChildren(FilePickerRow fileInfo) {
        return getChildCount(fileInfo) > 0;
    }

    private int getChildCount(FilePickerRow parent) {
        return parent == null ? 0 : (int) parent.getChild()
                .filter(row -> !accessRestricted || row.fileInfo().getFile() == null
                        || RootDirsLoader.isAllowed(row.fileInfo().getFile().toPath()))
                .filter(this::isToDisplay)
                .count();
    }

    boolean isAccessRestricted() {
        return accessRestricted;
    }

    private boolean isToDisplay(FilePickerRow e) {
        if (displayOnlyDir) {
            return e.isDirectory();
        }
        if(e.isDirectory()) {
            return true;
        }
        if(allowedExtensions == null){
            return true;
        }
        return !e.getName().isEmpty() &&
                e.getName().contains(".") &&
                allowedExtensions.contains(e.getName().substring(e.getName().lastIndexOf('.')));
    }

}
