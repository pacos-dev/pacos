package org.pacos.base.component.filepicker;

import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FilePickerRootTest {

    @Test
    void normalizesPathAndDefaultsToPermitAll() {
        FilePickerRoot root = new FilePickerRoot("./target/../target", FilePickerAccess.PERMIT_ALL);

        assertEquals(Path.of("target").toAbsolutePath().normalize(), root.normalizedPath());
        assertTrue(root.isPermittedFor(Set.of(), false));
    }

    @Test
    void restrictedRootRequiresMatchingRoleUnlessUserIsAdmin() {
        FilePickerRoot root = new FilePickerRoot("/tmp", Set.of(7, 8));

        assertFalse(root.isPermittedFor(Set.of(1), false));
        assertTrue(root.isPermittedFor(Set.of(8), false));
        assertTrue(root.isPermittedFor(Set.of(), true));
    }

    @Test
    void invalidRootDefinitionIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new FilePickerRoot(" ", FilePickerAccess.PERMIT_ALL));
        assertThrows(IllegalArgumentException.class,
                () -> new FilePickerRoot("/tmp", (FilePickerAccess) null));
    }
}
