package com.company.invoiceagent.persistence;

/**
 * Progress of an invoice record through the processing pipeline. Distinct from
 * {@code AgentDecision.Outcome}, which tracks the business decision itself rather than
 * pipeline progress.
 */
public enum ProcessState {
    /** The pipeline is actively running (extraction, validation, decision) for this record. */
    PROCESSING,
    /** The pipeline stopped and is waiting for a human to approve or reject it. */
    PENDING_REVIEW,
    /** A final outcome (approved or rejected) has been recorded, by the engine or a human. */
    DECIDED,
    /** An unexpected error stopped the pipeline before a decision could be made. */
    FAILED
}
