package com.company.invoiceagent.api;

import jakarta.validation.constraints.NotBlank;

/**
 * Normalized invoice submission passed to {@code InvoiceOrchestrator.process(...)},
 * built from either a raw request body or a multipart file upload. Exactly one of
 * {@code content} (text) or {@code base64Data} (binary) is populated, depending on
 * {@code mimeType}.
 */
public record ProcessInvoiceRequest(
        @NotBlank String idempotencyKey,
        String content,
        @NotBlank String mimeType,
        String base64Data) {
}
