package com.company.invoiceagent.exception;

/**
 * Unchecked exception thrown when a tool invocation fails. Allows callers to
 * distinguish tool-execution failures from unrelated runtime errors.
 */
public class ToolExecutionException extends RuntimeException {
    private final String toolName;

    /**
     * Creates the exception with an underlying cause.
     *
     * @param toolName name of the tool that failed
     * @param message  description of the failure
     * @param cause    underlying cause of the failure
     */
    public ToolExecutionException(String toolName, String message, Throwable cause) {
        super(message, cause);
        this.toolName = toolName;
    }

    /**
     * Creates the exception without an underlying cause.
     *
     * @param toolName name of the tool that failed
     * @param message  description of the failure
     */
    public ToolExecutionException(String toolName, String message) {
        super(message);
        this.toolName = toolName;
    }

    /**
     * Returns the name of the tool that failed.
     *
     * @return the tool name
     */
    public String getToolName() {
        return toolName;
    }
}
