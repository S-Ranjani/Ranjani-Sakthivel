package com.company.invoiceagent.tools;

import com.company.invoiceagent.config.BusinessRulesProperties;
import com.company.invoiceagent.model.PipelineResult.CategoryAssessment;
import com.company.invoiceagent.model.Invoice;
import com.company.invoiceagent.model.RuleViolation;
import com.company.invoiceagent.model.PipelineResult.ValidationResult;
import com.company.invoiceagent.persistence.DeliveryStatus;
import com.company.invoiceagent.persistence.InvoiceRecordRepository;
import com.company.invoiceagent.persistence.ProcessState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RuleValidatorToolTest {
    @Mock
    private InvoiceRecordRepository records;

    private BusinessRulesProperties rules;
    private RuleValidatorTool validator;
    private static final CategoryAssessment NON_ANOMALOUS =
            new CategoryAssessment("SOFTWARE", 0.9, false, List.of("SOFTWARE"), "history");

    @BeforeEach
    void setUp() {
        rules = new BusinessRulesProperties();
        rules.setBlacklist(List.of("Blocked Vendor Ltd"));
        validator = new RuleValidatorTool(rules, records);
    }

    private void allowNoDuplicates() {
        when(records.existsByVendorIgnoreCaseAndInvoiceNumberIgnoreCaseAndCreatedAtAfterAndIdNotAndStateInAndOutcomeNotAndDeliveryStatusNot(
                anyString(), anyString(), any(), any(), any(), any(), any()))
                .thenReturn(false);
    }

    private Invoice validInvoice() {
        Invoice invoice = new Invoice();
        invoice.setVendor("Acme Corp");
        invoice.setInvoiceNumber("INV-1");
        invoice.setAmount(new BigDecimal("100.00"));
        invoice.setDate(LocalDate.now());
        return invoice;
    }

    @Test
    void cleanInvoiceHasNoViolations() {
        allowNoDuplicates();
        Invoice invoice = validInvoice();

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, NON_ANOMALOUS);

        assertThat(result.getViolations()).isEmpty();
        assertThat(result.hasCriticalViolation()).isFalse();
    }

    @Test
    void negativeAmountIsCritical() {
        allowNoDuplicates();
        Invoice invoice = validInvoice();
        invoice.setAmount(new BigDecimal("-1"));

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, NON_ANOMALOUS);

        assertThat(result.getViolations())
                .extracting(RuleViolation::getRuleName)
                .contains("NEGATIVE_AMOUNT");
        assertThat(result.hasCriticalViolation()).isTrue();
    }

    @Test
    void amountOverHardRejectThresholdIsCritical() {
        allowNoDuplicates();
        Invoice invoice = validInvoice();
        invoice.setAmount(rules.getHardRejectThreshold().add(BigDecimal.ONE));

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, NON_ANOMALOUS);

        assertThat(result.getViolations()).extracting(RuleViolation::getRuleName).contains("HARD_AMOUNT_LIMIT");
    }

    @Test
    void amountOverNormalThresholdIsWarningOnly() {
        allowNoDuplicates();
        Invoice invoice = validInvoice();
        invoice.setAmount(rules.getNormalAmountThreshold().add(BigDecimal.ONE));

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, NON_ANOMALOUS);

        RuleViolation violation = result.getViolations().stream()
                .filter(v -> v.getRuleName().equals("AMOUNT_REVIEW"))
                .findFirst().orElseThrow();
        assertThat(violation.getSeverity()).isEqualTo(RuleViolation.Severity.WARNING);
        assertThat(result.hasCriticalViolation()).isFalse();
    }

    @Test
    void futureDateIsWarning() {
        allowNoDuplicates();
        Invoice invoice = validInvoice();
        invoice.setDate(LocalDate.now().plusDays(1));

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, NON_ANOMALOUS);

        assertThat(result.getViolations()).extracting(RuleViolation::getRuleName).contains("FUTURE_INVOICE_DATE");
    }

    @Test
    void blacklistedVendorIsCriticalRegardlessOfCase() {
        allowNoDuplicates();
        Invoice invoice = validInvoice();
        invoice.setVendor("blocked vendor ltd");

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, NON_ANOMALOUS);

        assertThat(result.getViolations()).extracting(RuleViolation::getRuleName).contains("VENDOR_BLACKLIST");
        assertThat(result.hasCriticalViolation()).isTrue();
    }

    @Test
    void lineItemArithmeticMismatchIsWarning() {
        allowNoDuplicates();
        Invoice invoice = validInvoice();
        Invoice.LineItem item = new Invoice.LineItem("Widget", 2, new BigDecimal("10.00"), new BigDecimal("50.00"), null, null, null);
        invoice.setLineItems(List.of(item));

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, NON_ANOMALOUS);

        assertThat(result.getViolations()).extracting(RuleViolation::getRuleName).contains("LINE_ARITHMETIC");
    }

    @Test
    void lineItemSumMismatchWithInvoiceTotalIsWarning() {
        allowNoDuplicates();
        Invoice invoice = validInvoice();
        invoice.setAmount(new BigDecimal("999.00"));
        Invoice.LineItem item = new Invoice.LineItem("Widget", 2, new BigDecimal("10.00"), new BigDecimal("20.00"), null, null, null);
        invoice.setLineItems(List.of(item));

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, NON_ANOMALOUS);

        assertThat(result.getViolations()).extracting(RuleViolation::getRuleName).contains("LINE_ITEM_SUM");
    }

    @Test
    void duplicateInvoiceIsCriticalAndFlagsIsDuplicate() {
        when(records.existsByVendorIgnoreCaseAndInvoiceNumberIgnoreCaseAndCreatedAtAfterAndIdNotAndStateInAndOutcomeNotAndDeliveryStatusNot(
                anyString(), anyString(), any(), any(), any(), any(), any()))
                .thenReturn(true);
        Invoice invoice = validInvoice();

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, NON_ANOMALOUS);

        assertThat(result.isDuplicate()).isTrue();
        assertThat(result.getViolations()).extracting(RuleViolation::getRuleName).contains("DUPLICATE");
        assertThat(result.hasCriticalViolation()).isTrue();
    }

    @Test
    void highConfidenceAnomalyIsStillOnlyWarning() {
        allowNoDuplicates();
        Invoice invoice = validInvoice();
        CategoryAssessment anomaly = new CategoryAssessment("ALCOHOL", 0.9, true, List.of("FOOD"), "vendor history");

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, anomaly);

        RuleViolation violation = result.getViolations().stream()
                .filter(v -> v.getRuleName().equals("CATEGORY_ANOMALY"))
                .findFirst().orElseThrow();
        assertThat(violation.getSeverity()).isEqualTo(RuleViolation.Severity.WARNING);
    }

    @Test
    void lowConfidenceAnomalyIsWarningOnly() {
        allowNoDuplicates();
        Invoice invoice = validInvoice();
        CategoryAssessment anomaly = new CategoryAssessment("ALCOHOL", 0.5, true, List.of("FOOD"), "vendor history");

        ValidationResult result = validator.validate(UUID.randomUUID(), invoice, anomaly);

        RuleViolation violation = result.getViolations().stream()
                .filter(v -> v.getRuleName().equals("CATEGORY_ANOMALY"))
                .findFirst().orElseThrow();
        assertThat(violation.getSeverity()).isEqualTo(RuleViolation.Severity.WARNING);
    }
}
