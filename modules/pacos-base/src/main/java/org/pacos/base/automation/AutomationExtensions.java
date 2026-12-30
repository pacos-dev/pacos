package org.pacos.base.automation;

import java.util.List;

/**
 * Automation SPI implementations owned by one active plugin or by the main
 * application context. A consumer must drain its calls and release these
 * references before their owner is shut down.
 */
public record AutomationExtensions(List<ExecutableBlock<?>> blocks,
                                   List<AutomationExecutionListener> cleanupListeners) {

    public AutomationExtensions {
        blocks = List.copyOf(blocks);
        cleanupListeners = List.copyOf(cleanupListeners);
    }
}
