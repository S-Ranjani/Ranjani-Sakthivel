package com.company.invoiceagent.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Structured representation of a parsed invoice, including its line items,
 * assigned category, and the bounding boxes of extracted fields on the source document.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class Invoice {
    private String vendor;
    private BigDecimal amount;
    private LocalDate date;
    private String invoiceNumber;
    private List<LineItem> lineItems;
    private String category;
    private Double categoryConfidence;
    private Map<String, BoundingBox> fieldBoundingBoxes;

    /**
     * A single billable line on an invoice, with its own category and
     * confidence score independent of the invoice-level category.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LineItem {
        private String description;
        private Integer quantity;
        private BigDecimal unitPrice;
        private BigDecimal lineTotal;
        private String category;
        private Double confidence;
        private BoundingBox boundingBox;
    }

    /**
     * Location of a field on the source page, as reported by the vision model.
     * Coordinates are normalized fractions in the range [0, 1] of the page's
     * width/height, with (0,0) at the top-left corner, so a UI can render a
     * highlight box regardless of the source image's actual pixel dimensions.
     * The value is {@code null} for sources with no visual layout (e.g. plain JSON/text input).
     *
     * @param page 1-based page number; always 1 for a single-page image
     * @param x left edge, as a fraction of page width
     * @param y top edge, as a fraction of page height
     * @param width box width, as a fraction of page width
     * @param height box height, as a fraction of page height
     */
    public record BoundingBox(
            Integer page,
            Double x,
            Double y,
            Double width,
            Double height
    ) {
    }
}
