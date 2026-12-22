package org.pacos.core.system.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletionException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pacos.base.session.UserSession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class StorageInfoServiceTest {
    @TempDir
    Path root;
    private final StorageInfoService service = new StorageInfoService();

    @Test
    void whenCallInspectRootsThenGroupPathsOnSameVolume() throws Exception {
        var child = Files.createDirectory(root.resolve("child"));
        var result = service.inspectRoots(List.of(root, child));
        assertEquals(1, result.size());
        assertEquals(List.of(root.toString(), child.toString()), result.getFirst().paths());
        assertTrue(result.getFirst().total() > 0);
    }

    @Test
    void whenCallInspectRootsWithMissingPathThenReportUnavailable() {
        var result = service.inspectRoots(List.of(root.resolve("missing")));
        assertEquals("Unavailable", result.getFirst().name());
        assertEquals(0, result.getFirst().total());
    }

    @Test
    void whenCallInspectWithoutAdminThenRejectAccess() {
        try (var session = mockStatic(UserSession.class)) {
            session.when(UserSession::getCurrent).thenReturn(null);
            var inspect = service.inspect();
            assertThrows(CompletionException.class, inspect::join);
            session.when(UserSession::getCurrent).thenReturn(mock(UserSession.class));
            assertThrows(CompletionException.class, inspect::join);
        }
    }
}
