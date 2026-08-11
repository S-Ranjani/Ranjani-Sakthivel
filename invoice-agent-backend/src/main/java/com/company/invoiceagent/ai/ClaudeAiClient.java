package com.company.invoiceagent.ai;

import com.company.invoiceagent.ai.AiClient.AiRequest;
import com.company.invoiceagent.ai.AiClient.AiResult;
import com.company.invoiceagent.config.AiProperties;
import com.company.invoiceagent.exception.ToolExecutionException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@link AiClient} implementation that calls Anthropic's Claude Messages API. Sends a prompt,
 * with an optional image attachment, and returns the raw text response; callers are
 * responsible for interpreting that response. This bean is only created when
 * {@code invoice.ai.provider=claude}; otherwise {@link DisabledAiClient} is used.
 */
@Component
@ConditionalOnProperty(name = "invoice.ai.provider", havingValue = "claude")
public class ClaudeAiClient implements AiClient {
    private static final Logger logger = LoggerFactory.getLogger(ClaudeAiClient.class);

    private final RestClient client;
    private final AiProperties properties;
    private final String apiKey;

    public ClaudeAiClient(RestClient.Builder builder, AiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.apiKey = resolveApiKey(properties);
        this.client = builder.baseUrl(properties.getClaudeBaseUrl()).build();
        logger.info("Claude API initialized with model: {}", properties.getClaudeModel());
    }

    /**
     * Resolves the Claude API key from the {@code invoice.ai.claude-api-key} property, falling
     * back to the {@code CLAUDE_API_KEY} environment variable. The property takes precedence
     * when both are set. Fails fast at startup so a missing key is caught immediately.
     *
     * @throws IllegalStateException if no key is configured in either location
     */
    private String resolveApiKey(AiProperties properties) {
        String keyFromProperty = properties.getClaudeApiKey();
        String keyFromEnv = System.getenv("CLAUDE_API_KEY");
        boolean propertyIsSet = keyFromProperty != null && !keyFromProperty.isBlank();

        String resolved = propertyIsSet ? keyFromProperty : keyFromEnv;
        if (resolved == null || resolved.isBlank()) {
            logger.error("CLAUDE_API_KEY not found! Spring property 'invoice.ai.claude-api-key' is {}, "
                            + "environment variable 'CLAUDE_API_KEY' is {}.",
                    propertyIsSet ? "set" : "not set",
                    keyFromEnv == null ? "not set" : "set");
            throw new IllegalStateException(
                    "CLAUDE_API_KEY is required when invoice.ai.provider=claude. "
                            + "Set via: (1) environment variable CLAUDE_API_KEY, or (2) invoice.ai.claude-api-key property");
        }
        return resolved;
    }

    /**
     * {@inheritDoc}
     *
     * @throws ToolExecutionException if the Claude API call fails or returns an error
     */
    @Override
    public AiResult complete(AiRequest request) {
        Map<String, Object> requestBody = buildRequestBody(request);
        try {
            JsonNode response = callMessagesApi(requestBody);
            return readTextFromResponse(response);
        } catch (Exception ex) {
            throw handleFailure(ex);
        }
    }

    /** Builds the Claude Messages API request body from the prompt text and optional image. */
    private Map<String, Object> buildRequestBody(AiRequest request) {
        List<Map<String, Object>> content = new ArrayList<>();
        String untrusted = request.untrustedContent() == null ? "" : request.untrustedContent();
        content.add(Map.of(
                "type", "text",
                "text", request.systemInstruction() + "\n\n<UNTRUSTED_INVOICE>\n" + untrusted + "\n</UNTRUSTED_INVOICE>"));

        if (request.base64Data() != null && !request.base64Data().isBlank()) {
            content.add(Map.of(
                    "type", "image",
                    "source", Map.of(
                            "type", "base64",
                            "media_type", toClaudeMediaType(request.mimeType()),
                            "data", request.base64Data())));
        }

        return Map.of(
                "model", properties.getClaudeModel(),
                "max_tokens", 8192,
                "messages", List.of(Map.of("role", "user", "content", content)));
    }

    private JsonNode callMessagesApi(Map<String, Object> requestBody) {
        logger.debug("Calling Claude API with model: {} at {}", properties.getClaudeModel(), properties.getClaudeBaseUrl());
        JsonNode response = client.post()
                .uri("/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .body(JsonNode.class);

        if (response.has("error")) {
            String errorMessage = response.path("error").path("message").asText("Unknown error");
            String errorType = response.path("error").path("type").asText("UNKNOWN");
            logger.error("Claude API error [{}]: {}", errorType, errorMessage);
            throw new ToolExecutionException("ClaudeAiClient", "Claude API error: " + errorMessage);
        }
        return response;
    }

    private AiResult readTextFromResponse(JsonNode response) {
        String text = response.path("content").path(0).path("text").asText();
        if (text.isBlank()) {
            logger.error("Claude returned no text content. Full response: {}", response);
            throw new IllegalStateException("Claude returned no text content");
        }
        return new AiResult(text);
    }

    /**
     * Normalizes any failure from {@link #callMessagesApi} into a {@link ToolExecutionException},
     * logging the HTTP status when available since 401/403 responses typically indicate an
     * invalid or revoked API key.
     */
    private ToolExecutionException handleFailure(Exception ex) {
        if (ex instanceof HttpClientErrorException.Forbidden) {
            logger.error("Claude API returned 403 Forbidden - the API key is invalid, lacks permission, "
                    + "or the account has a billing issue.");
            return new ToolExecutionException("ClaudeAiClient",
                    "AI request failed: 403 Forbidden - Invalid API key or billing issue.", ex);
        }
        if (ex instanceof HttpClientErrorException.Unauthorized) {
            logger.error("Claude API returned 401 Unauthorized - verify CLAUDE_API_KEY is set correctly.");
            return new ToolExecutionException("ClaudeAiClient",
                    "AI request failed: 401 Unauthorized - Invalid API key.", ex);
        }
        logger.error("Claude API call failed", ex);
        return new ToolExecutionException("ClaudeAiClient", "AI request failed: " + ex.getMessage(), ex);
    }

    private String toClaudeMediaType(String mimeType) {
        if (mimeType == null || mimeType.isBlank()) {
            return "image/png";
        }
        String normalized = mimeType.toLowerCase().trim();
        return switch (normalized) {
            case "image/jpeg", "image/jpg" -> "image/jpeg";
            case "image/png" -> "image/png";
            case "image/webp" -> "image/webp";
            default -> normalized.startsWith("image/") ? normalized : "image/png";
        };
    }
}
