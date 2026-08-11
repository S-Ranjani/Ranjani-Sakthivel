package com.company.invoiceagent.api;

import com.company.invoiceagent.model.AgentDecision;
import com.company.invoiceagent.model.Invoice;
import com.company.invoiceagent.model.RuleViolation;
import com.company.invoiceagent.persistence.DeliveryStatus;
import com.company.invoiceagent.persistence.ProcessState;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Full state of an invoice as returned by the API: extracted fields, categorization,
 * rule validation results, decision outcome, review metadata, and delivery status.
 */
public record InvoiceResponse(
        UUID id,
        ProcessState state,
        AgentDecision.Outcome outcome,
        String invoiceNumber,
        String vendor,
        BigDecimal amount,
        LocalDate invoiceDate,
        String category,
        Invoice invoice,
        String parser,
        Double extractionConfidence,
        List<String> missingFields,
        Map<String, Double> fieldConfidences,
        Double categoryConfidence,
        Boolean categoryAnomalous,
        String categoryBasis,
        List<String> allowedCategories,
        List<RuleViolation> violations,
        boolean humanReview,
        String reviewedBy,
        String reviewReason,
        String summary,
        String processingFailure,
        DeliveryStatus deliveryStatus,
        int deliveryAttempts,
        String deliveryError,
        Instant deliveryAttemptedAt,
        Instant createdAt,
        Instant updatedAt,
        Instant decidedAt,
        Instant deliveredAt) {
}
