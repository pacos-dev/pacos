package org.pacos.core.component.plugin.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PluginArchiveLimitsTest {

    @Test
    void whenReadEntryAtLimitThenReturnBytes() throws IOException {
        byte[] bytes = {1, 2, 3};
        assertArrayEquals(bytes, PluginArchiveLimits.readBounded(new ByteArrayInputStream(bytes), 3));
    }

    @Test
    void whenReadEntryExceedsLimitThenReject() {
        var input = new ByteArrayInputStream(new byte[4]);
        assertThrows(IOException.class, () -> PluginArchiveLimits.readBounded(input, 3));
    }

    @Test
    void whenReadValidManifestThenReturnAttributes() throws IOException {
        var input = new ByteArrayInputStream("Manifest-Version: 1.0\nIcon: probe.png\n\n".getBytes(StandardCharsets.UTF_8));
        assertEquals("probe.png", PluginArchiveLimits.readManifest(input).getMainAttributes().getValue("Icon"));
    }

    @Test
    void whenManifestExceedsLimitThenRejectBeforeParsing() {
        var input = new ByteArrayInputStream(new byte[PluginArchiveLimits.MAX_MANIFEST_BYTES + 1]);
        assertThrows(IOException.class, () -> PluginArchiveLimits.readManifest(input));
    }
}
