package com.company.invoiceagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuration properties bound to the {@code invoice.ai.*} prefix, controlling the
 * AI provider used for document extraction and its connection settings.
 */
@Data
@ConfigurationProperties("invoice.ai")
public class AiProperties {
    private String provider = "claude";

    private String claudeBaseUrl = "https://api.anthropic.com/v1";
    private String claudeModel = "claude-haiku-4-5-20251001";
    private String claudeApiKey;

    private Duration timeout = Duration.ofSeconds(30);
}
