package com.company.invoiceagent.model;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * Namespace class grouping the value objects that flow between pipeline stages
 * (extract, categorize, validate, decide). These types have no independent meaning
 * outside that sequence, so they are nested here rather than given separate top-level files.
 */
public final class PipelineResult {
    private PipelineResult() {
    }

    /**
     * Output of {@code CategoryAnomalyTool}: the proposed category for an invoice, the
     * confidence in that assignment, and whether it is anomalous for the vendor/context.
     * This class only reports the assessment; {@code RuleValidatorTool} is responsible for
     * turning {@code anomalous == true} into an actual rule violation, at a severity based
     * on the anomaly confidence.
     *
     * @param proposedCategory best-guess category (upper-cased/normalized), e.g. "SOFTWARE"
     * @param confidence confidence in {@code proposedCategory}, in the range [0.0, 1.0]
     * @param anomalous whether this category is surprising for the vendor/context
     * @param allowedCategories categories compared against (vendor history, or a fallback list)
     * @param basis human-readable explanation of where {@code allowedCategories} came from
     */
    public record CategoryAssessment(
            String proposedCategory,
            double confidence,
            boolean anomalous,
            List<String> allowedCategories,
            String basis
    ) {
    }

    /**
     * Output of {@code DocumentParserTool}. Carries the parsed {@link Invoice} together with
     * a confidence score and any fields that could not be extracted, so the orchestrator can
     * decide whether the extraction is good enough to proceed automatically or needs human review.
     */
    @Data
    @AllArgsConstructor
    public static class ExtractionResult {
        private Invoice invoice;
        /** Overall extraction confidence, in the range [0.0, 1.0]. */
        private double confidence;
        private List<String> missingFields;
        private String parserUsed;
        private Map<String, Double> fieldConfidences;
    }

    /**
     * Aggregated result of running the rule-validation stage against an invoice.
     */
    @Data
    @AllArgsConstructor
    public static class ValidationResult {
        private List<RuleViolation> violations;
        private boolean isDuplicate;

        /**
         * @return true if any recorded violation has {@link RuleViolation.Severity#CRITICAL} severity
         */
        public boolean hasCriticalViolation() {
            return violations.stream()
                    .anyMatch(v -> v.getSeverity() == RuleViolation.Severity.CRITICAL);
        }

        /**
         * @return true if the invoice is a duplicate, or has any violation more severe than
         *         {@link RuleViolation.Severity#INFO}
         */
        public boolean hasActionableViolation() {
            return isDuplicate || violations.stream()
                    .anyMatch(v -> v.getSeverity() != RuleViolation.Severity.INFO);
        }
    }
}
