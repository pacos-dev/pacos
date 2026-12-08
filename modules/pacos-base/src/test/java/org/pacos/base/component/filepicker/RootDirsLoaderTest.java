package org.pacos.base.component.filepicker;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.pacos.base.file.FileInfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class RootDirsLoaderTest {

    @TempDir
    private Path tempDir;

    @AfterEach
    void clearConfiguration() {
        RootDirsLoader.configure(List.of());
    }

    @Test
    void whenFilePathIsNullThenReturnsRootFiles() {
        File mockRoot1 = mock(File.class);
        File mockRoot2 = mock(File.class);
        File[] mockRoots = {mockRoot1, mockRoot2};

        try (MockedStatic<File> fileMock = mockStatic(File.class);
             MockedStatic<FileInfo> fileInfoMock = mockStatic(FileInfo.class)) {
            fileMock.when(File::listRoots).thenReturn(mockRoots);

            when(mockRoot1.exists()).thenReturn(true);
            when(mockRoot2.exists()).thenReturn(true);

            FileInfo mockFileInfo1 = mock(FileInfo.class);
            FileInfo mockFileInfo2 = mock(FileInfo.class);

            fileInfoMock.when(() -> FileInfo.of(mockRoot1)).thenReturn(mockFileInfo1);
            fileInfoMock.when(() -> FileInfo.of(mockRoot2)).thenReturn(mockFileInfo2);

            List<FileInfo> results = RootDirsLoader.getRootDirLocation(null);

            assertEquals(2, results.size());
            assertTrue(results.contains(mockFileInfo1));
            assertTrue(results.contains(mockFileInfo2));
        }
    }

    @Test
    void whenFilePathIsNotNullAndFileExistsThenReturnsFilteredList() {
        File mockFile1 = mock(File.class);
        File mockFile2 = mock(File.class);

        when(mockFile1.exists()).thenReturn(true);
        when(mockFile2.exists()).thenReturn(false);

        FileInfo fileInfo1 = mock(FileInfo.class);
        FileInfo fileInfo2 = mock(FileInfo.class);

        when(fileInfo1.getFile()).thenReturn(mockFile1);
        when(fileInfo2.getFile()).thenReturn(mockFile2);

        List<FileInfo> filePath = List.of(fileInfo1, fileInfo2);

        List<FileInfo> results = RootDirsLoader.getRootDirLocation(filePath);

        assertEquals(1, results.size());
        assertTrue(results.contains(fileInfo1));
        assertFalse(results.contains(fileInfo2));
    }

    @Test
    void whenFilePathIsEmptyThenReturnsEmptyList() {
        List<FileInfo> filePath = new ArrayList<>();

        List<FileInfo> results = RootDirsLoader.getRootDirLocation(filePath);

        assertTrue(results.isEmpty());
    }

    @Test
    void whenConfiguredRootContainsPathThenPathIsAllowed() {
        Path allowedRoot = tempDir.resolve("allowed");
        Path allowedChild = allowedRoot.resolve("child");
        assertTrue(allowedRoot.toFile().mkdirs());

        RootDirsLoader.configure(List.of(new FilePickerRoot(allowedRoot.toString(), FilePickerAccess.PERMIT_ALL)));

        assertTrue(RootDirsLoader.isAllowed(allowedRoot));
        assertTrue(RootDirsLoader.isAllowed(allowedChild));
        assertFalse(RootDirsLoader.isAllowed(tempDir.resolve("outside")));
        assertFalse(RootDirsLoader.isAllowed(null));
    }

    @Test
    void whenConfiguredRootsContainNestedDirectoriesThenOnlyTopLevelRootIsReturned() {
        Path parent = tempDir.resolve("parent");
        Path child = parent.resolve("child");
        assertTrue(child.toFile().mkdirs());

        FileInfo parentInfo = FileInfo.of(parent.toFile());
        FileInfo childInfo = FileInfo.of(child.toFile());

        List<FileInfo> roots = RootDirsLoader.collapseNestedRoots(List.of(childInfo, parentInfo, parentInfo));

        assertEquals(List.of(parentInfo), roots);
    }

    @Test
    void whenUnrestrictedRootsAreRequestedThenConfiguredRulesAreIgnored() {
        Path configured = tempDir.resolve("configured");
        Path other = tempDir.resolve("other");
        assertTrue(configured.toFile().mkdirs());
        assertTrue(other.toFile().mkdirs());
        RootDirsLoader.configure(List.of(new FilePickerRoot(configured.toString(), Set.of(99))));

        List<FileInfo> roots = RootDirsLoader.getUnrestrictedRootDirLocation(
                List.of(FileInfo.of(other.toFile())));

        assertEquals(List.of(FileInfo.of(other.toFile())), roots);
    }

    @Test
    void whenCustomRootIsConfiguredThenSystemRootIsNotUsedAsExplorerStart() {
        Path configured = tempDir.resolve("configured");
        assertTrue(configured.toFile().mkdirs());
        RootDirsLoader.configure(List.of(new FilePickerRoot(configured.toString(), FilePickerAccess.PERMIT_ALL)));

        assertEquals(List.of(configured.toAbsolutePath().normalize()),
                RootDirsLoader.getCurrentRoots().stream().map(FilePickerRoot::normalizedPath).toList());
    }
    @Test
    void whenConfiguredRootsAreRequestedThenOnlyAllowedExistingRootsAreReturned() {
        Path allowed = tempDir.resolve("allowed");
        Path denied = tempDir.resolve("denied");
        assertTrue(allowed.toFile().mkdirs());
        assertTrue(denied.toFile().mkdirs());
        RootDirsLoader.configure(List.of(
                new FilePickerRoot(allowed.toString(), FilePickerAccess.PERMIT_ALL),
                new FilePickerRoot(denied.toString(), Set.of(99)),
                new FilePickerRoot(tempDir.resolve("missing").toString(), FilePickerAccess.PERMIT_ALL)));

        assertEquals(List.of(FileInfo.of(allowed.toFile())), RootDirsLoader.getRootDirLocation(null));
        assertEquals(List.of(FileInfo.of(allowed.toFile())), RootDirsLoader.getRootDirLocation(
                List.of(FileInfo.of(allowed.toFile()), FileInfo.of(denied.toFile()))));
    }
}
