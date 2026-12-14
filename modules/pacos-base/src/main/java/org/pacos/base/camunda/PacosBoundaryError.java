package org.pacos.base.camunda;

/**
 * Used to resolve expected Bpmn error (check BpmnError)
 * @deprecated Retained for source and binary linkage compatibility only; unsupported by PacOS runtime since 3.8.
 * Use {@link org.pacos.base.automation.PacosBoundaryError}. Scheduled for removal in 4.0.
 */
@Deprecated(since = "3.8.0", forRemoval = true)
public class PacosBoundaryError extends RuntimeException {

    private final String errorCode;
    private final String errorMessage;

    public PacosBoundaryError(String errorCode, String errorMessage) {
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}
