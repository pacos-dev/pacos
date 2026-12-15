package org.pacos.core.component.plugin.service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import org.pacos.config.property.WorkingDir;
import org.pacos.core.component.plugin.dto.PluginDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Responsible for extracting icon from module jar file
 */
public class PluginIconExtractor {
    private static final Logger LOG = LoggerFactory.getLogger(PluginIconExtractor.class);

    private PluginIconExtractor() {
    }

    public static void extractIcon(PluginDTO pluginDTO) {
        LOG.info("Extracting plugin icon {}", pluginDTO);
        File jarFile = WorkingDir.getLibPath().resolve(pluginDTO.toArtifact().getJarPath()).toFile();
        if (!jarFile.exists()) {
            LOG.error("Plugin jar file does not exist");
            return;
        }
        String iconPath = readIconPathFromManifest(jarFile);
        if (iconPath == null) {
            LOG.error("Plugin jar file does not contain icon path");
            return;
        }
        Path iconDirPath = WorkingDir.getModulePath(pluginDTO.getArtifactName()).resolve("icon");
        if (!iconDirPath.toFile().exists() && !iconDirPath.toFile().mkdirs()) {
            LOG.error("Unable to create icon directory for plugin {}", iconDirPath);
            return;
        }
        iconDirPath = iconDirPath.resolve(pluginDTO.getArtifactName() + ".png");

        readIconFromJarFile(jarFile, iconPath, iconDirPath);
    }

    // Random access avoids inflating unrelated archive entries; manifest bytes are bounded.
    @SuppressWarnings("java:S5042")
    private static String readIconPathFromManifest(File file) {
        try (ZipFile zip = new ZipFile(file)) {
            var entry = zip.getEntry(PluginArchiveLimits.MANIFEST_PATH);
            if (entry == null || entry.isDirectory()) {
                LOG.error("MANIFEST.MF not found");
                return null;
            }
            try (var input = zip.getInputStream(entry)) {
                var icon = PluginArchiveLimits.readManifest(input).getMainAttributes().getValue("Icon");
                return icon == null ? null : "META-INF/resources/" + icon;
            }
        } catch (IOException e) {
            LOG.error("Unable to read manifest from plugin {}", file, e);
            return null;
        }
    }

    // Only the requested icon is inflated, with an explicit limit on actual bytes before any write.
    @SuppressWarnings("java:S5042")
    private static void readIconFromJarFile(File file, String iconLocation, Path iconDestination) {
        try (ZipFile zip = new ZipFile(file)) {
            var entry = zip.getEntry(iconLocation);
            if (entry != null && !entry.isDirectory()) {
                try (var input = zip.getInputStream(entry)) {
                    byte[] icon = PluginArchiveLimits.readBounded(input, PluginArchiveLimits.MAX_ICON_BYTES);
                    Files.write(iconDestination, icon);
                }
            }
        } catch (IOException e) {
            LOG.error("Error reading icon from jar file {}", file, e);
        }
    }
}
