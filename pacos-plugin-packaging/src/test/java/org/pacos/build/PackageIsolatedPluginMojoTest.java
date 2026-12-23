package org.pacos.build;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.Model;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackageIsolatedPluginMojoTest {
    @TempDir Path temp;

    @Test void whenCallExecuteTwiceThenRemoveStalePrivateLibrary() throws Exception {
        Path classes = temp.resolve("classes");
        Files.createDirectories(classes);
        Files.writeString(classes.resolve("Plugin.class"), "plugin");
        Path source = temp.resolve("library.jar");
        Files.writeString(source, "library");
        Artifact artifact = new DefaultArtifact("example", "library", "1.0", Artifact.SCOPE_COMPILE,
                "jar", null, new DefaultArtifactHandler("jar"));
        artifact.setFile(source.toFile());
        MavenProject project = new MavenProject();
        project.setArtifacts(Set.of(artifact));
        Path staging = temp.resolve("staging");
        PackageIsolatedPluginMojo mojo = new PackageIsolatedPluginMojo();
        set(mojo, "project", project);
        set(mojo, "classesDirectory", classes);
        set(mojo, "stagingDirectory", staging);
        mojo.execute();
        assertTrue(Files.exists(staging.resolve("META-INF/pacos/lib/library-1.0.jar")));
        project.setArtifacts(Set.of());
        mojo.execute();
        assertFalse(Files.exists(staging.resolve("META-INF/pacos/lib/library-1.0.jar")));
        assertTrue(Files.readString(staging.resolve("META-INF/pacos/plugin-classpath.json"))
                .contains("\"libraries\":[]"));
        assertTrue(Files.exists(staging.resolve("Plugin.class")));
    }

    @Test
    void whenCallExecuteForPomProjectThenSkipPackaging() throws Exception {
        MavenProject project = new MavenProject();
        project.getModel().setPackaging("pom");
        Path staging = temp.resolve("staging");
        PackageIsolatedPluginMojo mojo = new PackageIsolatedPluginMojo();
        set(mojo, "project", project);
        set(mojo, "classesDirectory", temp.resolve("classes"));
        set(mojo, "stagingDirectory", staging);
        mojo.execute();
        assertFalse(Files.exists(staging));
    }

    @Test
    void packagesOnlyPrivateRuntimeArtifactsAndReplacesGeneratedResources() throws Exception {
        Path classes = temp.resolve("classes");
        Path metadata = Files.createDirectories(classes.resolve("META-INF/pacos/lib")).getParent();
        Files.writeString(metadata.resolve("lib/stale.jar"), "stale");
        Files.writeString(metadata.resolve("plugin-classpath.json"), "stale");
        Files.writeString(metadata.resolve("plugin.properties"), "preserve");
        Path archive = Files.writeString(temp.resolve("runtime.jar"), "abc");
        Artifact runtime = artifact("example", "runtime", Artifact.SCOPE_RUNTIME, "jar", "native");
        runtime.setFile(archive.toFile());
        MavenProject project = new MavenProject();
        project.setOriginalModel(new Model());
        project.setArtifacts(Set.of(runtime,
                artifact("org.pacos", "pacos-core", Artifact.SCOPE_PROVIDED, "jar", null),
                artifact("com.vaadin", "vaadin-dev", Artifact.SCOPE_PROVIDED, "jar", null),
                artifact("example", "test-only", Artifact.SCOPE_TEST, "jar", null),
                artifact("example", "system-only", Artifact.SCOPE_SYSTEM, "jar", null),
                artifact("example", "transitive-provided", Artifact.SCOPE_PROVIDED, "jar", null)));

        configuredMojo(project).execute();

        Path staged = temp.resolve("staging/META-INF/pacos");
        assertEquals(-1, Files.mismatch(archive, staged.resolve("lib/runtime-1.0-native.jar")));
        assertFalse(Files.exists(staged.resolve("lib/stale.jar")));
        assertEquals("preserve", Files.readString(staged.resolve("plugin.properties")));
        assertEquals("{\"formatVersion\":2,\"libraries\":[{\"gav\":\"example:runtime:1.0:native\","
                        + "\"path\":\"META-INF/pacos/lib/runtime-1.0-native.jar\","
                        + "\"sha256\":\"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad\"}]}",
                Files.readString(staged.resolve("plugin-classpath.json")));
    }

    @ParameterizedTest
    @CsvSource({
            "jar, sources, Unsupported classified dependency",
            "jar, @invalid, Unsupported classified dependency",
            "zip, , Unsupported private dependency",
            "jar, , Missing private archive"
    })
    void rejectsUnsupportedOrMissingPrivateArchives(String type, String classifier, String message) throws Exception {
        MavenProject project = new MavenProject();
        project.setArtifacts(Set.of(artifact("example", "runtime", Artifact.SCOPE_COMPILE, type, classifier)));

        var failure = assertThrows(MojoExecutionException.class, configuredMojo(project)::execute);

        assertTrue(failure.getMessage().contains(message));
        assertFalse(Files.exists(temp.resolve("staging/META-INF/pacos/plugin-classpath.json")));
    }

    @Test
    void rejectsDevelopmentDependencyWithRuntimeScope() throws Exception {
        MavenProject project = new MavenProject();
        project.setArtifacts(Set.of(
                artifact("com.vaadin", "vaadin-dev", Artifact.SCOPE_RUNTIME, "jar", null)));

        var failure = assertThrows(MojoExecutionException.class, configuredMojo(project)::execute);

        assertTrue(failure.getMessage().contains("Development dependency must use provided scope"));
    }

    @Test
    void rejectsExplicitlyProvidedDependencyOutsideHostContracts() throws Exception {
        MavenProject project = new MavenProject();
        Artifact provided = artifact("example", "unknown", Artifact.SCOPE_PROVIDED, "jar", null);
        project.setArtifacts(Set.of(provided));
        Dependency dependency = new Dependency();
        dependency.setGroupId(provided.getGroupId());
        dependency.setArtifactId(provided.getArtifactId());
        dependency.setScope(provided.getScope());
        Model original = new Model();
        original.addDependency(dependency);
        project.setOriginalModel(original);

        var failure = assertThrows(MojoExecutionException.class, configuredMojo(project)::execute);

        assertTrue(failure.getMessage().contains("Provided dependency is not a host contract"));
    }

    @Test
    void whenCallExecuteWithMismatchedPlatformVersionThenRejectPackaging() throws Exception {
        MavenProject project = new MavenProject();
        project.setArtifacts(Set.of(artifact("org.springframework", "spring-core", Artifact.SCOPE_COMPILE, "jar", null)));
        var failure = assertThrows(MojoExecutionException.class, configuredMojo(project)::execute);
        assertTrue(failure.getMessage().contains("Platform isolated dependency version mismatch"));
    }

    @Test
    void whenCallExecuteWithMatchingPlatformVersionThenExcludePlatformArtifact() throws Exception {
        MavenProject project = new MavenProject();
        String version;
        try (var input = org.pacos.config.packaging.PlatformIsolatedCatalog.class.getResourceAsStream("/META-INF/pacos/platform-isolated-versions-v1.txt")) {
            version = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines()
                    .filter(line -> line.startsWith("org.springframework:spring-core:"))
                    .findFirst().orElseThrow().split(":")[2];
        }
        Artifact spring = new DefaultArtifact("org.springframework", "spring-core", version, Artifact.SCOPE_COMPILE,
                "jar", null, new DefaultArtifactHandler("jar"));
        project.setArtifacts(Set.of(spring));
        configuredMojo(project).execute();
        assertTrue(Files.readString(temp.resolve("staging/META-INF/pacos/plugin-classpath.json")).contains("\"libraries\":[]"));
    }

    @Test
    void wrapsStagingIoFailure() throws Exception {
        Path blocked = Files.writeString(temp.resolve("blocked"), "file");
        PackageIsolatedPluginMojo mojo = configuredMojo(new MavenProject());
        set(mojo, "stagingDirectory", blocked.resolve("staging"));

        var failure = assertThrows(MojoExecutionException.class, mojo::execute);

        assertInstanceOf(IOException.class, failure.getCause());
    }

    @Test
    void rejectsMissingConfiguration() {
        var failure = assertThrows(MojoExecutionException.class, new PackageIsolatedPluginMojo()::execute);

        assertTrue(failure.getMessage().contains("requires a project, classes directory and staging directory"));
    }

    private PackageIsolatedPluginMojo configuredMojo(MavenProject project) throws Exception {
        PackageIsolatedPluginMojo mojo = new PackageIsolatedPluginMojo();
        set(mojo, "project", project);
        set(mojo, "classesDirectory", temp.resolve("classes"));
        set(mojo, "stagingDirectory", temp.resolve("staging"));
        return mojo;
    }

    private static Artifact artifact(String group, String name, String scope, String type, String classifier) {
        return new DefaultArtifact(group, name, "1.0", scope, type, classifier, new DefaultArtifactHandler(type));
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
