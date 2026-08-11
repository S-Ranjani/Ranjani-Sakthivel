package com.company.invoiceagent.model;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * Represents a single broken business rule (e.g. "amount exceeds threshold"),
 * with a severity that the decision engine uses to determine whether to
 * flag the invoice for review or reject it outright.
 */
@Data
@AllArgsConstructor
public class RuleViolation {

    /** Severity levels for a rule violation, in increasing order of impact. */
    public enum Severity { INFO, WARNING, CRITICAL }

    private String ruleName;
    private String description;
    private Severity severity;
}
