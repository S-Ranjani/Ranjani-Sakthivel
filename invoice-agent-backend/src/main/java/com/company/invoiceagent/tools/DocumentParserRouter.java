package com.company.invoiceagent.tools;

import com.company.invoiceagent.config.AiProperties;
import com.company.invoiceagent.config.ParserProperties;
import com.company.invoiceagent.model.PipelineResult.ExtractionResult;
import com.company.invoiceagent.tools.DocumentParserTool.DocumentInput;
import com.company.invoiceagent.tools.impl.JsonDocumentParserTool;
import com.company.invoiceagent.tools.impl.LlmDocumentParserTool;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Selects the appropriate {@link DocumentParserTool} implementation based on the
 * configured parsing strategy and the document's MIME type, and validates that
 * the strategy/provider configuration is consistent at startup.
 */
@Component
public class DocumentParserRouter {
    private static final Logger logger = LoggerFactory.getLogger(DocumentParserRouter.class);
    private static final Set<String> STRATEGIES = Set.of("auto", "json", "llm");
    private final ParserProperties parserProperties;
    private final AiProperties aiProperties;
    private final Map<String, DocumentParserTool> parsers;

    public DocumentParserRouter(
            ParserProperties parserProperties,
            AiProperties aiProperties,
            JsonDocumentParserTool jsonParser,
            LlmDocumentParserTool llmParser) {
        this.parserProperties = parserProperties;
        this.aiProperties = aiProperties;
        this.parsers = Map.of("json", jsonParser, "llm", llmParser);
    }

    /**
     * Validates that {@code invoice.parser.strategy} and {@code invoice.ai.provider}
     * are set to supported, mutually compatible values.
     *
     * @throws IllegalStateException if the configuration is invalid or inconsistent
     */
    @PostConstruct
    void validateConfiguration() {
        String strategy = configuredStrategy();
        if (!STRATEGIES.contains(strategy)) {
            throw new IllegalStateException("Invalid invoice.parser.strategy '" + strategy
                    + "'. Allowed values: auto, json, llm");
        }
        String provider = aiProperties.getProvider().toLowerCase(Locale.ROOT);
        logger.info("Configured AI Provider: {} | Strategy: {}", provider, strategy);

        if (!Set.of("none", "claude").contains(provider)) {
            throw new IllegalStateException("Invalid invoice.ai.provider '" + provider
                    + "'. Allowed values: none, claude");
        }
        if ("llm".equals(strategy) && !"claude".equals(provider)) {
            throw new IllegalStateException("invoice.parser.strategy=llm requires invoice.ai.provider=claude");
        }
    }

    /**
     * Extracts invoice data from the given document using the parser selected for
     * its MIME type.
     */
    public ExtractionResult extract(DocumentInput input) {
        return parserFor(input.mimeType()).extract(input);
    }

    /** Returns the name of the parsing strategy that would be used for the given MIME type. */
    public String selectedStrategy(String mimeType) {
        return parserFor(mimeType).strategyName();
    }

    private DocumentParserTool parserFor(String mimeType) {
        String selected = configuredStrategy();
        if ("auto".equals(selected)) {
            selected = "application/json".equalsIgnoreCase(mimeType) ? "json" : "llm";
        }
        if ("llm".equals(selected) && !"claude".equalsIgnoreCase(aiProperties.getProvider())) {
            logger.error("LLM parsing attempted but provider is: {} | CLAUDE_API_KEY: {}",
                    aiProperties.getProvider(),
                    System.getenv("CLAUDE_API_KEY") != null ? "SET" : "NOT SET");
            throw new IllegalStateException("LLM parsing requires invoice.ai.provider=claude and CLAUDE_API_KEY");
        }
        return parsers.get(selected);
    }

    private String configuredStrategy() {
        return parserProperties.getStrategy() == null
                ? "auto"
                : parserProperties.getStrategy().trim().toLowerCase(Locale.ROOT);
    }
}
