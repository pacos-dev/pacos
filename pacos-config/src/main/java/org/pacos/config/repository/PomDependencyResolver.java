package org.pacos.config.repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.apache.maven.repository.internal.MavenRepositorySystemUtils;
import org.eclipse.aether.ConfigurationProperties;
import org.eclipse.aether.DefaultRepositorySystemSession;
import org.eclipse.aether.RepositoryException;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.repository.LocalRepository;
import org.eclipse.aether.repository.LocalRepositoryManager;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.repository.RepositoryPolicy;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;
import org.eclipse.aether.resolution.ArtifactResult;
import org.eclipse.aether.resolution.VersionRequest;
import org.eclipse.aether.supplier.RepositorySystemSupplier;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.AppRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PomDependencyResolver {
    private static final Logger LOG = LoggerFactory.getLogger(PomDependencyResolver.class);
    private static final Object IMMUTABLE_ARTIFACT_PUBLICATION = new Object();
    private static final String REPO_TYPE = "default";
    private static final RepositorySystem system = newRepositorySystem();

    private PomDependencyResolver() {

    }

    public static void resolve(List<AppArtifact> appArtifact) throws DependencyResolverException {
        AppRepository pacosRepo = AppRepository.moduleRepo();
        for (AppArtifact artifact : appArtifact) {
            LOG.info("Resolving pacos module '{}'", artifact.getJarFileName());
            if (!PomDependencyResolver.resolve(artifact, pacosRepo, "jar")) {
                throw new DependencyResolverException("Can't download dependency " + artifact.getJarFileName());
            }
        }
    }

    public static boolean resolve(AppArtifact appArtifact, AppRepository appRepository, String extension) {
        try {
            LOG.debug("Starting download {}", appArtifact);
            List<RemoteRepository> repositories = new ArrayList<>(transformRepository(appRepository));

            Artifact artifact = new DefaultArtifact(appArtifact.groupId(), appArtifact.artifactName(), null, extension, appArtifact.version());
            ArtifactRequest artifactRequest = new ArtifactRequest();
            artifactRequest.setArtifact(artifact);
            artifactRequest.setRepositories(repositories);
            if (appArtifact.isTimestampedSnapshot()) {
                resolveSnapshot(appArtifact, appRepository, extension);
                return true;
            }
            ArtifactResult artifactResult = system.resolveArtifact(newRepositorySystemSession(WorkingDir.getLibPath()), artifactRequest);
            return artifactResult.isResolved();
        } catch (ArtifactResolutionException e) {
            LOG.error("Cant resolve dependency {}", appArtifact, e);
            return false;
        }
    }

    /**
     * Downloads a snapshot from exactly the selected repository using Maven metadata.
     * Each lookup uses a fresh temporary cache; the resolved immutable artifact is
     * retained separately from mutable SNAPSHOT files in the runtime library.
     */
    public static AppArtifact resolveSnapshot(AppArtifact requested, AppRepository repository, String extension) {
        if (!requested.isSnapshot()) {
            throw new IllegalArgumentException("Expected a Maven snapshot coordinate");
        }
        return resolveImmutableArtifact(requested, repository, extension);
    }

    /** Resolves the build of one snapshot extension without downloading the artifact itself. */
    public static AppArtifact resolveSnapshotVersion(AppArtifact requested, AppRepository repository, String extension) {
        if (!requested.isSnapshot()) {
            throw new IllegalArgumentException("Expected a Maven snapshot coordinate");
        }
        return withFreshRepository(requested, repository, extension, (session, remote, artifact, libraryRoot) -> {
            String version = system.resolveVersion(session, new VersionRequest(artifact, List.of(remote), null))
                    .getVersion();
            return verifiedVersion(requested, version);
        });
    }

    private static AppArtifact resolveImmutableArtifact(AppArtifact requested, AppRepository repository, String extension) {
        return withFreshRepository(requested, repository, extension, (session, remote, artifact, libraryRoot) -> {
            ArtifactResult result = system.resolveArtifact(session, new ArtifactRequest(artifact, List.of(remote), null));
            AppArtifact resolved = verifiedVersion(requested, result.getArtifact().getVersion());
            Path stagingRoot = Path.of(session.getLocalRepository().getBasedir().getAbsolutePath()).toRealPath();
            Path downloaded = result.getArtifact().getFile().toPath().toRealPath();
            if (!downloaded.startsWith(stagingRoot) || !Files.isRegularFile(downloaded)) {
                throw new IOException("Resolved artifact escapes staging directory");
            }
            synchronized (IMMUTABLE_ARTIFACT_PUBLICATION) {
                Path root = libraryRoot.toAbsolutePath().normalize();
                Path destination = resolved.getLocalFile(root, extension, true).normalize();
                if (!destination.startsWith(root) || destination.equals(root)) {
                    throw new IOException("Artifact destination escapes library root");
                }
                if (Files.exists(destination)) {
                    if (Files.mismatch(downloaded, destination) != -1) {
                        throw new DependencyResolverException("Snapshot content changed for immutable coordinate " + resolved);
                    }
                } else {
                    Files.move(downloaded, destination, StandardCopyOption.ATOMIC_MOVE);
                }
            }
            LOG.info("Resolved artifact {} to {}", requested, resolved.version());
            return resolved;
        });
    }

    private static AppArtifact verifiedVersion(AppArtifact requested, String version) {
        AppArtifact resolved = requested.forVersion(version);
        if (requested.isSnapshot() && (!resolved.isTimestampedSnapshot()
                || !requested.baseVersion().equals(resolved.baseVersion())
                || (requested.isTimestampedSnapshot() && !requested.equals(resolved)))) {
            throw new DependencyResolverException("No matching timestamped snapshot for " + requested);
        }
        if (!requested.isSnapshot() && !requested.equals(resolved)) {
            throw new DependencyResolverException("Unexpected resolved version for " + requested);
        }
        return resolved;
    }

    private static AppArtifact withFreshRepository(AppArtifact requested, AppRepository repository, String extension,
                                                   SnapshotResolution resolution) {
        requested.getFileName(extension);
        Path staging = null;
        try {
            Path libraryRoot = WorkingDir.getLibPath();
            Files.createDirectories(libraryRoot);
            if (Files.isSymbolicLink(libraryRoot)) {
                throw new IOException("Invalid library directory: " + libraryRoot);
            }
            staging = Files.createTempDirectory(libraryRoot, ".snapshot-");
            DefaultRepositorySystemSession session = newRepositorySystemSession(staging);
            session.setConfigProperty("aether.artifactResolver.snapshotNormalization", false);
            var policy = new RepositoryPolicy(true, RepositoryPolicy.UPDATE_POLICY_ALWAYS,
                    RepositoryPolicy.CHECKSUM_POLICY_FAIL);
            var remote = new RemoteRepository.Builder(repository.id(), REPO_TYPE, repository.url())
                    .setPolicy(policy).build();
            Artifact artifact = new DefaultArtifact(requested.groupId(), requested.artifactName(),
                    null, extension, requested.version());
            return resolution.resolve(session, remote, artifact, libraryRoot);
        } catch (RepositoryException | IOException failure) {
            throw new DependencyResolverException("Cannot resolve artifact " + requested
                    + " from " + repository.url() + ". Check metadata, artifacts and repository access.", failure);
        } finally {
            deleteStaging(staging);
        }
    }

    @FunctionalInterface
    private interface SnapshotResolution {
        AppArtifact resolve(DefaultRepositorySystemSession session, RemoteRepository remote, Artifact artifact,
                            Path libraryRoot) throws RepositoryException, IOException;
    }

    private static void deleteStaging(Path staging) {
        if (staging == null) {
            return;
        }
        try (Stream<Path> paths = Files.walk(staging)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException failure) {
            LOG.warn("Cannot remove temporary Maven snapshot cache {}", staging, failure);
        }
    }

    /** Downloads the modules and returns the exact coordinates to persist. */
    public static List<AppArtifact> resolveModules(List<AppArtifact> modules) {
        if (modules.stream().noneMatch(AppArtifact::isSnapshot)) {
            resolve(modules);
            return modules;
        }
        AppRepository repository = AppRepository.moduleRepo();
        List<AppArtifact> resolved = new ArrayList<>();
        for (AppArtifact module : modules) {
            resolved.add(resolveImmutableArtifact(module, repository, "jar"));
        }
        return List.copyOf(resolved);
    }

    private static List<RemoteRepository> transformRepository(AppRepository repo) {
        return List.of(new RemoteRepository.Builder(repo.id(), REPO_TYPE, repo.url()).build());
    }

    private static RepositorySystem newRepositorySystem() {
        return new RepositorySystemSupplier().get();
    }

    private static DefaultRepositorySystemSession newRepositorySystemSession(Path localRepositoryPath) {
        DefaultRepositorySystemSession defaultSystem = MavenRepositorySystemUtils.newSession();
        defaultSystem.setConfigProperty(ConfigurationProperties.CONNECT_TIMEOUT, 10_000);
        defaultSystem.setConfigProperty(ConfigurationProperties.REQUEST_TIMEOUT, 60_000);

        LocalRepository localRepo = new LocalRepository(localRepositoryPath.toString());
        LocalRepositoryManager manager = PomDependencyResolver.system.newLocalRepositoryManager(defaultSystem, localRepo);
        defaultSystem.setLocalRepositoryManager(manager);

        return defaultSystem;
    }
}
