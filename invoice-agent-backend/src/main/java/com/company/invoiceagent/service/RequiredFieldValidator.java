package com.company.invoiceagent.service;

import com.company.invoiceagent.config.BusinessRulesProperties;
import com.company.invoiceagent.model.Invoice;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Checks an {@link Invoice} for missing mandatory fields, based on the field names
 * configured in {@link BusinessRulesProperties}.
 */
@Component
public class RequiredFieldValidator {
    private static final Set<String> SUPPORTED = Set.of(
            "vendor", "amount", "date", "invoiceNumber", "lineItems", "category");

    private final BusinessRulesProperties rules;

    public RequiredFieldValidator(BusinessRulesProperties rules) {
        this.rules = rules;
    }

    /**
     * Verifies at startup that the configured required fields are all recognized.
     *
     * @throws IllegalStateException if any configured field name is not supported
     */
    @PostConstruct
    void validateConfiguration() {
        Set<String> unknown = new LinkedHashSet<>(rules.getRequiredFields());
        unknown.removeAll(SUPPORTED);
        if (!unknown.isEmpty()) {
            throw new IllegalStateException("Unknown invoice.rules.required-fields: " + unknown
                    + ". Supported fields are " + SUPPORTED);
        }
    }

    /**
     * Returns the configured required fields that are absent from the given invoice.
     *
     * @param invoice the invoice to check; if {@code null}, all required fields are reported missing
     * @return the names of missing required fields
     */
    public List<String> missing(Invoice invoice) {
        List<String> missing = new ArrayList<>();
        if (invoice == null) {
            return List.copyOf(rules.getRequiredFields());
        }
        for (String field : rules.getRequiredFields()) {
            if (!present(invoice, field)) {
                missing.add(field);
            }
        }
        return List.copyOf(missing);
    }
    /**
     * Checks whether a single named field is populated on the given invoice.
     *
     * @param invoice the invoice to check
     * @param field one of the {@link #supportedFields()} names
     * @return {@code true} if the field is present and non-blank/non-empty
     */
    public boolean present(Invoice invoice, String field) {
        return switch (field) {
            case "vendor" -> invoice.getVendor() != null && !invoice.getVendor().isBlank();
            case "amount" -> invoice.getAmount() != null;
            case "date" -> invoice.getDate() != null;
            case "invoiceNumber" -> invoice.getInvoiceNumber() != null && !invoice.getInvoiceNumber().isBlank();
            case "lineItems" -> invoice.getLineItems() != null && !invoice.getLineItems().isEmpty();
            case "category" -> invoice.getCategory() != null && !invoice.getCategory().isBlank();
            default -> false;
        };
    }

    /** Returns the set of field names this validator recognizes. */
    public Set<String> supportedFields() {
        return SUPPORTED;
    }
}
