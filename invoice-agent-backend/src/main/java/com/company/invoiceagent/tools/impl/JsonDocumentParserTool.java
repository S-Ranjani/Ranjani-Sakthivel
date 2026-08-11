package com.company.invoiceagent.tools.impl;

import com.company.invoiceagent.exception.ToolExecutionException;
import com.company.invoiceagent.model.PipelineResult.ExtractionResult;
import com.company.invoiceagent.model.Invoice;
import com.company.invoiceagent.service.RequiredFieldValidator;
import com.company.invoiceagent.tools.DocumentParserTool.DocumentInput;
import com.company.invoiceagent.tools.DocumentParserTool;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * {@link DocumentParserTool} implementation for pre-structured JSON invoice input.
 * Deserializes the input directly into an {@link Invoice} without invoking an AI client.
 */
@Component
public class JsonDocumentParserTool implements DocumentParserTool {
    private final ObjectMapper mapper;
    private final RequiredFieldValidator requiredFields;

    public JsonDocumentParserTool(ObjectMapper mapper, RequiredFieldValidator requiredFields) {
        this.mapper = mapper;
        this.requiredFields = requiredFields;
    }

    /**
     * Deserializes the input content as an {@link Invoice}, clearing any bounding-box
     * data since JSON input carries no visual layout information.
     *
     * @throws ToolExecutionException if the content is not valid invoice JSON
     */
    @Override
    public ExtractionResult extract(DocumentInput input) {
        try {
            Invoice invoice = mapper.readValue(input.content(), Invoice.class);
            var missing = requiredFields.missing(invoice);
            invoice.setFieldBoundingBoxes(Map.of());
            if (invoice.getLineItems() != null) {
                invoice.getLineItems().forEach(item -> item.setBoundingBox(null));
            }
            double confidence = missing.isEmpty() ? 1.0 : 0.0;
            return new ExtractionResult(invoice, confidence, missing, strategyName(), Map.of());
        } catch (Exception ex) {
            throw new ToolExecutionException("JsonDocumentParserTool", "Invalid invoice JSON", ex);
        }
    }

    @Override
    public String strategyName() {
        return "json";
    }
}
