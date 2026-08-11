package com.company.invoiceagent.api;

import com.company.invoiceagent.model.AgentDecision;
import com.company.invoiceagent.model.Invoice;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Payload submitted by a human reviewer to resolve an invoice flagged for manual review.
 * {@code correctedInvoice}, if present, overrides the extracted invoice data before the
 * decision is applied.
 */
public record ReviewRequest(
        @NotNull AgentDecision.Outcome outcome,
        @NotBlank String reviewer,
        @NotBlank String reason,
        Invoice correctedInvoice) {
}
