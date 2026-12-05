package org.pacos.base.component.filepicker;

import java.nio.file.Path;
import java.util.Set;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.pacos.base.mock.VaadinMock;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class FilePickerButtonTest {

    @Test
    void whenInitializeObjectThenNoException() {
        assertDoesNotThrow(() -> new FilePickerButton(e -> {
        }));
    }

    @Test
    void whenCreatePickerButtonThenUseNeutralCompactIconVariant() {
        var button = new FilePickerButton(event -> {});

        assertTrue(button.getThemeNames().containsAll(Set.of("neutral", "small", "icon", "tertiary")));
        assertTrue(button.getClassNames().contains("pacos-file-picker-button"));
        assertEquals("Choose a file", button.getElement().getAttribute("aria-label"));
    }

    @Test
    void whenOpenDialogThenAddWindowToUi() {
        VaadinMock.mockSystem();
        doNothing().when(UI.getCurrent()).add(any(Component.class));
        var captor = ArgumentCaptor.forClass(FilePickerDialog.class);

        new FilePickerButton(e -> {
        }).openDialog();

        verify(UI.getCurrent()).add(captor.capture());
    }

    @Test
    void whenOpenDialogTwiceThenAddWindowToUITheSameModal() {
        VaadinMock.mockSystem();
        doNothing().when(UI.getCurrent()).add(any(Component.class));
        var captor = ArgumentCaptor.forClass(FilePickerDialog.class);

        FilePickerButton filePickerButton = new FilePickerButton(e -> {
        });
        filePickerButton.openDialog();
        filePickerButton.openDialog();

        verify(UI.getCurrent(), times(2)).add(captor.capture());
        assertEquals(captor.getAllValues().get(0), captor.getAllValues().get(1));
    }

    @Test
    void whenSetOnlyDirThenReturnTrue() {
        FilePickerButton fb = new FilePickerButton(e -> {
        });

        fb.showOnlyDirs(true);

        assertTrue(fb.isShowOnlyDirs());
    }

    @Test
    void whenSetSelectedFileThenReturnFile() {
        FilePickerButton fb = new FilePickerButton(e -> {
        });
        Path test = Path.of("test");

        fb.setSelectedFile(test);

        assertEquals(test, fb.getSelectedFile());
    }

}