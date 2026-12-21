package org.pacos.build;

import org.apache.maven.artifact.Artifact;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;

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

@Mojo(name = "package-isolated", defaultPhase = LifecyclePhase.PREPARE_PACKAGE,
        requiresDependencyResolution = ResolutionScope.TEST, threadSafe = true)
public final class PackageIsolatedPluginMojo extends AbstractMojo {
    private static final String LIB = "META-INF/pacos/lib/";


    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;
    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true)
    private Path classesDirectory;
    @Parameter(defaultValue = "${project.build.directory}/isolated-v2-staging", readonly = true)
    private Path stagingDirectory;

    @Override public void execute() throws MojoExecutionException {
        try {
            deleteTree(stagingDirectory);
            Files.createDirectories(stagingDirectory);
            if (Files.exists(classesDirectory)) {
                try (Stream<Path> paths = Files.walk(classesDirectory)) {
                    for (Path source : paths.sorted().toList()) {
                        Path relative = classesDirectory.relativize(source);
                        if (relative.startsWith("META-INF/pacos/lib") || relative.toString().equals("META-INF/pacos/plugin-classpath.json")) continue;
                        Path target = stagingDirectory.resolve(relative);
                        if (Files.isDirectory(source)) Files.createDirectories(target);
                        else { Files.createDirectories(target.getParent()); Files.copy(source, target); }
                    }
                }
            }
            List<Artifact> artifacts = project.getArtifacts().stream()
                    .filter(a -> !Artifact.SCOPE_TEST.equals(a.getScope()) && !Artifact.SCOPE_SYSTEM.equals(a.getScope()))
                    .sorted(Comparator.comparing(PackageIsolatedPluginMojo::gav)).toList();
            Set<String> platformIds = loadCatalog("shared-contracts-v1.txt");
            platformIds.addAll(loadCatalog("platform-isolated-artifacts-v1.txt"));
            Set<String> developmentIds = loadCatalog("development-only-artifacts-v1.txt");
            for (Artifact artifact : artifacts) {
                String id = artifact.getGroupId() + ":" + artifact.getArtifactId();
                if (developmentIds.contains(id) && !Artifact.SCOPE_PROVIDED.equals(artifact.getScope()))
                    throw new MojoExecutionException("Development dependency must use provided scope: " + gav(artifact));
            }
            List<String> libraries = new ArrayList<>();
            Set<String> paths = new HashSet<>();
            for (Artifact a : artifacts) {
                String id = a.getGroupId() + ":" + a.getArtifactId();
                String coordinate = gav(a);
                if (platformIds.contains(id)) continue;
                if (developmentIds.contains(id)) continue;
                if (Artifact.SCOPE_PROVIDED.equals(a.getScope())) {
                    boolean explicitlyProvided = project.getOriginalModel().getDependencies().stream()
                            .anyMatch(d -> d.getGroupId().equals(a.getGroupId())
                                    && d.getArtifactId().equals(a.getArtifactId())
                                    && Artifact.SCOPE_PROVIDED.equals(d.getScope()));
                    if (!explicitlyProvided) continue;
                    throw new MojoExecutionException("Provided dependency is not a host contract: " + coordinate);
                }
                if (a.hasClassifier() && (!a.getClassifier().matches("[A-Za-z0-9][A-Za-z0-9_.+-]*")
                        || Set.of("sources", "javadoc", "tests").contains(a.getClassifier())))
                    throw new MojoExecutionException("Unsupported classified dependency: " + a);
                if (!"jar".equals(a.getType()))
                    throw new MojoExecutionException("Unsupported private dependency: " + a);
                if (a.getFile() == null || !a.getFile().isFile())
                    throw new MojoExecutionException("Missing private archive: " + coordinate);
                String name = a.getArtifactId() + "-" + a.getVersion()
                        + (a.hasClassifier() ? "-" + a.getClassifier() : "") + ".jar";
                String entry = LIB + name;
                if (!paths.add(entry)) throw new MojoExecutionException("Duplicate archive path: " + entry);
                Path target = stagingDirectory.resolve(entry);
                Files.createDirectories(target.getParent());
                Files.copy(a.getFile().toPath(), target);
                libraries.add("{\"gav\":\"" + coordinate + "\",\"path\":\"" + entry
                        + "\",\"sha256\":\"" + sha256(target) + "\"}");
            }
            if (libraries.size() > 256) throw new MojoExecutionException("Too many private libraries: " + libraries.size());
            String json = "{\"formatVersion\":2,\"libraries\":[" + String.join(",", libraries) + "]}";
            if (json.getBytes(StandardCharsets.UTF_8).length > 65_536)
                throw new MojoExecutionException("V2 descriptor exceeds 64 KiB");
            Path descriptor = stagingDirectory.resolve("META-INF/pacos/plugin-classpath.json");
            Files.createDirectories(descriptor.getParent());
            Files.writeString(descriptor, json, StandardCharsets.UTF_8);
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new MojoExecutionException("Unable to package isolated plugin", e);
        }
    }

    private static Set<String> loadCatalog(String name) throws IOException, MojoExecutionException {
        try (InputStream input = PackageIsolatedPluginMojo.class.getResourceAsStream("/META-INF/pacos/" + name)) {
            if (input == null) throw new MojoExecutionException("Missing platform artifact catalog " + name);
            List<String> lines = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            if (lines.isEmpty() || !"version=1".equals(lines.getFirst())) throw new MojoExecutionException("Unsupported platform artifact catalog " + name);
            List<String> ids = lines.subList(1, lines.size());
            Set<String> result = new HashSet<>(ids);
            if (ids.isEmpty() || ids.stream().anyMatch(id -> !id.matches("[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+")) || result.size() != ids.size())
                throw new MojoExecutionException("Invalid platform artifact catalog " + name);
            return result;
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
