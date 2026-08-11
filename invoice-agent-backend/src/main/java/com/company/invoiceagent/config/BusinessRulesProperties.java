package com.company.invoiceagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Configuration properties bound to the {@code invoice.rules.*} prefix, defining the
 * business rules and thresholds used to validate and auto-decision invoices.
 */
@Data
@ConfigurationProperties("invoice.rules")
public class BusinessRulesProperties {
    private BigDecimal normalAmountThreshold = new BigDecimal("5000");
    private BigDecimal hardRejectThreshold = new BigDecimal("50000");
    private int duplicateWindowDays = 90;
    private double minConfidenceForAutoDecision = .85;
    private double anomalyConfidenceThreshold = .75;
    private long minOccurrencesForConfidentAnomalyCheck = 3;
    private BigDecimal arithmeticTolerance = new BigDecimal("0.01");
    private List<String> requiredFields = new ArrayList<>();
    private List<String> blacklist = new ArrayList<>();
    private List<String> fallbackCategories = new ArrayList<>();
    private List<String> restrictedLineItemCategories = new ArrayList<>();
}
