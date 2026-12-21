package org.pacos.core.component.plugin.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import org.pacos.base.exception.PacosException;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.core.component.plugin.repository.PacosPluginRepository;
import org.springframework.stereotype.Service;

@Service
public class PluginFileStorageService {
    private final PacosPluginRepository pluginRepository;

    public PluginFileStorageService(PacosPluginRepository pluginRepository) {
        this.pluginRepository = pluginRepository;
    }

    public void storePluginFile(UploadedPluginInfo pluginInfo) throws IOException {
        AppArtifact artifact = pluginInfo.pluginDTO().toArtifact();
        try {
            artifact.getJarFileName();
        } catch (IllegalArgumentException failure) {
            throw new PacosException(
                    "Invalid plugin coordinates. Group ID, artifact name, and version must be valid Maven coordinates.",
                    failure);
        }

        if (!pluginRepository.findByArtifactNameAndGroupId(artifact.artifactName(), artifact.groupId()).isEmpty()) {
            throw new PacosException("This plugin is already installed. Remove existing installed plugin first.");
        }

        Path destinationFile;
        try {
            destinationFile = artifact.getLocalFile(WorkingDir.getLibPath(), "jar", true);
        } catch (IOException failure) {
            throw new PacosException("Invalid plugin library path", failure);
        }
        Files.deleteIfExists(destinationFile);
        Files.write(destinationFile, pluginInfo.fileData(), StandardOpenOption.CREATE_NEW);
    }

    static void deleteArchive(AppArtifact artifact) {
        try {
            Path archive = artifact.getLocalFile(WorkingDir.getLibPath(), "jar", false);
            Files.deleteIfExists(archive);
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to delete plugin archive " + artifact.getJarPath(), failure);
        }
    }
}
