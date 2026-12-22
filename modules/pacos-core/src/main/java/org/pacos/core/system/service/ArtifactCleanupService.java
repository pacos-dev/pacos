package org.pacos.core.system.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.pacos.config.repository.data.AppArtifact;

/** Inventories obsolete archives of known artifacts without following symbolic links. */
final class ArtifactCleanupService {

    record Candidate(AppArtifact artifact, Path path, long bytes) {}

    record Scan(List<Candidate> candidates, long totalBytes, int unknownCount, long unknownBytes, List<StorageCleanupService.LibraryFile> unknownFiles) {}

    List<Candidate> inventory(Path root, Set<AppArtifact> protectedArtifacts) throws IOException {
        return scan(root, protectedArtifacts).candidates();
    }

    Scan scan(Path root, Set<AppArtifact> protectedArtifacts) throws IOException {
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return new Scan(List.of(), 0, 0, 0, List.of());
        }
        var candidates = new ArrayList<Candidate>();
        long total = 0;
        long unknownBytes = 0;
        int unknownCount = 0;
        var unknownFiles = new ArrayList<StorageCleanupService.LibraryFile>();
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).sorted().toList()) {
                long bytes = Files.size(file);
                total += bytes;
                AppArtifact artifact = recognize(root, file, protectedArtifacts);
                if (artifact == null) {
                    unknownCount++;
                    unknownFiles.add(new StorageCleanupService.LibraryFile(root.relativize(file).toString(), bytes));
                    unknownBytes += bytes;
                } else if (!protectedArtifacts.contains(artifact)
                        && protectedArtifacts.stream().noneMatch(active -> sameSnapshot(active, artifact))) {
                    candidates.add(new Candidate(artifact, file, bytes));
                }
            }
        }
        return new Scan(List.copyOf(candidates), total, unknownCount, unknownBytes, List.copyOf(unknownFiles));
    }

    long cleanUnknown(Path root, Set<AppArtifact> protectedArtifacts,
                      List<StorageCleanupService.LibraryFile> approved) throws IOException {
        var current = scan(root, protectedArtifacts).unknownFiles();
        if (!current.containsAll(approved)) {
            throw new IllegalStateException("Selected files changed; refresh before cleaning");
        }
        long removed = 0;
        for (var file : new java.util.LinkedHashSet<>(approved)) {
            Path path = root.resolve(file.path()).normalize();
            if (!path.startsWith(root.normalize()) || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                    || !path.toRealPath().equals(root.toRealPath().resolve(root.relativize(path)))
                    || Files.size(path) != file.bytes()) {
                throw new IOException("Unsafe or changed library file");
            }
            if (Files.deleteIfExists(path)) {
                removed += file.bytes();
            }
        }
        return removed;
    }

    private AppArtifact recognize(Path root, Path file, Set<AppArtifact> protectedArtifacts) {
        Path relative = root.relativize(file);
        int count = relative.getNameCount();
        if (count < 4) {
            return null;
        }
        String group = relative.subpath(0, count - 3).toString().replace(java.io.File.separatorChar, '.');
        var artifact = new AppArtifact(group, relative.getName(count - 3).toString(),
                relative.getName(count - 2).toString());
        boolean known = protectedArtifacts.stream().anyMatch(active -> active.groupId().equals(group)
                && active.artifactName().equals(artifact.artifactName()));
        if (!known && !group.equals("org.pacos.plugin")) {
            return null;
        }
        try {
            return file.equals(artifact.getLocalFile(root, "jar", false)) ? artifact : null;
        } catch (IOException | IllegalArgumentException unsafe) {
            return null;
        }
    }

    private boolean sameSnapshot(AppArtifact active, AppArtifact candidate) {
        return active.groupId().equals(candidate.groupId())
                && active.artifactName().equals(candidate.artifactName())
                && active.isSnapshot() && candidate.isSnapshot()
                && (!active.isTimestampedSnapshot() || !candidate.isTimestampedSnapshot())
                && active.baseVersion().equals(candidate.baseVersion());
    }

    /** Deletes only candidates still eligible in a freshly computed inventory. */
    long clean(Path root, Set<AppArtifact> protectedArtifacts, List<Candidate> approved) throws IOException {
        long removedBytes = 0;
        for (Candidate candidate : inventory(root, protectedArtifacts)) {
            if (!approved.contains(candidate)) {
                continue;
            }
            Path archive = candidate.artifact().getLocalFile(root, "jar", false);
            if (Files.deleteIfExists(archive)) {
                removedBytes += candidate.bytes();
            }
        }
        return removedBytes;
    }

}
