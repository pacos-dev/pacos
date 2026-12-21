package org.pacos.core.component.plugin.manager.runtime;

import java.util.List;

/** Parsed, versioned Isolated V2 classpath declaration. */
public record PluginClasspathDescriptor(int formatVersion, List<Library> libraries) {

    public static final String ENTRY = "META-INF/pacos/plugin-classpath.json";
    public static final int VERSION = 2;

    public PluginClasspathDescriptor {
        libraries = List.copyOf(libraries);
    }

    public record Library(String gav, String path, String sha256) { }
}
