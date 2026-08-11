package com.company.invoiceagent.tools;

import com.company.invoiceagent.config.ApprovalApiProperties;
import com.company.invoiceagent.persistence.InvoiceRecord;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Delivers approval outcomes to the downstream approval API over HTTP, with retry
 * and circuit-breaker protection.
 */
@Component
public class ApprovalApiClientTool {
    private final RestClient client;

    /**
     * Builds an HTTP client configured with the connect/read timeouts and base URL
     * from {@link ApprovalApiProperties}.
     */
    public ApprovalApiClientTool(ApprovalApiProperties properties) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getConnectTimeout());
        factory.setReadTimeout(properties.getReadTimeout());
        this.client = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(properties.getBaseUrl())
                .build();
    }

    /**
     * Posts the record's approval outcome to the approval API, keyed by an
     * idempotency key so retries do not create duplicate deliveries.
     *
     * @param record the invoice record whose outcome should be delivered
     */
    @Retry(name = "approvalApi")
    @CircuitBreaker(name = "approvalApi")
    public void deliver(InvoiceRecord record) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("processId", record.getId());
        body.put("invoiceNumber", value(record.getInvoiceNumber()));
        body.put("outcome", record.getOutcome());
        body.put("summary", value(record.getSummary()));
        client.post()
                .header("Idempotency-Key", record.getId().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }

    private String value(String value) {
        return value == null ? "" : value;
    }
}
