package com.company.invoiceagent.tools.impl;

import com.company.invoiceagent.config.BusinessRulesProperties;
import com.company.invoiceagent.exception.ToolExecutionException;
import com.company.invoiceagent.model.PipelineResult.ExtractionResult;
import com.company.invoiceagent.service.RequiredFieldValidator;
import com.company.invoiceagent.tools.DocumentParserTool.DocumentInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonDocumentParserToolTest {
    private JsonDocumentParserTool parser;

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        BusinessRulesProperties rules = new BusinessRulesProperties();
        rules.setRequiredFields(List.of("vendor", "amount", "date", "invoiceNumber"));
        parser = new JsonDocumentParserTool(mapper, new RequiredFieldValidator(rules));
    }

    @Test
    void completeJsonInvoiceParsesWithFullConfidence() {
        String json = """
                {"vendor":"Acme Corp","amount":100.00,"date":"2026-01-01","invoiceNumber":"INV-1"}
                """;

        ExtractionResult result = parser.extract(DocumentInput.text(json));

        assertThat(result.getConfidence()).isEqualTo(1.0);
        assertThat(result.getMissingFields()).isEmpty();
        assertThat(result.getInvoice().getVendor()).isEqualTo("Acme Corp");
        assertThat(result.getParserUsed()).isEqualTo("json");
    }

    @Test
    void jsonMissingRequiredFieldsGetsZeroConfidence() {
        String json = """
                {"vendor":"Acme Corp"}
                """;

        ExtractionResult result = parser.extract(DocumentInput.text(json));

        assertThat(result.getConfidence()).isEqualTo(0.0);
        assertThat(result.getMissingFields()).containsExactlyInAnyOrder("amount", "date", "invoiceNumber");
    }

    @Test
    void malformedJsonThrowsToolExecutionException() {
        assertThatThrownBy(() -> parser.extract(DocumentInput.text("{not valid json")))
                .isInstanceOf(ToolExecutionException.class);
    }
}
