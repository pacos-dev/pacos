package org.pacos.base.automation;

/**
 * Signals an expected business error that the scenario may handle by error code.
 */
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
