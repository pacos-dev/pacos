package org.pacos.base.automation;

import java.util.List;

/**
 * Automation SPI implementations owned by one active plugin. A consumer must
 * release these references and drain its calls before allowing plugin removal.
 */
public record AutomationExtensions(List<ExecutableBlock<?>> blocks,
                                   List<AutomationExecutionListener> cleanupListeners) {

    public AutomationExtensions {
        blocks = List.copyOf(blocks);
        cleanupListeners = List.copyOf(cleanupListeners);
    }
}
