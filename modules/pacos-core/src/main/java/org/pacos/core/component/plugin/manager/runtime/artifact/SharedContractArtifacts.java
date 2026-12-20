package org.pacos.core.component.plugin.manager.runtime.artifact;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Explicit V2 host contracts; coordinates identify archives, never their transitive closure. */
public final class SharedContractArtifacts {

    public static final List<String> IDS = List.of(
            "org.pacos:pacos-base",
            "org.pacos:pacos-common",
            "org.pacos:pacos-core",
            "org.pacos:pacos-config",
            "org.pacos:pacos-theme",
            "org.vaadin.addons.variable:variable-field",
            "com.vaadin:flow-server",
            "com.vaadin:flow-data",
            "com.vaadin:flow-html-components",
            "com.vaadin:vaadin-flow-components-base",
            "com.vaadin:vaadin-button-flow",
            "com.vaadin:vaadin-dialog-flow",
            "com.vaadin:vaadin-grid-flow",
            "com.vaadin:vaadin-ordered-layout-flow",
            "com.vaadin:vaadin-text-field-flow",
            "jakarta.servlet:jakarta.servlet-api",
            "jakarta.persistence:jakarta.persistence-api",
            "org.hibernate.orm:hibernate-core",
            "org.slf4j:slf4j-api",
            "tools.jackson.core:jackson-core",
            "tools.jackson.core:jackson-databind"
    );

    private SharedContractArtifacts() { }

    public static SharedHostContractIndex create(Map<String, Path> hostArtifacts) throws IOException {
        Set<String> missing = new LinkedHashSet<>(IDS);
        missing.removeAll(hostArtifacts.keySet());
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Missing shared contract artifacts: " + missing);
        }
        List<SharedHostContractIndex.Artifact> selected = new ArrayList<>();
        for (String id : IDS) {
            selected.add(new SharedHostContractIndex.Artifact(id, hostArtifacts.get(id)));
        }
        return SharedHostContractIndex.create(selected);
    }
}
