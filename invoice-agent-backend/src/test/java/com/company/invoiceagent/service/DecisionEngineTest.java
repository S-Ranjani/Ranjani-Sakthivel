package com.company.invoiceagent.service;

import com.company.invoiceagent.config.BusinessRulesProperties;
import com.company.invoiceagent.model.AgentDecision;
import com.company.invoiceagent.model.PipelineResult.ExtractionResult;
import com.company.invoiceagent.model.Invoice;
import com.company.invoiceagent.model.RuleViolation;
import com.company.invoiceagent.model.PipelineResult.ValidationResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DecisionEngine is a pure function (no mocks needed): same inputs always produce the
 * same AgentDecision.Outcome. These tests exercise every branch of its if/else chain.
 */
class DecisionEngineTest {
    private final BusinessRulesProperties rules = new BusinessRulesProperties();
    private final DecisionEngine engine = new DecisionEngine(rules);

    @Test
    void approvesWhenNoViolationsAndConfidenceIsHigh() {
        ExtractionResult extraction = extractionWithConfidence(0.95);
        ValidationResult validation = new ValidationResult(List.of(), false);

        AgentDecision decision = engine.decide(extraction, validation);

        assertThat(decision.getOutcome()).isEqualTo(AgentDecision.Outcome.APPROVED);
    }

    @Test
    void rejectsWhenACriticalViolationExists() {
        ExtractionResult extraction = extractionWithConfidence(0.95);
        ValidationResult validation = new ValidationResult(
                List.of(new RuleViolation("VENDOR_BLACKLIST", "blacklisted", RuleViolation.Severity.CRITICAL)),
                false);

        AgentDecision decision = engine.decide(extraction, validation);

        assertThat(decision.getOutcome()).isEqualTo(AgentDecision.Outcome.REJECTED);
    }

    @Test
    void routesToHumanReviewWhenExtractionConfidenceIsBelowThreshold() {
        ExtractionResult extraction = extractionWithConfidence(0.5);
        ValidationResult validation = new ValidationResult(List.of(), false);

        AgentDecision decision = engine.decide(extraction, validation);

        assertThat(decision.getOutcome()).isEqualTo(AgentDecision.Outcome.PENDING_HUMAN_REVIEW);
    }

    @Test
    void routesToHumanReviewWhenAnActionableWarningExists() {
        ExtractionResult extraction = extractionWithConfidence(0.95);
        ValidationResult validation = new ValidationResult(
                List.of(new RuleViolation("AMOUNT_REVIEW", "over normal threshold", RuleViolation.Severity.WARNING)),
                false);

        AgentDecision decision = engine.decide(extraction, validation);

        assertThat(decision.getOutcome()).isEqualTo(AgentDecision.Outcome.PENDING_HUMAN_REVIEW);
    }

    @Test
    void infoOnlyViolationsDoNotBlockApproval() {
        ExtractionResult extraction = extractionWithConfidence(0.95);
        ValidationResult validation = new ValidationResult(
                List.of(new RuleViolation("SOME_INFO", "just fyi", RuleViolation.Severity.INFO)),
                false);

        AgentDecision decision = engine.decide(extraction, validation);

        assertThat(decision.getOutcome()).isEqualTo(AgentDecision.Outcome.APPROVED);
    }

    private ExtractionResult extractionWithConfidence(double confidence) {
        Invoice invoice = new Invoice();
        invoice.setInvoiceNumber("INV-1");
        return new ExtractionResult(invoice, confidence, List.of(), "json", Map.of());
    }
}
