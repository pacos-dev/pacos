package org.pacos.base.automation;

import java.util.Optional;

/**
 * Basic block data
 */
public interface BlockMetadata {

    default Optional<BlockIcon> icon() {
        return Optional.empty();
    }

    /**
     * @return name displayed on UI
     */
    String name();

    /**
     * Stable, non-blank block type used by scenario definitions and engine discovery.
     * Must be unique across registered blocks and remain stable across plugin updates.
     * It is not a bean name, class name or display label.
     */
    String blockType();

    /**
     * The group in which this block will be placed. A tree will be created in the view based on this value.
     */
    String[] group();

    /**
     * Returns a list of variable names that will be generated during block processing. This is a helper list that will
     * be included in the view when displaying the block.
     */
    ResultVariable[] resultVariables();
}
