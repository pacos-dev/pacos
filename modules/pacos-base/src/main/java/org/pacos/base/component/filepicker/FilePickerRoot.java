package org.pacos.base.component.filepicker;

import java.io.Serializable;
import java.nio.file.Path;
import java.util.Set;

/** A persisted file-picker root rule. */
public record FilePickerRoot(String path, FilePickerAccess access, Set<Integer> roleIds) implements Serializable {

    public FilePickerRoot(String path, FilePickerAccess access) {
        this(path, access, Set.of());
    }

    public FilePickerRoot {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("File-picker root path cannot be empty");
        }
        if (access == null) {
            throw new IllegalArgumentException("File-picker root access cannot be null");
        }
        roleIds = roleIds == null ? Set.of() : Set.copyOf(roleIds);
        path = Path.of(path).toAbsolutePath().normalize().toString();
    }

    public FilePickerRoot(String path, Set<Integer> roleIds) {
        this(path, roleIds == null || roleIds.isEmpty() ? FilePickerAccess.PERMIT_ALL : FilePickerAccess.RESTRICTED,
                roleIds);
    }

    public Path normalizedPath() {
        return Path.of(path).toAbsolutePath().normalize();
    }

    public boolean isPermittedFor(Set<Integer> currentRoles, boolean admin) {
        return roleIds.isEmpty() || admin || roleIds.stream().anyMatch(currentRoles::contains);
    }
}
