package com.company.invoiceagent.ai;

/**
 * Provider-neutral abstraction for calling an AI model. Application code depends on this
 * interface, never on a specific provider implementation.
 */
public interface AiClient {

    /**
     * Sends a request to the underlying AI provider and returns its response.
     *
     * @return the provider's response
     */
    AiResult complete(AiRequest request);

    /**
     * Provider-neutral request payload.
     *
     * @param responseJsonSchema plain JSON Schema text; each provider adapter maps it to its own API format
     */
    record AiRequest(
            String systemInstruction,
            String untrustedContent,
            String mimeType,
            String base64Data,
            String responseJsonSchema) {
    }

    record AiResult(String json) {
    }
}
