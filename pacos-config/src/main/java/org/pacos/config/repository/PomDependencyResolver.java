package org.pacos.config.repository;

import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.io.IOException;
import java.util.Comparator;
import java.util.stream.Stream;
import java.util.ArrayList;
import java.util.List;

import org.apache.maven.repository.internal.MavenRepositorySystemUtils;
import org.eclipse.aether.DefaultRepositorySystemSession;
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
import org.eclipse.aether.supplier.RepositorySystemSupplier;
import org.pacos.config.property.WorkingDir;
import org.pacos.config.repository.data.AppArtifact;
import org.pacos.config.repository.data.AppRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PomDependencyResolver {
    private static final Logger LOG = LoggerFactory.getLogger(PomDependencyResolver.class);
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
        requested.getFileName(extension);
        if (!requested.isSnapshot()) {
            throw new IllegalArgumentException("Expected a Maven snapshot coordinate");
        }
        return resolveImmutableArtifact(requested, repository, extension);
    }

    private static AppArtifact resolveImmutableArtifact(AppArtifact requested, AppRepository repository, String extension) {
        requested.getFileName(extension);
        Path staging = null;
        try {
            Files.createDirectories(WorkingDir.getLibPath());
            staging = Files.createTempDirectory(WorkingDir.getLibPath(), ".snapshot-");
            DefaultRepositorySystemSession snapshotSession = newRepositorySystemSession(staging);
            snapshotSession.setConfigProperty("aether.artifactResolver.snapshotNormalization", false);
            var policy = new RepositoryPolicy(true, RepositoryPolicy.UPDATE_POLICY_ALWAYS,
                    RepositoryPolicy.CHECKSUM_POLICY_FAIL);
            var remote = new RemoteRepository.Builder(repository.id(), REPO_TYPE, repository.url())
                    .setPolicy(policy).build();
            Artifact artifact = new DefaultArtifact(requested.groupId(), requested.artifactName(),
                    null, extension, requested.version());
            ArtifactResult result = system.resolveArtifact(snapshotSession,
                    new ArtifactRequest(artifact, List.of(remote), null));
            AppArtifact resolved = requested.forVersion(result.getArtifact().getVersion());
            if (requested.isSnapshot() && (!resolved.isTimestampedSnapshot()
                    || !requested.baseVersion().equals(resolved.baseVersion())
                    || (requested.isTimestampedSnapshot() && !requested.equals(resolved)))) {
                throw new DependencyResolverException("No matching timestamped snapshot for " + requested);
            }
            if (!requested.isSnapshot() && !requested.equals(resolved)) {
                throw new DependencyResolverException("Unexpected resolved version for " + requested);
            }
            Path destination = WorkingDir.getLibPath().resolve(resolved.getDirPath())
                    .resolve(resolved.getFileName(extension));
            Files.createDirectories(destination.getParent());
            if (Files.exists(destination)) {
                if (Files.mismatch(result.getArtifact().getFile().toPath(), destination) != -1) {
                    throw new DependencyResolverException("Snapshot content changed for immutable coordinate " + resolved);
                }
            } else {
                Files.move(result.getArtifact().getFile().toPath(), destination, StandardCopyOption.ATOMIC_MOVE);
            }
            LOG.info("Resolved artifact {} to {}", requested, resolved.version());
            return resolved;
        } catch (ArtifactResolutionException | IOException failure) {
            throw new DependencyResolverException("Cannot resolve artifact " + requested
                    + " from " + repository.url() + ". Check metadata, artifacts and repository access.", failure);
        } finally {
            deleteStaging(staging);
        }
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

        LocalRepository localRepo = new LocalRepository(localRepositoryPath.toString());
        LocalRepositoryManager manager = PomDependencyResolver.system.newLocalRepositoryManager(defaultSystem, localRepo);
        defaultSystem.setLocalRepositoryManager(manager);

        return defaultSystem;
    }
}
