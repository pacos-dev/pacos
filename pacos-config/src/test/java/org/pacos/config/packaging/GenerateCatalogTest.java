package org.pacos.config.packaging;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class GenerateCatalogTest {
    @TempDir
    Path directory;

    @Test
    void whenGenerateCatalogThenSortAndExcludeSharedContracts() throws Exception {
        assertEquals(0, generate("z:b:jar:2:runtime\na:b:jar:1:compile\ns:b:jar:1:compile\n"));
        assertEquals(List.of("version=1", "a:b", "z:b"), Files.readAllLines(directory.resolve("platform-isolated-artifacts-v1.txt")));
        assertEquals(List.of("version=1", "a:b:1", "z:b:2"), Files.readAllLines(directory.resolve("platform-isolated-versions-v1.txt")));
    }

    @Test
    void whenGenerateConflictingVersionsThenFail() throws Exception {
        assertNotEquals(0, generate("a:b:jar:1:compile\na:b:jar:2:runtime\n"));
    }

    @Test
    void whenGenerateEmptyOrMalformedCatalogThenFail() throws Exception {
        assertNotEquals(0, generate("s:b:jar:1:compile\n"));
        assertNotEquals(0, generate("invalid\n"));
        assertNotEquals(0, generate("a:b:jar:linux:1:runtime\n"));
    }

    @Test
    void whenGenerateWithInvalidSharedContractsThenFail() throws Exception {
        for (String shared : List.of("version=1\n", "version=1\ns:b\ns:b\n", "version=1\ninvalid\n")) {
            assertNotEquals(0, generate("a:b:jar:1:compile\n", shared));
        }
    }

    @Test
    void failedGenerationRemovesCatalogsFromPreviousRun() throws Exception {
        assertEquals(0, generate("a:b:jar:1:runtime\n"));
        assertNotEquals(0, generate("invalid\n"));
        assertFalse(Files.exists(directory.resolve("platform-isolated-artifacts-v1.txt")));
        assertFalse(Files.exists(directory.resolve("platform-isolated-versions-v1.txt")));
    }

    private int generate(String dependencies) throws Exception {
        return generate(dependencies, "version=1\ns:b\n");
    }

    private int generate(String dependencies, String contracts) throws Exception {
        Path graph = Files.writeString(directory.resolve("graph.txt"), dependencies);
        Path shared = Files.writeString(directory.resolve("shared.txt"), contracts);
        try {
            GenerateCatalog.generate(graph, shared, directory);
            return 0;
        } catch (IllegalArgumentException failure) {
            return 1;
        }
    }
}
