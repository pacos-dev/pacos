package org.pacos.core.component.token.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.pacos.base.exception.PacosException;
import org.pacos.base.security.PermissionScope;
import org.pacos.core.component.plugin.manager.runtime.PermissionDefinition;
import org.pacos.core.component.plugin.manager.runtime.PluginActivation;
import org.springframework.stereotype.Component;

/** Active plugin API permissions, retaining scalar activation metadata only. */
@Component
public class ApiPermissionCatalog {

    private static final String API_SEGMENT = ".api.";

    private final Map<UUID, Entry> entries = new HashMap<>();

    public synchronized void validate(PluginActivation activation, Set<PermissionDefinition> definitions) {
        validatedKeys(activation, definitions);
    }

    public synchronized void register(PluginActivation activation, Set<PermissionDefinition> definitions) {
        entries.put(activation.id(), new Entry(activation.artifactName(), validatedKeys(activation, definitions)));
    }

    private Set<String> validatedKeys(PluginActivation activation, Set<PermissionDefinition> definitions) {
        var api = definitions.stream().filter(p -> p.getScope() == PermissionScope.API).toList();
        var keys = api.stream().map(PermissionDefinition::getKey).collect(Collectors.toUnmodifiableSet());
        if (keys.size() != api.size() || keys.stream().anyMatch(key ->
                !key.startsWith(activation.artifactName() + API_SEGMENT)
                        || !isApiKey(key))) {
            throw new PacosException("Invalid API permission definitions for " + activation.artifactName());
        }
        Entry previous = entries.get(activation.id());
        if (previous != null && (!previous.owner().equals(activation.artifactName())
                || !previous.keys().equals(keys))) {
            throw new PacosException("API permission activation cannot be redefined");
        }
        if (entries.entrySet().stream().anyMatch(e -> !e.getKey().equals(activation.id())
                && (e.getValue().owner().equals(activation.artifactName())
                || e.getValue().keys().stream().anyMatch(keys::contains)))) {
            throw new PacosException("Conflicting API permission activation");
        }
        return keys;
    }

    private static boolean isApiKey(String key) {
        if (key.isEmpty() || !isLowercaseLetter(key.charAt(0))) {
            return false;
        }
        for (int i = 1; i < key.length(); i++) {
            char c = key.charAt(i);
            if (!isLowercaseLetter(c) && !(c >= '0' && c <= '9') && c != '.' && c != '-') {
                return false;
            }
        }
        for (int index = key.indexOf(API_SEGMENT, 1); index >= 0; index = key.indexOf(API_SEGMENT, index + 1)) {
            int suffixStart = index + API_SEGMENT.length();
            if (suffixStart < key.length() && isLowercaseLetter(key.charAt(suffixStart))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLowercaseLetter(char c) {
        return c >= 'a' && c <= 'z';
    }

    public synchronized void remove(PluginActivation activation) {
        entries.remove(activation.id());
    }

    public synchronized Set<String> keysFor(UUID activationId, String owner) {
        Entry entry = entries.get(activationId);
        return entry != null && entry.owner().equals(owner) ? entry.keys() : Set.of();
    }

    public synchronized Set<String> activeKeys() {
        return entries.values().stream().flatMap(e -> e.keys().stream()).collect(Collectors.toUnmodifiableSet());
    }

    private record Entry(String owner, Set<String> keys) {
    }
}
