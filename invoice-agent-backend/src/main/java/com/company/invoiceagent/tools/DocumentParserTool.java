package com.company.invoiceagent.tools;

import com.company.invoiceagent.model.PipelineResult.ExtractionResult;

/**
 * Extracts invoice data from an uploaded document. Implementations may use rule-based
 * parsing or an AI client, depending on the input's MIME type and configured strategy.
 */
public interface DocumentParserTool {

    /** Extracts invoice data from the given document input. */
    ExtractionResult extract(DocumentInput input);

    /** Extracts invoice data from raw text, treating it as {@code text/plain}. */
    default ExtractionResult extract(String raw) { return extract(DocumentInput.text(raw)); }

    /** Returns the name of this parsing strategy (e.g. {@code "json"}, {@code "llm"}). */
    String strategyName();

    /**
     * The raw uploaded document, normalized to one shape regardless of how it arrived
     * (JSON envelope, raw body, or multipart file upload; see {@code InvoiceController}).
     * Exactly one of {@code content}/{@code base64Data} is populated.
     */
    record DocumentInput(
            String content,     // present for application/json or text/plain input; otherwise null
            String mimeType,
            String base64Data   // present for image/* or application/pdf input; otherwise null
    ) {
        /** Wraps raw text as a {@code text/plain} document input. */
        public static DocumentInput text(String content) {
            return new DocumentInput(content, "text/plain", null);
        }
    }
}
