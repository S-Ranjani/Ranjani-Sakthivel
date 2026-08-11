package com.company.invoiceagent.service;

import com.company.invoiceagent.api.ProcessInvoiceRequest;
import com.company.invoiceagent.config.ParserProperties;
import com.company.invoiceagent.tools.DocumentParserTool.DocumentInput;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Validates incoming {@link ProcessInvoiceRequest} payloads: enforces the idempotency
 * key, MIME type, and payload-size constraints, and computes a content hash used for
 * duplicate detection.
 */
@Component
public class DocumentRequestService {
    private final ParserProperties properties;

    public DocumentRequestService(ParserProperties properties) {
        this.properties = properties;
    }

    /**
     * Validates a process-invoice request against configured MIME type and size limits.
     *
     * @param request the incoming request
     * @return the validated document input together with its content hash
     * @throws IllegalArgumentException if the request is missing required fields,
     *     specifies an unsupported MIME type, or exceeds the configured payload size
     */
    public ValidatedDocument validate(ProcessInvoiceRequest request) {
        if (request.idempotencyKey() == null || request.idempotencyKey().isBlank()) {
            throw new IllegalArgumentException("idempotencyKey is required");
        }
        String mimeType = normalizeMimeType(request.mimeType());
        if (!properties.getAllowedMimeTypes().stream().map(this::normalizeMimeType).toList().contains(mimeType)) {
            throw new IllegalArgumentException("Unsupported MIME type: " + mimeType);
        }
        boolean hasContent = request.content() != null && !request.content().isBlank();
        boolean hasBase64 = request.base64Data() != null && !request.base64Data().isBlank();
        if (hasContent == hasBase64) {
            throw new IllegalArgumentException("Exactly one of content or base64Data is required");
        }
        if (hasBase64 && !(mimeType.startsWith("image/") || "application/pdf".equals(mimeType))) {
            throw new IllegalArgumentException("base64Data is allowed only for images and PDF");
        }
        if (hasContent && !("application/json".equals(mimeType) || "text/plain".equals(mimeType))) {
            throw new IllegalArgumentException("content is allowed only for application/json or text/plain");
        }
        byte[] payload;
        if (hasBase64) {
            try {
                payload = Base64.getDecoder().decode(request.base64Data());
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("base64Data is not valid Base64", ex);
            }
        } else {
            payload = request.content().getBytes(StandardCharsets.UTF_8);
        }
        if (payload.length > properties.getMaxPayloadBytes()) {
            throw new IllegalArgumentException("Payload exceeds configured maximum of "
                    + properties.getMaxPayloadBytes() + " bytes");
        }
        DocumentInput input = new DocumentInput(request.content(), mimeType, request.base64Data());
        return new ValidatedDocument(input, hash(mimeType, payload));
    }

    /** Strips any parameters from a MIME type string and lower-cases it. */
    private String normalizeMimeType(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("mimeType is required");
        }
        return raw.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
    }

    /** Computes a SHA-256 hash over the MIME type and payload, used for duplicate detection. */
    private String hash(String mimeType, byte[] payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(mimeType.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(payload);
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    /** A validated document input paired with the content hash computed for it. */
    public record ValidatedDocument(DocumentInput input, String requestHash) {
    }
}
