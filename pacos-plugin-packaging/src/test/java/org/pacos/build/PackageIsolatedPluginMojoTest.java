package org.pacos.build;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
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

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
