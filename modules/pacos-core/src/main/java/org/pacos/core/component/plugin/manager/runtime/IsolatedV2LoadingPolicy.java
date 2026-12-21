package org.pacos.core.component.plugin.manager.runtime;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.pacos.core.component.plugin.manager.runtime.artifact.PluginArtifactOwnership;
import org.pacos.core.component.plugin.manager.runtime.artifact.SharedHostContractIndex;

/** Delegation decisions for an already validated V2 artifact. */
public final class IsolatedV2LoadingPolicy {

    private static final String BRIDGE_PACKAGE = "org.pacos.runtime.spring.";
    private static final String SERVICES = "META-INF/services/";

    private final PluginArtifactOwnership ownership;
    private final SharedHostContractIndex host;

    public IsolatedV2LoadingPolicy(PluginArtifactOwnership ownership, SharedHostContractIndex host) {
        if (!ownership.valid()) {
            throw new IllegalArgumentException("Invalid V2 ownership: " + ownership.diagnostics());
        }
        this.ownership = ownership;
        this.host = host;
    }

    boolean isPrivateBridge(String name) {
        return name.startsWith(BRIDGE_PACKAGE);
    }

    PluginArtifactOwnership.Owner classOwner(String name) {
        return isPrivateBridge(name)
                ? PluginArtifactOwnership.Owner.PRIVATE : ownership.classOwnership(name).owner();
    }

    List<URL> resources(String name) {
        List<URL> result = new ArrayList<>();
        boolean service = name.startsWith(SERVICES);
        boolean sharedService = service
                && ownership.classOwnership(name.substring(SERVICES.length())).owner()
                == PluginArtifactOwnership.Owner.SHARED;
        boolean sharedClass = name.endsWith(".class")
                && ownership.classOwnership(name.substring(0, name.length() - 6).replace('/', '.')).owner()
                == PluginArtifactOwnership.Owner.SHARED;
        if (sharedService || sharedClass) {
            host.resources().getOrDefault(name, List.of()).forEach(entry ->
                    result.add(jarUrl(entry.source(), entry.effectiveEntry())));
        }
        if (!sharedClass) {
            ownership.resources().getOrDefault(name, List.of()).forEach(entry ->
                    result.add(jarUrl(entry.source(), entry.effectiveEntry())));
        }
        if (!service && !sharedClass && result.isEmpty()) {
            host.resources().getOrDefault(name, List.of()).forEach(entry ->
                    result.add(jarUrl(entry.source(), entry.effectiveEntry())));
        }
        if (result.isEmpty() && !service && !name.endsWith("/") && !name.endsWith(".class")) {
            return resources(name + "/");
        }
        return List.copyOf(result);
    }

    private static URL jarUrl(Path archive, String entry) {
        try {
            if (Files.isDirectory(archive)) {
                return archive.resolve(entry).toUri().toURL();
            }
            return URI.create("jar:" + archive.toUri() + "!/" + entry).toURL();
        } catch (MalformedURLException failure) {
            throw new IllegalArgumentException("Invalid indexed resource " + archive + "!/" + entry, failure);
        }
    }
}
