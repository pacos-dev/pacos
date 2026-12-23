package org.pacos.config.packaging;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlatformIsolatedCatalogTest {
    @Test
    void whenParseVersionsThenReturnImmutableCoordinates() throws IOException {
        var result = PlatformIsolatedCatalog.parseVersions(List.of("version=1", "a:b:1.0"), Set.of("a:b"));
        assertEquals(Map.of("a:b", "1.0"), result);
        assertThrows(UnsupportedOperationException.class, () -> result.put("c:d", "2"));
    }

    @Test
    void whenParseInvalidVersionsThenRejectCatalog() {
        for (var lines : List.of(List.<String>of(), List.of("version=2"), List.of("version=1", "a:b:"),
                List.of("version=1", "a:b:1", "a:b:1"), List.of("version=1", "a:b:1:2"),
                List.of("version=1", "a:b:1 2"), List.of("version=1", "c:d:1"), List.of("version=1"))) {
            assertThrows(IOException.class, () -> PlatformIsolatedCatalog.parseVersions(lines, Set.of("a:b")));
        }
    }

    @Test
    void whenParseIdsThenRejectDuplicatesAndMalformedCoordinates() throws IOException {
        assertEquals(Set.of("a:b"), PlatformIsolatedCatalog.parseIds(List.of("version=1", "a:b")));
        for (var lines : List.of(List.<String>of(), List.of("version=2"), List.of("version=1"),
                List.of("version=1", "a:b", "a:b"), List.of("version=1", "a:b:1"))) {
            assertThrows(IOException.class, () -> PlatformIsolatedCatalog.parseIds(lines));
        }
    }

    @Test
    void archiveNameAndOptionalMetadataUseSameCoordinate() throws IOException {
        assertEquals("a-1.jar", PlatformIsolatedCatalog.archiveName("g:a", "1"));
        assertTrue(PlatformIsolatedCatalog.matchesArchiveName("g:a", "a-2.jar"));
        assertFalse(PlatformIsolatedCatalog.matchesArchiveName("g:a", "other-1.jar"));
        PlatformIsolatedCatalog.validateArchiveMetadata("g:a", "1", jar(null));
        PlatformIsolatedCatalog.validateArchiveMetadata("g:a", "1", jar("groupId=g\nartifactId=a\nversion=1\n"));
        var wrongGroup = jar("groupId=other\nartifactId=a\nversion=1\n");
        var wrongVersion = jar("groupId=g\nartifactId=a\nversion=2\n");
        assertThrows(IOException.class, () -> PlatformIsolatedCatalog.validateArchiveMetadata("g:a", "1",
                wrongGroup));
        assertThrows(IOException.class, () -> PlatformIsolatedCatalog.validateArchiveMetadata("g:a", "1",
                wrongVersion));
    }

    private static java.io.InputStream jar(String metadata) throws IOException {
        var bytes = new java.io.ByteArrayOutputStream();
        try (var output = new java.util.jar.JarOutputStream(bytes)) {
            if (metadata != null) {
                output.putNextEntry(new java.util.jar.JarEntry("META-INF/maven/g/a/pom.properties"));
                output.write(metadata.getBytes());
                output.closeEntry();
            }
        }
        return new java.io.ByteArrayInputStream(bytes.toByteArray());
    }
}
