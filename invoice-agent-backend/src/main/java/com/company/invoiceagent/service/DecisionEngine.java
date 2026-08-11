package com.company.invoiceagent.service;

import com.company.invoiceagent.config.BusinessRulesProperties;
import com.company.invoiceagent.model.AgentDecision;
import com.company.invoiceagent.model.PipelineResult.ExtractionResult;
import com.company.invoiceagent.model.Invoice;
import com.company.invoiceagent.model.PipelineResult.ValidationResult;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Applies deterministic business policy to extraction and validation results,
 * producing an {@code APPROVED}, {@code REJECTED}, or {@code PENDING_HUMAN_REVIEW}
 * decision. Uses only pre-computed facts (confidence scores, rule violations) and
 * performs no AI calls, so decisions are reproducible and explainable.
 */
@Component
public class DecisionEngine {

    private final BusinessRulesProperties rules;

    public DecisionEngine(BusinessRulesProperties rules) {
        this.rules = rules;
    }

    /**
     * Derives an {@link AgentDecision} from an invoice's extraction and validation results.
     *
     * @param extraction the extracted invoice data and its confidence
     * @param validation the rule violations found for the invoice
     * @return the decision, including outcome, rationale, and violations
     */
    public AgentDecision decide(ExtractionResult extraction, ValidationResult validation) {
        Invoice invoice = extraction.getInvoice();
        List<com.company.invoiceagent.model.RuleViolation> violations = validation.getViolations();

        AgentDecision.Outcome outcome = decideOutcome(extraction, validation);
        String rationale = rationaleFor(outcome);

        return new AgentDecision(
                invoice.getInvoiceNumber(),
                outcome,
                rationale,
                violations,
                false,
                Instant.now());
    }

    /**
     * Determines the outcome by applying policy rules in priority order:
     * <ol>
     *   <li>Any CRITICAL rule violation (duplicate, blacklisted vendor, over the hard
     *       limit, etc.) results in {@code REJECTED}, regardless of other factors.</li>
     *   <li>Otherwise, a confidence score below the configured threshold, or an
     *       actionable WARNING-level violation, results in {@code PENDING_HUMAN_REVIEW}.</li>
     *   <li>Otherwise the invoice is {@code APPROVED}.</li>
     * </ol>
     */
    private AgentDecision.Outcome decideOutcome(ExtractionResult extraction, ValidationResult validation) {
        if (validation.hasCriticalViolation()) {
            return AgentDecision.Outcome.REJECTED;
        }

        boolean confidenceTooLow = extraction.getConfidence() < rules.getMinConfidenceForAutoDecision();
        if (confidenceTooLow || validation.hasActionableViolation()) {
            return AgentDecision.Outcome.PENDING_HUMAN_REVIEW;
        }

        return AgentDecision.Outcome.APPROVED;
    }

    /** Returns a human-readable rationale string for the given outcome. */
    private String rationaleFor(AgentDecision.Outcome outcome) {
        return switch (outcome) {
            case APPROVED -> "All deterministic controls passed.";
            case REJECTED -> "One or more critical controls failed.";
            case PENDING_HUMAN_REVIEW -> "A warning or low-confidence extraction requires human review.";
        };
    }
}
