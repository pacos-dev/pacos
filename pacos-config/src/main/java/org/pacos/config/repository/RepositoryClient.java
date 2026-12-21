package org.pacos.config.repository;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import tools.jackson.dataformat.xml.XmlMapper;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Stream;

import org.apache.maven.artifact.versioning.ComparableVersion;

import org.pacos.config.property.ApplicationProperties;
import org.pacos.config.property.PropertyName;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.AppRepository;
import org.pacos.config.repository.data.AppRepositoryArtifact;
import org.pacos.config.repository.data.ModuleConfiguration;
import org.pacos.config.repository.data.PluginConfiguration;
import org.pacos.config.repository.info.Plugin;
import org.pacos.config.repository.info.PluginInfo;
import org.pacos.config.repository.metadata.Metadata;
import org.pacos.config.repository.metadata.MetadataLoader;
import org.pacos.config.repository.metadata.Versioning;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fetching latest module.json file from remote repository based on maven-metadata
 */
public final class RepositoryClient {

    private static final Logger LOG = LoggerFactory.getLogger(RepositoryClient.class);
    private static final AppArtifact MODULE_ARTIFACT = new AppArtifact("org.pacos.info", "module", null);

    private RepositoryClient() {

    }

    public static ModuleConfiguration loadModule() throws DependencyResolverException {
        String requested = ApplicationProperties.get().getProperty(PropertyName.VERSION.getPropertyName());
        if (requested != null && requested.endsWith("-SNAPSHOT")) {
            return getModuleConfiguration(requested);
        }
        return getModuleConfiguration(loadLatestVersion());
    }

    private static String loadLatestVersion() {
        AppRepository repository = AppRepository.moduleRepo();
        LOG.info("Loading latest module version from '{}'", repository);
        Metadata metadata = MetadataLoader.loadMetadata(new AppRepositoryArtifact(MODULE_ARTIFACT, repository));
        String version = selectLatestVersion(metadata.versioning(), repository.allowsAutomaticSnapshotSelection());
        LOG.info("Found module version '{}'", version);
        return version;
    }

    /**
     * Prefer releases in mixed repositories. A configured alternate snapshot-only
     * repository is an explicit opt-in to the latest development version.
     * The production repository never selects a snapshot implicitly.
     */
    static String selectLatestVersion(Versioning versioning, boolean allowSnapshots) {
        String release = versioning.release();
        if (release != null && !release.isBlank() && !MODULE_ARTIFACT.forVersion(release).isSnapshot()) {
            return release;
        }
        List<String> versions = versioning.versions() == null || versioning.versions().version() == null
                ? List.of() : versioning.versions().version();
        List<String> candidates = Stream.concat(versions.stream(), Stream.of(versioning.latest()))
                .filter(value -> value != null && !value.isBlank())
                .distinct()
                .toList();
        if (allowSnapshots && !candidates.isEmpty()
                && candidates.stream().allMatch(value -> value.endsWith("-SNAPSHOT"))) {
            return candidates.stream().max(Comparator.comparing(ComparableVersion::new)).orElseThrow();
        }
        throw new DependencyResolverException("No release available in configured repository. "
                + "Select a snapshot-only repository or explicitly specify a SNAPSHOT version.");
    }

    public static ModuleConfiguration getModuleConfiguration(String latestVersion) {
        if (latestVersion == null || latestVersion.isEmpty()) {
            latestVersion = loadLatestVersion();
        }
        LOG.info("Download pacos in version {}", latestVersion);
        AppArtifact newestArtifact = MODULE_ARTIFACT.forVersion(latestVersion);
        AppRepository repository = AppRepository.moduleRepo();
        if (newestArtifact.isSnapshot()) {
            return fetchSnapshotConfiguration(newestArtifact, repository);
        }
        AppRepositoryArtifact appRepositoryArtifact = new AppRepositoryArtifact(newestArtifact, repository);
        ModuleConfiguration configuration = fetchModuleConfiguration(appRepositoryArtifact.getFileUrl("json"));
        if (configuration != null && (MODULE_ARTIFACT.forVersion(configuration.version()).isSnapshot()
                || configuration.modules() != null && configuration.modules().stream().anyMatch(AppArtifact::isSnapshot))) {
            throw new DependencyResolverException("Snapshot builds require an explicit SNAPSHOT version");
        }
        return configuration;
    }

    private static ModuleConfiguration fetchSnapshotConfiguration(AppArtifact requested, AppRepository repository) {
        AppArtifact resolved = PomDependencyResolver.resolveSnapshot(requested, repository, "json");
        LOG.warn("Installing or checking non-release PacOS build {}", resolved.version());
        try {
            var path = WorkingDir.getLibPath().resolve(resolved.getDirPath()).resolve(resolved.getFileName("json"));
            ModuleConfiguration manifest = new Gson().fromJson(Files.readString(path), ModuleConfiguration.class);
            if (manifest == null || !requested.baseVersion().equals(manifest.version())
                    || manifest.modules() == null || manifest.modules().isEmpty()) {
                throw new DependencyResolverException("Snapshot manifest does not describe the requested base version " + requested.baseVersion());
            }
            var names = new HashSet<String>();
            for (AppArtifact module : manifest.modules()) {
                if (module == null || !"org.pacos".equals(module.groupId())
                        || !names.add(module.artifactName())) {
                    throw new DependencyResolverException("Invalid or duplicate module in snapshot manifest");
                }
                module.getJarFileName();
            }
            if (!names.contains("engine")) {
                throw new DependencyResolverException("Snapshot manifest does not contain the PacOS engine");
            }
            return new ModuleConfiguration(resolved.version(), List.copyOf(manifest.modules()));
        } catch (IOException | JsonParseException | IllegalArgumentException failure) {
            throw new DependencyResolverException("Cannot read resolved snapshot manifest " + resolved, failure);
        }
    }

    public static List<Plugin> loadPluginList(AppRepository repository) {

        LOG.info("Load plugin lists from repo {}", repository);

        AppArtifact artifact = new AppArtifact("org.pacos.info", "plugin", null);
        AppRepositoryArtifact repositoryArtifact = new AppRepositoryArtifact(artifact, repository);
        Metadata metadata = MetadataLoader.loadMetadata(repositoryArtifact);

        String latestVersion = selectPluginVersion(metadata.versioning(), repository, artifact);

        AppArtifact newestPluginInfo = artifact.forVersion(latestVersion);
        repositoryArtifact = new AppRepositoryArtifact(newestPluginInfo, repository);
        PluginConfiguration configuration = RepositoryClient.requestPluginList(repositoryArtifact);
        return loadNewestVersionForPlugins(configuration, repository);

    }

    private static String selectPluginVersion(Versioning versioning, AppRepository repository, AppArtifact artifact) {
        if (versioning != null) {
            String release = versioning.release();
            if (isValidPluginVersion(artifact, release) && !artifact.forVersion(release).isSnapshot()) {
                return release;
            }
            List<String> versions = versioning.versions() == null || versioning.versions().version() == null
                    ? List.of() : versioning.versions().version();
            var candidates = Stream.concat(versions.stream(), Stream.of(versioning.latest(), release))
                    .filter(version -> isValidPluginVersion(artifact, version))
                    .toList();
            var byVersion = Comparator.comparing(ComparableVersion::new);
            var newestRelease = candidates.stream()
                    .filter(version -> !artifact.forVersion(version).isSnapshot()).max(byVersion);
            if (newestRelease.isPresent()) {
                return newestRelease.get();
            }
            if (repository.allowsAutomaticSnapshotSelection()) {
                var snapshot = candidates.stream().map(version -> artifact.forVersion(version).baseVersion())
                        .max(byVersion);
                if (snapshot.isPresent()) {
                    return snapshot.get();
                }
            }
        }
        throw new DependencyResolverException("No eligible version for " + artifact);
    }

    private static boolean isValidPluginVersion(AppArtifact artifact, String version) {
        try {
            artifact.forVersion(version).getJarFileName();
            return true;
        } catch (IllegalArgumentException invalidCoordinates) {
            return false;
        }
    }

    private static List<Plugin> loadNewestVersionForPlugins(PluginConfiguration configuration, AppRepository repository) {
        List<Plugin> pluginListWithVersion = new ArrayList<>();
        for (Plugin plugin : configuration.plugins()) {
            try {
                AppRepositoryArtifact repositoryArtifact = new AppRepositoryArtifact(plugin.toAppArtifact(), repository);
                Metadata metadata = MetadataLoader.loadMetadata(repositoryArtifact);
                String latestVersion = selectPluginVersion(metadata.versioning(), repository, plugin.toAppArtifact());
                String icon = resolvePluginIcon(plugin, repository, latestVersion);
                pluginListWithVersion.add(
                        new Plugin(plugin.groupId(), plugin.artifactName(), plugin.name(), latestVersion, plugin.author(), icon));
            } catch (Exception e) {
                LOG.error("Error loading plugin version'{}'", plugin, e);
            }
        }
        return pluginListWithVersion;
    }

    private static String resolvePluginIcon(Plugin plugin, AppRepository repository, String latestVersion) {
        String catalogIcon = plugin.icon();
        AppArtifact artifact = plugin.toAppArtifact().forVersion(latestVersion);
        if (artifact.isSnapshot()) {
            try {
                AppArtifact resolved = PomDependencyResolver.resolveSnapshotVersion(artifact, repository, "png");
                String url = new AppRepositoryArtifact(resolved, repository).getFileUrl("png");
                if (HttpFileLoader.exists(URI.create(url).toURL())) {
                    return url;
                }
            } catch (DependencyResolverException | IOException failure) {
                LOG.debug("Cannot resolve snapshot icon for {}", plugin.artifactName(), failure);
            }
            return catalogIcon;
        }
        if (catalogIcon == null || !catalogIcon.endsWith(".png")) {
            return catalogIcon;
        }

        int fileSeparator = catalogIcon.lastIndexOf('/');
        int versionSeparator = catalogIcon.lastIndexOf('/', fileSeparator - 1);
        if (versionSeparator < 0) {
            return catalogIcon;
        }

        String catalogVersion = catalogIcon.substring(versionSeparator + 1, fileSeparator);
        if (latestVersion.equals(catalogVersion)) {
            return catalogIcon;
        }

        try {
            var oldIcon = new AppRepositoryArtifact(artifact.forVersion(catalogVersion), repository);
            if (!catalogIcon.equals(oldIcon.getFileUrl("png"))) {
                return catalogIcon;
            }

            var release = new AppRepositoryArtifact(artifact, repository);
            String releaseIcon = release.getFileUrl("png");
            if (HttpFileLoader.exists(URI.create(releaseIcon).toURL())) {
                return releaseIcon;
            }
        } catch (IOException | IllegalArgumentException exception) {
            LOG.debug("Cannot check the release icon for {}", plugin.artifactName(), exception);
        }
        return catalogIcon;
    }

    private static AppRepositoryArtifact resolvePluginSnapshot(AppRepositoryArtifact artifact, String extension) {
        AppArtifact requested = artifact.artifact().forVersion(artifact.artifact().baseVersion());
        AppArtifact resolved = PomDependencyResolver.resolveSnapshot(requested, artifact.repository(), extension);
        return new AppRepositoryArtifact(resolved, artifact.repository());
    }

    private static InputStream openPluginFile(AppRepositoryArtifact artifact, String extension) throws IOException {
        if (artifact.artifact().isSnapshot()) {
            AppArtifact resolved = resolvePluginSnapshot(artifact, extension).artifact();
            return Files.newInputStream(resolved.getLocalFile(WorkingDir.getLibPath(), extension, false));
        }
        return URI.create(artifact.getFileUrl(extension)).toURL().openStream();
    }

    public static PluginInfo loadInfo(AppRepositoryArtifact artifact) {
        try (InputStream inputStream = openPluginFile(artifact, "xml")) {
            return new XmlMapper().readValue(inputStream.readAllBytes(), PluginInfo.class);
        } catch (Exception e) {
            LOG.error("Error when reading info about plugin {}", artifact);
            throw new DependencyResolverException("Error when reading info about plugin", e);
        }
    }

    public static Metadata loadMetadata(AppRepositoryArtifact repositoryArtifact) {
        AppArtifact artifact = new AppArtifact(repositoryArtifact.artifact().groupId(),
                repositoryArtifact.artifact().artifactName(), null);
        return MetadataLoader.loadMetadata(new AppRepositoryArtifact(artifact, repositoryArtifact.repository()));
    }

    private static PluginConfiguration requestPluginList(AppRepositoryArtifact artifact) {
        try {
            String response;
            if (artifact.artifact().isSnapshot()) {
                try (InputStream input = openPluginFile(artifact, "json")) {
                    response = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                }
            } else {
                response = HttpFileLoader.getFileContent(new URI(artifact.getFileUrl("json")).toURL());
            }
            return new Gson().fromJson(response, PluginConfiguration.class);
        } catch (IOException | URISyntaxException e) {
            throw new DependencyResolverException("Error while fetching plugin.json for " + artifact, e);
        }
    }

    private static ModuleConfiguration fetchModuleConfiguration(String urlString) {
        try {
            URL url = new URI(urlString).toURL();
            String response = HttpFileLoader.getFileContent(url);

            return new Gson().fromJson(response, ModuleConfiguration.class);
        } catch (IOException | RuntimeException | URISyntaxException e) {
            throw new DependencyResolverException("Error while fetching module.json file from given url " + urlString, e);
        }
    }
}
