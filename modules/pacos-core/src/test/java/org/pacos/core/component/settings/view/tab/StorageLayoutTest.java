package org.pacos.core.component.settings.view.tab;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.progressbar.ProgressBar;
import com.vaadin.flow.function.SerializableRunnable;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import org.config.VaadinMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.pacos.core.system.service.StorageCleanupService;
import org.pacos.core.system.service.StorageInfoService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

class StorageLayoutTest {

    private final StorageInfoService service = mock(StorageInfoService.class);
    private StorageLayout layout;

    @BeforeEach
    void setUp() {
        VaadinMock.mockSystem();
        UI ui = UI.getCurrent();
        doAnswer(invocation -> (SerializableRunnable) invocation.getArgument(0))
                .when(ui).accessLater(any(SerializableRunnable.class), any(SerializableRunnable.class));
        layout = spy(new StorageLayout(mock(StorageCleanupService.class), service));
        doReturn(Optional.of(ui)).when(layout).getUI();
    }

    @Test
    void whenCallRefreshVolumesThenRenderUsedCapacityAndPaths() {
        when(service.inspect()).thenReturn(CompletableFuture.completedFuture(List.of(
                new StorageInfoService.Volume("Data", "ext4", 100, 25, List.of("/mnt/data", "/data")),
                new StorageInfoService.Volume("Unknown", "", 0, 0, List.of("/missing")))));

        layout.refreshVolumes();

        assertEquals(2, volumes().getChildren().count());
        var first = (Div) volumes().getChildren().findFirst().orElseThrow();
        assertTrue(text(first).contains("Data"));
        assertTrue(text(first).contains("ext4"));
        assertTrue(text(first).contains("/mnt/data"));
        assertTrue(text(first).contains("/data"));
        assertTrue(text(first).contains("25 B available"));
        assertTrue(text(first).contains("100 B capacity"));
        assertEquals(0.75, first.getChildren().filter(ProgressBar.class::isInstance)
                .map(ProgressBar.class::cast).findFirst().orElseThrow().getValue());
        assertTrue(text((Div) volumes().getChildren().skip(1).findFirst().orElseThrow()).contains("/missing"));
    }

    @Test
    void whenCallRefreshVolumesWithFailedInspectionThenDisplayUnavailable() {
        when(service.inspect()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));

        layout.refreshVolumes();

        assertTrue(text(volumes()).contains("Storage capacity unavailable"));
    }

    @Test
    void whenCallRefreshVolumesWithPendingInspectionThenDisplayLoading() {
        when(service.inspect()).thenReturn(new CompletableFuture<>());

        layout.refreshVolumes();

        assertTrue(text(volumes()).contains("Reading storage capacity"));
    }

    @Test
    void whenCallRefreshVolumesAfterDetachThenIgnoreLateResults() {
        var pending = new CompletableFuture<List<StorageInfoService.Volume>>();
        when(service.inspect()).thenReturn(pending);

        layout.refreshVolumes();
        doReturn(Optional.empty()).when(layout).getUI();
        pending.complete(List.of(new StorageInfoService.Volume("Data", "ext4", 100, 20, List.of("/data"))));

        assertTrue(text(volumes()).contains("Reading storage capacity"));
        assertFalse(text(volumes()).contains("Data"));
    }

    @Test
    void whenCallRefreshVolumesWithoutUiThenAvoidInspection() {
        doReturn(Optional.empty()).when(layout).getUI();

        layout.refreshVolumes();

        assertEquals(0, volumes().getChildren().count());
    }

    private Div volumes() {
        return layout.getChildren().filter(Div.class::isInstance).map(Div.class::cast)
                .filter(component -> component.getClassNames().contains("storage-volumes")).findFirst().orElseThrow();
    }

    private String text(com.vaadin.flow.component.Component component) {
        return component.getElement().getTextRecursively();
    }
}
