package org.pacos.base.camunda;

/**
 * Basic block data
 * @deprecated Retained for source and binary linkage compatibility only; unsupported by PacOS runtime since 3.8.
 * Use {@link org.pacos.base.automation.BlockMetadata}. Scheduled for removal in 4.0.
 */
// Retain the legacy binary/source contract until its scheduled removal in PacOS 4.0.
@SuppressWarnings("java:S1133")
@Deprecated(since = "3.8.0", forRemoval = true)
public interface BlockMetadata {

    /**
     * @return name displayed on UI
     */
    String name();

    /**
     * @return This name will be used by camunda to identify the bean on which the execute method will be called.
     * To correctly bind serviceTask to a specific bean, fill in the field
     * camundaDelegateExpresion = ${delegates['camundaDelegateName']}
     * This field must be unique in the whole application, otherwise will be overwritten by another implementation
     */
    String camundaDelegateName();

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
