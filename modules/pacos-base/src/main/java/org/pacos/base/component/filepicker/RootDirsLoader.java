package org.pacos.base.component.filepicker;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.pacos.base.file.FileInfo;
import org.pacos.base.session.UserSession;

public final class RootDirsLoader {

    private static final int ROOT_ROLE = 2;
    private static volatile List<FilePickerRoot> configuredRoots = List.of();

    private RootDirsLoader() {
    }

    static List<FileInfo> getRootDirLocation(List<FileInfo> filePath) {
        List<FileInfo> results = new ArrayList<>();

        if (filePath != null) {
            results = filePath.stream()
                    .filter(Objects::nonNull)
                    .filter(fp -> fp.getFile().exists())
                    .filter(fp -> configuredRoots.isEmpty() || isAllowed(fp.getFile().toPath()))
                    .toList();
        } else {
            if (configuredRoots.isEmpty()) {
                File[] rootFiles = File.listRoots();
                for (File file : rootFiles) {
                    if (file.exists()) {
                        results.add(FileInfo.of(file));
                    }
                }
                return collapseNestedRoots(results);
            }
            for (FilePickerRoot root : effectiveRoots()) {
                File file = root.normalizedPath().toFile();
                if (file.exists() && isAllowed(root.normalizedPath())) {
                    results.add(FileInfo.of(file));
                }
            }
        }
        return collapseNestedRoots(results);
    }

    static List<FileInfo> getUnrestrictedRootDirLocation(List<FileInfo> filePath) {
        if (filePath != null) {
            return collapseNestedRoots(filePath.stream()
                    .filter(Objects::nonNull)
                    .filter(fp -> fp.getFile().exists())
                    .toList());
        }
        File[] rootFiles = File.listRoots();
        List<FileInfo> results = new ArrayList<>();
        for (File file : rootFiles) {
            if (file.exists()) {
                results.add(FileInfo.of(file));
            }
        }
        return collapseNestedRoots(results);
    }

    static List<FileInfo> collapseNestedRoots(List<FileInfo> roots) {
        if (roots.stream().anyMatch(root -> root == null || root.getFile() == null
                || root.getFile().toPath() == null)) {
            return roots;
        }
        List<FileInfo> ordered = roots.stream()
                .sorted((left, right) -> Integer.compare(rootDepth(left), rootDepth(right)))
                .toList();
        List<FileInfo> result = new ArrayList<>();
        for (FileInfo candidate : ordered) {
            Path candidatePath = resolveExistingPath(candidate.getFile().toPath());
            if (result.stream().noneMatch(root -> isWithin(candidatePath,
                    resolveExistingPath(root.getFile().toPath())))) {
                result.add(candidate);
            }
        }
        return result;
    }

    private static int rootDepth(FileInfo root) {
        return root.getFile().toPath().toAbsolutePath().normalize().getNameCount();
    }

    /** Replaces the process-wide policy. Called by the core configuration service. */
    public static void configure(List<FilePickerRoot> roots) {
        configuredRoots = roots == null ? List.of() : roots.stream().filter(Objects::nonNull).toList();
    }

    public static List<FilePickerRoot> getConfiguredRoots() {
        return configuredRoots;
    }

    /** Returns current system roots together with configured custom roots. */
    public static List<FilePickerRoot> getCurrentRoots() {
        UserContext user = currentUser();
        Map<Path, FilePickerRoot> roots = new LinkedHashMap<>();
        for (File root : File.listRoots()) {
            Path path = root.toPath().toAbsolutePath().normalize();
            roots.put(path, configuredRoots.stream()
                    .filter(rule -> rule.normalizedPath().equals(path))
                    .findFirst()
                    .orElse(new FilePickerRoot(path.toString(), FilePickerAccess.PERMIT_ALL)));
        }
        configuredRoots.forEach(rule -> roots.putIfAbsent(rule.normalizedPath(), rule));
        return roots.values().stream()
                .filter(rule -> rule.normalizedPath().toFile().exists())
                .filter(rule -> rule.isPermittedFor(user.roles(), user.admin()))
                .filter(rule -> isAllowed(rule.normalizedPath()))
                .toList();
    }

    public static boolean isAllowed(Path path) {
        if (configuredRoots.isEmpty()) {
            return true;
        }
        if (path == null) {
            return false;
        }
        Path candidate = resolveExistingPath(path);
        UserContext user = currentUser();
        return configuredRoots.stream()
                .filter(rule -> rule.isPermittedFor(user.roles(), user.admin()))
                .anyMatch(rule -> isWithin(candidate, resolveExistingPath(rule.normalizedPath())));
    }

    private static List<FilePickerRoot> effectiveRoots() {
        if (configuredRoots.isEmpty()) {
            File[] roots = File.listRoots();
            List<FilePickerRoot> result = new ArrayList<>();
            for (File root : roots) {
                result.add(new FilePickerRoot(root.toPath().toString(), FilePickerAccess.PERMIT_ALL));
            }
            return result;
        }
        return getCurrentRoots();
    }

    private static boolean isWithin(Path candidate, Path root) {
        return candidate.equals(root) || candidate.startsWith(root);
    }

    private static Path resolveExistingPath(Path path) {
        Path normalized = path.toAbsolutePath().normalize();
        try {
            if (Files.exists(normalized)) {
                return normalized.toRealPath();
            }
            Path existing = normalized;
            while (existing != null && !Files.exists(existing)) {
                existing = existing.getParent();
            }
            if (existing == null) {
                return normalized;
            }
            Path realExisting = existing.toRealPath();
            return realExisting.resolve(existing.relativize(normalized));
        } catch (IOException | SecurityException e) {
            return normalized;
        }
    }

    private static UserContext currentUser() {
        try {
            UserSession session = UserSession.getCurrent();
            return session == null ? new UserContext(Set.of(), false)
                    : new UserContext(session.getRoles(), session.getUser() != null
                    && (session.getUser().isAdminSession() || session.hasRole(ROOT_ROLE)));
        } catch (RuntimeException e) {
            return new UserContext(Set.of(), false);
        }
    }

    private record UserContext(Set<Integer> roles, boolean admin) {
    }
}
