package org.pacos.core.component.plugin.manager.runtime;

import java.util.HashSet;
import java.util.Set;

/**
 * Class and resource visibility for a single activation.
 * Isolation is a dependency boundary, not a security sandbox.
 */
public final class PluginClassLoadingPolicy {

    private static final String SERVICES = "META-INF/services/";
    private static final Set<String> SHARED_PACKAGES = Set.of(
            "java.", "jakarta.", "org.pacos.base.", "org.pacos.common.",
            "org.pacos.core.", "org.pacos.config.", "com.vaadin.",
            "org.vaadin.addons.variablefield.", "org.slf4j.", "org.hibernate.",
            "com.fasterxml.jackson.annotation.", "tools.jackson.");
    private static final Set<String> PRIVATE_LIBRARIES = Set.of(
            "org.springframework.", "org.aopalliance.", "org.flywaydb.",
            "org.hsqldb.", "com.zaxxer.hikari.", "com.fasterxml.jackson.core.",
            "com.fasterxml.jackson.databind.", "com.fasterxml.jackson.dataformat.",
            "com.fasterxml.jackson.datatype.");

    private final Set<String> privatePackages;
    private final Set<String> privateResourcePrefixes;
    private final Set<String> sharedPackages;

    private PluginClassLoadingPolicy(Set<String> privatePackages, Set<String> privateResourcePrefixes,
                                     Set<String> sharedPackages) {
        this.privatePackages = Set.copyOf(privatePackages);
        this.privateResourcePrefixes = Set.copyOf(privateResourcePrefixes);
        this.sharedPackages = Set.copyOf(sharedPackages);
    }

    public static PluginClassLoadingPolicy legacy() {
        return new PluginClassLoadingPolicy(Set.of(), Set.of(), Set.of());
    }

    public static PluginClassLoadingPolicy isolated(String pluginName) {
        if (pluginName == null || !pluginName.matches("[a-z][a-z0-9]*")) {
            throw new IllegalArgumentException("Invalid isolated plugin package name");
        }
        var packages = new HashSet<>(PRIVATE_LIBRARIES);
        packages.add("org.pacos.plugin." + pluginName + ".");
        packages.add("org.pacos.runtime.spring.");
        if ("apinity".equals(pluginName)) {
            packages.add("io.swagger.");
        }
        return new PluginClassLoadingPolicy(packages,
                Set.of("META-INF/spring.", "META-INF/spring/", "db/migration/" + pluginName + "/",
                        pluginName + "-module.properties"), SHARED_PACKAGES);
    }

    boolean isLocalClass(String name) {
        return privatePackages.stream().anyMatch(name::startsWith);
    }

    boolean isSharedClass(String name) {
        return sharedPackages.stream().anyMatch(name::startsWith);
    }

    boolean isLocalResource(String name) {
        if (privateResourcePrefixes.stream().anyMatch(name::startsWith)) {
            return true;
        }
        if (name.startsWith(SERVICES)) {
            return isLocalClass(name.substring(SERVICES.length()));
        }
        return privatePackages.stream().map(prefix -> prefix.replace('.', '/')).anyMatch(name::startsWith);
    }

    boolean isSharedResource(String name) {
        return name.endsWith(".class") && isSharedClass(name.replace('/', '.'));
    }
}
