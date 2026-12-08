package org.pacos.core.component.filepicker;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.pacos.base.component.filepicker.FilePickerAccess;
import org.pacos.base.component.filepicker.FilePickerRoot;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FilePickerPolicyTest {

    @Test
    void nullRootsAreStoredAsEmptyList() {
        assertEquals(List.of(), new FilePickerPolicy(null).roots());
    }

    @Test
    void rootsAreCopiedWhenPolicyIsCreated() {
        FilePickerRoot root = new FilePickerRoot("/tmp", FilePickerAccess.PERMIT_ALL);
        assertEquals(List.of(root), new FilePickerPolicy(List.of(root)).roots());
    }
}
