package org.pacos.core.component.filepicker;

import java.io.Serializable;
import java.util.List;

import org.pacos.base.component.filepicker.FilePickerRoot;

/** Persisted application-wide file-picker ACL. */
public record FilePickerPolicy(List<FilePickerRoot> roots) implements Serializable {
    public FilePickerPolicy {
        roots = roots == null ? List.of() : List.copyOf(roots);
    }
}
