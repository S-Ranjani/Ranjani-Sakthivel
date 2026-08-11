package com.company.invoiceagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration properties bound to the {@code invoice.parser.*} prefix, defining the
 * document parsing strategy and constraints on accepted uploads.
 */
@Data
@ConfigurationProperties("invoice.parser")
public class ParserProperties {
    private String strategy = "auto";
    private long maxPayloadBytes = 10 * 1024 * 1024;
    private List<String> allowedMimeTypes = new ArrayList<>(List.of(
            "application/json",
            "text/plain",
            "image/png",
            "image/jpeg",
            "image/webp",
            "application/pdf"));
}
