package org.pacos.build;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;

@Mojo(name = "package-isolated", defaultPhase = LifecyclePhase.PREPARE_PACKAGE,
        requiresDependencyResolution = ResolutionScope.TEST, threadSafe = true)
public final class PackageIsolatedPluginMojo extends AbstractMojo {
    private static final String LIB = "META-INF/pacos/lib/";
    private static final Path DESCRIPTOR = Path.of("META-INF", "pacos", "plugin-classpath.json");

    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;
    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true)
    private Path classesDirectory;
    @Parameter(defaultValue = "${project.build.directory}/isolated-v2-staging", readonly = true)
    private Path stagingDirectory;

    @Override public void execute() throws MojoExecutionException {
        validateConfiguration();
        if (!"jar".equals(project.getPackaging())) {
            return;
        }
        try {
            prepareStagingDirectory();
            List<Artifact> artifacts = resolvedArtifacts();
            Set<String> platformIds = loadCatalog("shared-contracts-v1.txt");
            Set<String> isolatedIds = loadCatalog("platform-isolated-artifacts-v1.txt");
            validatePlatformVersions(artifacts, isolatedIds);
            platformIds.addAll(isolatedIds);
            Set<String> developmentIds = loadCatalog("development-only-artifacts-v1.txt");
            validateDevelopmentScopes(artifacts, developmentIds);
            List<String> libraries = preparePrivateLibraries(artifacts, platformIds, developmentIds);
            writeDescriptor(libraries);
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new MojoExecutionException("Unable to package isolated plugin", e);
        }
    }

    private void validateConfiguration() throws MojoExecutionException {
        if (project == null || classesDirectory == null || stagingDirectory == null) {
            throw new MojoExecutionException("Isolated packaging requires a project, classes directory and staging directory");
        }
    }

    /** Stages the files consumed by maven-jar-plugin during the package phase. */
    private void prepareStagingDirectory() throws IOException {
        deleteTree(stagingDirectory);
        Files.createDirectories(stagingDirectory);
        if (!Files.exists(classesDirectory)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(classesDirectory)) {
            for (Path source : paths.sorted().toList()) {
                Path relative = classesDirectory.relativize(source);
                if (isGeneratedPath(relative)) {
                    continue;
                }
                Path target = stagingDirectory.resolve(relative);
                if (Files.isDirectory(source)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(source, target);
                }
            }
        }
    }

    private static boolean isGeneratedPath(Path relative) {
        return relative.startsWith(Path.of("META-INF", "pacos", "lib")) || relative.equals(DESCRIPTOR);
    }

    private List<Artifact> resolvedArtifacts() {
        return project.getArtifacts().stream()
                .filter(artifact -> !Artifact.SCOPE_TEST.equals(artifact.getScope())
                        && !Artifact.SCOPE_SYSTEM.equals(artifact.getScope()))
                .sorted(Comparator.comparing(PackageIsolatedPluginMojo::gav))
                .toList();
    }

    private void validatePlatformVersions(List<Artifact> artifacts, Set<String> isolatedIds)
            throws MojoExecutionException {
        java.util.Map<String, String> versions;
        try {
            versions = org.pacos.config.packaging.PlatformIsolatedCatalog.versions(isolatedIds);
        } catch (IOException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
        for (Artifact artifact : artifacts) {
            String expected = versions.get(id(artifact));
            if (expected != null && (!expected.equals(artifact.getVersion()) || artifact.hasClassifier())) {
                throw new MojoExecutionException("Platform isolated dependency version mismatch: "
                        + gav(artifact) + "; expected " + id(artifact) + ":" + expected);
            }
        }
    }

    private static void validateDevelopmentScopes(List<Artifact> artifacts, Set<String> developmentIds)
            throws MojoExecutionException {
        for (Artifact artifact : artifacts) {
            if (developmentIds.contains(id(artifact)) && !Artifact.SCOPE_PROVIDED.equals(artifact.getScope())) {
                throw new MojoExecutionException("Development dependency must use provided scope: " + gav(artifact));
            }
        }
    }

    private List<String> preparePrivateLibraries(List<Artifact> artifacts, Set<String> platformIds,
                                                 Set<String> developmentIds)
            throws MojoExecutionException, IOException, NoSuchAlgorithmException {
        List<String> libraries = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        for (Artifact artifact : artifacts) {
            if (isPrivateDependency(artifact, platformIds, developmentIds)) {
                libraries.add(stagePrivateLibrary(artifact, paths));
            }
        }
        return libraries;
    }

    private boolean isPrivateDependency(Artifact artifact, Set<String> platformIds, Set<String> developmentIds)
            throws MojoExecutionException {
        String id = id(artifact);
        if (platformIds.contains(id) || developmentIds.contains(id)) {
            return false;
        }
        if (!Artifact.SCOPE_PROVIDED.equals(artifact.getScope())) {
            return true;
        }
        boolean explicitlyProvided = project.getOriginalModel().getDependencies().stream()
                .anyMatch(dependency -> dependency.getGroupId().equals(artifact.getGroupId())
                        && dependency.getArtifactId().equals(artifact.getArtifactId())
                        && Artifact.SCOPE_PROVIDED.equals(dependency.getScope()));
        if (explicitlyProvided) {
            throw new MojoExecutionException("Provided dependency is not a host contract: " + gav(artifact));
        }
        return false;
    }

    private String stagePrivateLibrary(Artifact artifact, Set<String> paths)
            throws MojoExecutionException, IOException, NoSuchAlgorithmException {
        validatePrivateArchive(artifact);
        String coordinate = gav(artifact);
        String name = artifact.getArtifactId() + "-" + artifact.getVersion()
                + (artifact.hasClassifier() ? "-" + artifact.getClassifier() : "") + ".jar";
        String entry = LIB + name;
        if (!paths.add(entry)) {
            throw new MojoExecutionException("Duplicate archive path: " + entry);
        }
        Path target = stagingDirectory.resolve(entry);
        Files.createDirectories(target.getParent());
        Files.copy(artifact.getFile().toPath(), target);
        return "{\"gav\":\"" + coordinate + "\",\"path\":\"" + entry
                + "\",\"sha256\":\"" + sha256(target) + "\"}";
    }

    private static void validatePrivateArchive(Artifact artifact) throws MojoExecutionException {
        if (artifact.hasClassifier() && (!artifact.getClassifier().matches("[A-Za-z0-9][A-Za-z0-9_.+-]*")
                || Set.of("sources", "javadoc", "tests").contains(artifact.getClassifier()))) {
            throw new MojoExecutionException("Unsupported classified dependency: " + artifact);
        }
        if (!"jar".equals(artifact.getType())) {
            throw new MojoExecutionException("Unsupported private dependency: " + artifact);
        }
        if (artifact.getFile() == null || !artifact.getFile().isFile()) {
            throw new MojoExecutionException("Missing private archive: " + gav(artifact));
        }
    }

    private void writeDescriptor(List<String> libraries) throws MojoExecutionException, IOException {
        if (libraries.size() > 256) {
            throw new MojoExecutionException("Too many private libraries: " + libraries.size());
        }
        String json = "{\"formatVersion\":2,\"libraries\":[" + String.join(",", libraries) + "]}";
        if (json.getBytes(StandardCharsets.UTF_8).length > 65_536) {
            throw new MojoExecutionException("V2 descriptor exceeds 64 KiB");
        }
        Path descriptor = stagingDirectory.resolve(DESCRIPTOR);
        Files.createDirectories(descriptor.getParent());
        Files.writeString(descriptor, json, StandardCharsets.UTF_8);
    }

    private static String id(Artifact artifact) {
        return artifact.getGroupId() + ":" + artifact.getArtifactId();
    }

    private static Set<String> loadCatalog(String name) throws IOException, MojoExecutionException {
        try (InputStream input = PackageIsolatedPluginMojo.class.getResourceAsStream("/META-INF/pacos/" + name)) {
            if (input == null) throw new MojoExecutionException("Missing platform artifact catalog " + name);
            List<String> lines = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            return new HashSet<>(org.pacos.config.packaging.PlatformIsolatedCatalog.parseIds(lines));
        }
    }

    private static String gav(Artifact a) { return a.getGroupId() + ":" + a.getArtifactId() + ":" + a.getVersion()
            + (a.hasClassifier() ? ":" + a.getClassifier() : ""); }
    private static String sha256(Path file) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) { in.transferTo(java.io.OutputStream.nullOutputStream()); }
        return java.util.HexFormat.of().formatHex(digest.digest());
    }
    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
}
