package com.company.invoiceagent.model;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.Instant;
import java.util.List;

/**
 * Final outcome of the invoice-processing pipeline for a single invoice,
 * including the rationale and any rule violations that led to it.
 */
@Data
@AllArgsConstructor
public class AgentDecision {

    /** Possible terminal outcomes of a decision. */
    public enum Outcome { APPROVED, REJECTED, PENDING_HUMAN_REVIEW }

    private String invoiceNumber;
    private Outcome outcome;
    private String rationale;
    private List<RuleViolation> violations;
    private boolean humanReviewInvolved;
    private Instant decidedAt;

    /**
     * Creates a rejected decision.
     *
     * @param invoiceNumber the invoice being decided
     * @param reason human-readable rationale for the rejection
     * @param violations rule violations backing the decision
     * @return a new {@link Outcome#REJECTED} decision timestamped now
     */
    public static AgentDecision rejected(String invoiceNumber, String reason, List<RuleViolation> violations) {
        return new AgentDecision(invoiceNumber, Outcome.REJECTED, reason, violations, false, Instant.now());
    }

    /**
     * Creates an approved decision.
     *
     * @param invoiceNumber the invoice being decided
     * @param reason human-readable rationale for the approval
     * @param violations rule violations recorded alongside the approval, if any
     * @return a new {@link Outcome#APPROVED} decision timestamped now
     */
    public static AgentDecision approved(String invoiceNumber, String reason, List<RuleViolation> violations) {
        return new AgentDecision(invoiceNumber, Outcome.APPROVED, reason, violations, false, Instant.now());
    }
}
