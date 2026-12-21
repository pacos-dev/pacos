package org.pacos.core.component.plugin.manager.runtime;

import java.io.IOException;
import java.util.Arrays;

import org.pacos.core.component.plugin.manager.data.PluginJar;

/** Selects the artifact format before any runtime resources are prepared. */
public enum PluginRuntimeFormat {
    LEGACY, ISOLATED_V1, ISOLATED_V2;

    public static PluginRuntimeFormat detect(PluginJar archive, String artifactName) throws IOException {
        if (archive.hasV2Descriptor()) {
            return ISOLATED_V2;
        }
        boolean forced = Arrays.stream(System.getProperty("pacos.plugin.isolated-runtimes", "").split(","))
                .map(String::strip).filter(name -> !name.isEmpty()).anyMatch(artifactName::equals);
        return forced || archive.hasPrivateLibraries() ? ISOLATED_V1 : LEGACY;
    }
}
