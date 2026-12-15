package org.pacos.core.component.plugin.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.jar.Manifest;

final class PluginArchiveLimits {

    static final String MANIFEST_PATH = "META-INF/MANIFEST.MF";
    static final int MAX_MANIFEST_BYTES = 1024 * 1024;
    static final int MAX_ICON_BYTES = 4 * 1024 * 1024;

    private PluginArchiveLimits() {
    }

    static Manifest readManifest(InputStream input) throws IOException {
        return new Manifest(new ByteArrayInputStream(readBounded(input, MAX_MANIFEST_BYTES)));
    }

    static byte[] readBounded(InputStream input, int limit) throws IOException {
        byte[] bytes = input.readNBytes(limit + 1);
        if (bytes.length > limit) {
            throw new IOException("Plugin archive entry exceeds extraction limit");
        }
        return bytes;
    }
}
