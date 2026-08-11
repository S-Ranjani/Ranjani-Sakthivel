package com.company.invoiceagent.persistence;

/**
 * Delivery state of an approved invoice against the downstream approval API. Tracked
 * separately from {@link ProcessState} and {@code AgentDecision.Outcome} because a
 * decision can be final while delivery is still pending, retrying, or failed.
 */
public enum DeliveryStatus {
    /** No delivery attempt has been made (e.g. not yet approved). */
    NOT_ATTEMPTED,
    /** A delivery attempt is currently running. */
    IN_PROGRESS,
    /** The downstream approval API accepted the invoice. */
    SUCCEEDED,
    /** The last delivery attempt failed; see {@code InvoiceRecord.deliveryError} for details. */
    FAILED
}
