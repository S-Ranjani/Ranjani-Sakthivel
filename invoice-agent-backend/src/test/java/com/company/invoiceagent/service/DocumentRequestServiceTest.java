package com.company.invoiceagent.service;

import com.company.invoiceagent.api.ProcessInvoiceRequest;
import com.company.invoiceagent.config.ParserProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentRequestServiceTest {
    private DocumentRequestService service;

    @BeforeEach
    void setUp() {
        ParserProperties properties = new ParserProperties();
        properties.setMaxPayloadBytes(20);
        service = new DocumentRequestService(properties);
    }

    @Test
    void validJsonContentPasses() {
        var validated = service.validate(new ProcessInvoiceRequest("key-1", "{\"a\":1}", "application/json", null));

        assertThat(validated.input().content()).isEqualTo("{\"a\":1}");
        assertThat(validated.requestHash()).isNotBlank();
    }

    @Test
    void missingIdempotencyKeyIsRejected() {
        assertThatThrownBy(() -> service.validate(new ProcessInvoiceRequest("", "{}", "application/json", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("idempotencyKey");
    }

    @Test
    void unsupportedMimeTypeIsRejected() {
        assertThatThrownBy(() -> service.validate(new ProcessInvoiceRequest("key-1", "hi", "audio/mpeg", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported MIME type");
    }

    @Test
    void requiresExactlyOneOfContentOrBase64() {
        assertThatThrownBy(() -> service.validate(new ProcessInvoiceRequest("key-1", null, "application/json", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Exactly one");

        String base64 = Base64.getEncoder().encodeToString("x".getBytes());
        assertThatThrownBy(() -> service.validate(new ProcessInvoiceRequest("key-1", "{}", "application/json", base64)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Exactly one");
    }

    @Test
    void base64IsOnlyAllowedForImagesAndPdf() {
        String base64 = Base64.getEncoder().encodeToString("x".getBytes());

        assertThatThrownBy(() -> service.validate(new ProcessInvoiceRequest("key-1", null, "application/json", base64)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("base64Data is allowed only for images and PDF");
    }

    @Test
    void payloadOverMaxSizeIsRejected() {
        String longContent = "x".repeat(100);

        assertThatThrownBy(() -> service.validate(new ProcessInvoiceRequest("key-1", longContent, "text/plain", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds configured maximum");
    }

    @Test
    void hashIsStableForIdenticalInputAndDiffersForDifferentContent() {
        var first = service.validate(new ProcessInvoiceRequest("key-1", "{\"a\":1}", "application/json", null));
        var same = service.validate(new ProcessInvoiceRequest("key-2", "{\"a\":1}", "application/json", null));
        var different = service.validate(new ProcessInvoiceRequest("key-3", "{\"a\":2}", "application/json", null));

        assertThat(first.requestHash()).isEqualTo(same.requestHash());
        assertThat(first.requestHash()).isNotEqualTo(different.requestHash());
    }
}
