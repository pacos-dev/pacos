package org.pacos.base.camunda;

import java.util.List;

/**
 * Automation SPI implementations owned by one active plugin. A consumer must
 * release these references and drain its calls before allowing plugin removal.
 * @deprecated Retained for source and binary linkage compatibility only; unsupported by PacOS runtime since 3.8.
 * Use {@link org.pacos.base.automation.AutomationExtensions}. Scheduled for removal in 4.0.
 */
@Deprecated(since = "3.8.0", forRemoval = true)
public record AutomationExtensions(List<ExecutableBlock<?>> blocks,
                                   List<AutomationExecutionListener> cleanupListeners) {

    public AutomationExtensions {
        blocks = List.copyOf(blocks);
        cleanupListeners = List.copyOf(cleanupListeners);
    }
}
