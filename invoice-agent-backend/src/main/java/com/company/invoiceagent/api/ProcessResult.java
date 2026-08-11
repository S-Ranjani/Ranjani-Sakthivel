package com.company.invoiceagent.api;

/**
 * Result of {@code InvoiceOrchestrator.process(...)}: the response body to return,
 * and whether the submission was new or an idempotent replay of a prior request
 * (used by the controller to choose between 202 Accepted and 200 OK).
 */
public record ProcessResult(
        InvoiceResponse response,
        boolean existing
) {
}
