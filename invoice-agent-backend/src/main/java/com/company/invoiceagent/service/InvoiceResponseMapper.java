package com.company.invoiceagent.service;

import com.company.invoiceagent.api.InvoiceResponse;
import com.company.invoiceagent.model.Invoice;
import com.company.invoiceagent.model.RuleViolation;
import com.company.invoiceagent.persistence.InvoiceRecord;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Converts persisted {@link InvoiceRecord} entities into {@link InvoiceResponse} API
 * DTOs, deserializing the JSON columns that hold invoice, category, and violation data.
 */
@Component
public class InvoiceResponseMapper {
    private final ObjectMapper mapper;

    public InvoiceResponseMapper(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * Builds an {@link InvoiceResponse} from the given record.
     *
     * @param record the persisted invoice record
     * @return the corresponding API response
     */
    public InvoiceResponse toResponse(InvoiceRecord record) {
        return new InvoiceResponse(
                record.getId(), record.getState(), record.getOutcome(), record.getInvoiceNumber(),
                record.getVendor(), record.getAmount(), record.getInvoiceDate(), record.getCategory(),
                read(record.getInvoiceJson(), Invoice.class), record.getParserUsed(),
                record.getExtractionConfidence(), readList(record.getMissingFieldsJson(), String.class),
                readMap(record.getFieldConfidencesJson()), record.getCategoryConfidence(),
                record.getCategoryAnomalous(), record.getCategoryBasis(),
                readList(record.getAllowedCategoriesJson(), String.class),
                readList(record.getViolationsJson(), RuleViolation.class), record.isHumanReview(),
                record.getReviewedBy(), record.getReviewReason(), record.getSummary(),
                record.getFailureReason(), record.getDeliveryStatus(), record.getDeliveryAttempts(),
                record.getDeliveryError(), record.getDeliveryAttemptedAt(), record.getCreatedAt(),
                record.getUpdatedAt(), record.getDecidedAt(), record.getDeliveredAt());
    }
    /** Deserializes a JSON string into an instance of {@code type}, or {@code null} on failure or blank input. */
    private <T> T read(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return mapper.readValue(json, type);
        } catch (Exception ex) {
            return null;
        }
    }

    /** Deserializes a JSON array into a list of {@code type}, or an empty list on failure or blank input. */
    private <T> List<T> readList(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return mapper.readValue(json, mapper.getTypeFactory().constructCollectionType(List.class, type));
        } catch (Exception ex) {
            return List.of();
        }
    }

    /** Deserializes a JSON object into a string-to-double map, or an empty map on failure or blank input. */
    private Map<String, Double> readMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return mapper.readValue(json, new TypeReference<>() {
            });
        } catch (Exception ex) {
            return Map.of();
        }
    }
}
