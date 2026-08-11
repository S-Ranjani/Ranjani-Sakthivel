package com.company.invoiceagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuration properties bound to the {@code invoice.approval-api.*} prefix, defining
 * the target endpoint and timeouts used when submitting approval decisions.
 */
@Data
@ConfigurationProperties("invoice.approval-api")
public class ApprovalApiProperties {
    private String baseUrl;
    private Duration connectTimeout = Duration.ofSeconds(2);
    private Duration readTimeout = Duration.ofSeconds(5);
}
