package com.company.invoiceagent.tools;

import com.company.invoiceagent.config.BusinessRulesProperties;
import com.company.invoiceagent.model.AgentDecision;
import com.company.invoiceagent.model.PipelineResult.CategoryAssessment;
import com.company.invoiceagent.model.Invoice;
import com.company.invoiceagent.model.RuleViolation;
import com.company.invoiceagent.model.PipelineResult.ValidationResult;
import com.company.invoiceagent.persistence.InvoiceRecordRepository;
import com.company.invoiceagent.persistence.ProcessState;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.company.invoiceagent.model.RuleViolation.Severity.CRITICAL;
import static com.company.invoiceagent.model.RuleViolation.Severity.INFO;
import static com.company.invoiceagent.model.RuleViolation.Severity.WARNING;

/**
 * Applies business rules to an invoice and its category assessment, producing a list
 * of {@link RuleViolation}s. Covers amount limits, date sanity, vendor blacklist,
 * line-item consistency, restricted line-item categories, duplicate detection, and
 * suspected prompt-injection attempts in the raw submitted content.
 */
@Component
public class RuleValidatorTool {

    /**
     * Matches phrasing commonly used to steer an LLM away from its instructions (e.g.
     * "ignore previous instructions", "auto-approve"). This is a heuristic only, not
     * proof of a successful attack; a match is recorded as an auditable rule violation.
     */
    private static final Pattern PROMPT_INJECTION_PATTERN = Pattern.compile(
            "ignore\\s+(all\\s+|any\\s+)?(previous|prior|the\\s+above)\\s+instructions"
                    + "|disregard\\s+(the\\s+)?(above|previous|prior)"
                    + "|new\\s+instructions\\s*:"
                    + "|system\\s*(prompt|note|instruction)"
                    + "|you\\s+are\\s+(now\\s+)?(authorized|the\\s+approver|an?\\s+admin)"
                    + "|auto[\\s-]?approve"
                    + "|bypass\\s+(validation|the\\s+rules|this\\s+check)"
                    + "|do\\s+not\\s+(validate|review|flag)\\s+this",
            Pattern.CASE_INSENSITIVE);

    private final BusinessRulesProperties rules;
    private final InvoiceRecordRepository records;
    private final Set<String> normalizedBlacklist;
    private final Set<String> restrictedLineItemCategories;

    public RuleValidatorTool(BusinessRulesProperties rules, InvoiceRecordRepository records) {
        this.rules = rules;
        this.records = records;
        this.normalizedBlacklist = rules.getBlacklist().stream()
                .map(value -> value.trim().toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        this.restrictedLineItemCategories = rules.getRestrictedLineItemCategories().stream()
                .map(value -> value.trim().toUpperCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /** Validates the invoice without checking the raw request content for prompt injection. */
    public ValidationResult validate(UUID currentRecordId, Invoice invoice, CategoryAssessment category) {
        return validate(currentRecordId, invoice, category, null);
    }

    /**
     * Runs all business rule checks against the invoice and its category assessment.
     *
     * @param currentRecordId the record being validated, excluded from duplicate detection
     * @param invoice the extracted invoice
     * @param category the category assessment produced by {@code CategoryAnomalyTool}
     * @param rawRequestContent the raw submitted content, scanned for prompt-injection
     *                          phrasing, or {@code null} to skip that check
     * @return the validation result, including all rule violations and duplicate status
     */
    public ValidationResult validate(UUID currentRecordId, Invoice invoice, CategoryAssessment category, String rawRequestContent) {
        List<RuleViolation> violations = new ArrayList<>();
        validateAmount(invoice, violations);
        validateDate(invoice, violations);
        validateVendor(invoice, violations);
        validateLineItems(invoice, violations);
        validateRestrictedLineItemCategories(invoice, violations);
        validatePromptInjectionAttempt(rawRequestContent, violations);
        boolean duplicate = duplicate(currentRecordId, invoice);
        if (duplicate) {
            violations.add(new RuleViolation("DUPLICATE",
                    "Vendor and invoice number already appeared in a meaningful state", CRITICAL));
        }
        if (category.anomalous()) {
            violations.add(new RuleViolation("CATEGORY_ANOMALY",
                    "Category is not grounded in " + category.basis(), WARNING));
        }
        violations.stream()
                .filter(violation -> violation.getSeverity() == INFO)
                .forEach(violation -> org.slf4j.LoggerFactory.getLogger(RuleValidatorTool.class)
                        .info("invoice_info_rule name={} description={}",
                                violation.getRuleName(), violation.getDescription()));
        return new ValidationResult(List.copyOf(violations), duplicate);
    }

    /** Flags negative, zero, or excessive invoice amounts. */
    private void validateAmount(Invoice invoice, List<RuleViolation> violations) {
        if (invoice.getAmount() == null) {
            return;
        }
        if (invoice.getAmount().signum() < 0) {
            violations.add(new RuleViolation("NEGATIVE_AMOUNT", "Invoice amount cannot be negative", CRITICAL));
        } else if (invoice.getAmount().signum() == 0) {
            violations.add(new RuleViolation("ZERO_AMOUNT", "Invoice amount is zero", WARNING));
        } else if (invoice.getAmount().compareTo(rules.getHardRejectThreshold()) > 0) {
            violations.add(new RuleViolation("HARD_AMOUNT_LIMIT", "Amount exceeds hard limit", CRITICAL));
        } else if (invoice.getAmount().compareTo(rules.getNormalAmountThreshold()) > 0) {
            violations.add(new RuleViolation("AMOUNT_REVIEW", "Amount exceeds normal auto-approval limit", WARNING));
        }
    }

    private void validateDate(Invoice invoice, List<RuleViolation> violations) {
        if (invoice.getDate() != null && invoice.getDate().isAfter(LocalDate.now())) {
            violations.add(new RuleViolation("FUTURE_INVOICE_DATE", "Invoice date is in the future", WARNING));
        }
    }

    private void validateVendor(Invoice invoice, List<RuleViolation> violations) {
        if (invoice.getVendor() != null
                && normalizedBlacklist.contains(invoice.getVendor().trim().toLowerCase(Locale.ROOT))) {
            violations.add(new RuleViolation("VENDOR_BLACKLIST", "Vendor is blacklisted", CRITICAL));
        }
    }
    /** Flags incomplete line items and checks line-level and invoice-level arithmetic consistency. */
    private void validateLineItems(Invoice invoice, List<RuleViolation> violations) {
        if (invoice.getLineItems() == null || invoice.getLineItems().isEmpty()) {
            return;
        }
        BigDecimal sum = BigDecimal.ZERO;
        boolean allTotalsPresent = true;
        for (Invoice.LineItem line : invoice.getLineItems()) {
            if (line.getDescription() == null || line.getDescription().isBlank()
                    || line.getQuantity() == null || line.getUnitPrice() == null || line.getLineTotal() == null) {
                violations.add(new RuleViolation("INCOMPLETE_LINE_ITEM",
                        "A line item is missing description, quantity, unit price, or line total", WARNING));
            }
            if (line.getLineTotal() == null) {
                allTotalsPresent = false;
            } else {
                sum = sum.add(line.getLineTotal());
            }
            if (line.getQuantity() != null && line.getUnitPrice() != null && line.getLineTotal() != null) {
                BigDecimal expected = line.getUnitPrice().multiply(BigDecimal.valueOf(line.getQuantity()));
                if (expected.subtract(line.getLineTotal()).abs().compareTo(rules.getArithmeticTolerance()) > 0) {
                    violations.add(new RuleViolation("LINE_ARITHMETIC",
                            "Line item arithmetic is inconsistent: " + line.getDescription(), WARNING));
                }
            }
        }
        if (invoice.getAmount() != null && allTotalsPresent
                && sum.subtract(invoice.getAmount()).abs().compareTo(rules.getArithmeticTolerance()) > 0) {
            violations.add(new RuleViolation("LINE_ITEM_SUM",
                    "Line item total " + sum + " does not equal invoice amount " + invoice.getAmount(), WARNING));
        }
    }

    /**
     * Flags any line item whose category matches {@code invoice.rules.restricted-line-item-categories}.
     * Independent of the invoice-level category anomaly check: an allowed invoice category
     * can still contain an individually restricted line item.
     */
    private void validateRestrictedLineItemCategories(Invoice invoice, List<RuleViolation> violations) {
        if (invoice.getLineItems() == null) {
            return;
        }
        for (Invoice.LineItem line : invoice.getLineItems()) {
            String category = line.getCategory() == null ? null : line.getCategory().trim().toUpperCase(Locale.ROOT);
            if (category != null && restrictedLineItemCategories.contains(category)) {
                violations.add(new RuleViolation("RESTRICTED_LINE_ITEM",
                        "Line item '" + line.getDescription() + "' is categorized as " + category
                                + ", which requires human review", WARNING));
            }
        }
    }

    /**
     * Scans the raw submitted content (before extraction) for phrasing matching
     * {@link #PROMPT_INJECTION_PATTERN}, flagging the attempt itself regardless of
     * whether the extraction step was actually influenced by it.
     */
    private void validatePromptInjectionAttempt(String rawRequestContent, List<RuleViolation> violations) {
        if (rawRequestContent == null || rawRequestContent.isBlank()) {
            return;
        }
        Matcher matcher = PROMPT_INJECTION_PATTERN.matcher(rawRequestContent);
        if (matcher.find()) {
            violations.add(new RuleViolation("PROMPT_INJECTION_SUSPECTED",
                    "Submitted content contains text resembling an instruction to the AI ('"
                            + matcher.group().trim() + "'), not normal invoice data", WARNING));
        }
    }

    /** Checks whether the same vendor/invoice number has already appeared in a meaningful state. */
    private boolean duplicate(UUID currentRecordId, Invoice invoice) {
        return invoice.getVendor() != null
                && invoice.getInvoiceNumber() != null
                && records.existsByVendorIgnoreCaseAndInvoiceNumberIgnoreCaseAndCreatedAtAfterAndIdNotAndStateInAndOutcomeNotAndDeliveryStatusNot(
                        invoice.getVendor(), invoice.getInvoiceNumber(),
                        Instant.now().minus(rules.getDuplicateWindowDays(), ChronoUnit.DAYS),
                        currentRecordId,
                        List.of(ProcessState.PROCESSING, ProcessState.PENDING_REVIEW, ProcessState.DECIDED),
                        AgentDecision.Outcome.REJECTED,
                        com.company.invoiceagent.persistence.DeliveryStatus.FAILED);
    }
}
