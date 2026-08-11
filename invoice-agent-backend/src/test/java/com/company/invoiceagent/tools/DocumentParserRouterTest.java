package com.company.invoiceagent.tools;

import com.company.invoiceagent.config.AiProperties;
import com.company.invoiceagent.config.ParserProperties;
import com.company.invoiceagent.tools.DocumentParserTool.DocumentInput;
import com.company.invoiceagent.tools.impl.JsonDocumentParserTool;
import com.company.invoiceagent.tools.impl.LlmDocumentParserTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;

/**
 * Verifies DocumentParserRouter picks the right DocumentParserTool for a given
 * invoice.parser.strategy + MIME type, without needing a real Claude call - the two
 * parser implementations are mocked out, only the routing decision is under test.
 */
@ExtendWith(MockitoExtension.class)
class DocumentParserRouterTest {
    @Mock
    private JsonDocumentParserTool jsonParser;
    @Mock
    private LlmDocumentParserTool llmParser;

    @BeforeEach
    void stubStrategyNames() {
        lenient().when(jsonParser.strategyName()).thenReturn("json");
        lenient().when(llmParser.strategyName()).thenReturn("llm");
    }

    private DocumentParserRouter router(String strategy, String provider) {
        ParserProperties parserProperties = new ParserProperties();
        parserProperties.setStrategy(strategy);
        AiProperties aiProperties = new AiProperties();
        aiProperties.setProvider(provider);
        DocumentParserRouter router = new DocumentParserRouter(parserProperties, aiProperties, jsonParser, llmParser);
        router.validateConfiguration();
        return router;
    }

    @Test
    void autoStrategyUsesJsonParserForJsonMimeType() {
        DocumentParserRouter router = router("auto", "none");

        assertThat(router.selectedStrategy("application/json")).isEqualTo("json");
    }

    @Test
    void autoStrategyUsesLlmParserForImageMimeTypeWhenClaudeConfigured() {
        DocumentParserRouter router = router("auto", "claude");

        assertThat(router.selectedStrategy("image/png")).isEqualTo("llm");
    }

    @Test
    void autoStrategyOnImageWithoutClaudeProviderFailsAtExtractTime() {
        DocumentParserRouter router = router("auto", "none");

        assertThatThrownBy(() -> router.extract(new DocumentInput(null, "image/png", "abc")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("requires invoice.ai.provider=claude");
    }

    @Test
    void explicitJsonStrategyIsUsedEvenForImageMimeType() {
        DocumentParserRouter router = router("json", "none");

        assertThat(router.selectedStrategy("image/png")).isEqualTo("json");
    }

    @Test
    void invalidStrategyFailsFastAtStartup() {
        ParserProperties parserProperties = new ParserProperties();
        parserProperties.setStrategy("not-a-strategy");
        AiProperties aiProperties = new AiProperties();
        aiProperties.setProvider("none");
        DocumentParserRouter router = new DocumentParserRouter(parserProperties, aiProperties, jsonParser, llmParser);

        assertThatThrownBy(router::validateConfiguration).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void llmStrategyWithoutClaudeProviderFailsFastAtStartup() {
        ParserProperties parserProperties = new ParserProperties();
        parserProperties.setStrategy("llm");
        AiProperties aiProperties = new AiProperties();
        aiProperties.setProvider("none");
        DocumentParserRouter router = new DocumentParserRouter(parserProperties, aiProperties, jsonParser, llmParser);

        assertThatThrownBy(router::validateConfiguration).isInstanceOf(IllegalStateException.class);
    }
}
