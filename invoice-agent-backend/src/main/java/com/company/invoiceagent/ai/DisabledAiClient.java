package com.company.invoiceagent.ai;

import com.company.invoiceagent.ai.AiClient.AiRequest;
import com.company.invoiceagent.ai.AiClient.AiResult;
import com.company.invoiceagent.exception.ToolExecutionException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * No-op {@link AiClient} used when {@code invoice.ai.provider=none} (the default), allowing the
 * application to start without an AI provider configured. Any code path that actually requires
 * AI capability fails immediately with a clear error rather than silently doing nothing.
 */
@Component
@ConditionalOnProperty(name = "invoice.ai.provider", havingValue = "none", matchIfMissing = true)
public class DisabledAiClient implements AiClient {

    /**
     * @throws ToolExecutionException always, since no AI provider is configured
     */
    @Override
    public AiResult complete(AiRequest request) {
        throw new ToolExecutionException(
                "DisabledAiClient",
                "AI is disabled; set invoice.ai.provider=claude and CLAUDE_API_KEY");
    }
}
