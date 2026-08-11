package com.company.invoiceagent.service;

import com.company.invoiceagent.config.BusinessRulesProperties;
import com.company.invoiceagent.model.Invoice;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RequiredFieldValidatorTest {
    private final BusinessRulesProperties rules = new BusinessRulesProperties();
    private final RequiredFieldValidator validator;

    RequiredFieldValidatorTest() {
        rules.setRequiredFields(List.of("vendor", "amount", "date", "invoiceNumber"));
        validator = new RequiredFieldValidator(rules);
    }

    @Test
    void completeInvoiceHasNoMissingFields() {
        Invoice invoice = new Invoice();
        invoice.setVendor("Acme Corp");
        invoice.setAmount(new BigDecimal("100.00"));
        invoice.setDate(LocalDate.now());
        invoice.setInvoiceNumber("INV-1");

        assertThat(validator.missing(invoice)).isEmpty();
    }

    @Test
    void reportsEachBlankOrNullRequiredField() {
        Invoice invoice = new Invoice();
        invoice.setVendor("  ");
        invoice.setAmount(new BigDecimal("100.00"));
        // date left null, invoiceNumber left null

        assertThat(validator.missing(invoice)).containsExactlyInAnyOrder("vendor", "date", "invoiceNumber");
    }

    @Test
    void nullInvoiceIsMissingEveryRequiredField() {
        assertThat(validator.missing(null)).containsExactlyInAnyOrderElementsOf(rules.getRequiredFields());
    }
}
