package org.pacos.core.component.plugin.manager.runtime;

import java.util.UUID;

/**
 * Identity of a single activation, not of an installed artifact.
 */
public record PluginActivation(UUID id, String groupId, String artifactName, String version) {
}
