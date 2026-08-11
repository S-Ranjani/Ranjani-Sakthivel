package com.company.invoiceagent.persistence;

import com.company.invoiceagent.model.AgentDecision;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Persistent record of a single invoice's progress through the processing pipeline,
 * from {@code PROCESSING} to {@code DECIDED} (or {@code FAILED}). {@code InvoiceOrchestrator}
 * is the sole mutator of this entity; other components only read it. Fields suffixed
 * {@code Json} store serialized JSON blobs rather than normalized sub-tables, since that
 * data is only ever read back as a whole for a given invoice.
 */
@Entity
@Table(name = "invoice_records", indexes = @Index(name = "idx_invoice_vendor_number", columnList = "vendor,invoice_number"))
@Getter
@Setter
@NoArgsConstructor
public class InvoiceRecord {
    @Id
    private UUID id;
    @Column(unique = true, nullable = false)
    private String idempotencyKey;
    @Column(length = 64)
    private String requestHash;
    private String vendor;
    @Column(name = "invoice_number")
    private String invoiceNumber;
    private BigDecimal amount;
    private LocalDate invoiceDate;
    private String category;
    @Enumerated(EnumType.STRING)
    private ProcessState state;
    @Enumerated(EnumType.STRING)
    private AgentDecision.Outcome outcome;
    @Enumerated(EnumType.STRING)
    private DeliveryStatus deliveryStatus = DeliveryStatus.NOT_ATTEMPTED;
    private String parserUsed;
    private Double extractionConfidence;
    @Lob
    private String missingFieldsJson;
    @Lob
    private String fieldConfidencesJson;
    private Double categoryConfidence;
    private Boolean categoryAnomalous;
    @Column(length = 2000)
    private String categoryBasis;
    @Lob
    private String allowedCategoriesJson;
    @Lob
    private String invoiceJson;
    @Lob
    private String violationsJson;
    @Lob
    private String requestContent;
    private String requestMimeType;
    /** Filename under invoice.storage.directory holding the original upload, if it was an image/PDF. */
    private String storedFilePath;
    @Column(length = 2000)
    private String summary;
    @Column(length = 2000)
    private String failureReason;
    private String reviewedBy;
    @Column(length = 2000)
    private String reviewReason;
    private boolean humanReview;
    private boolean categoryLearned;
    private int deliveryAttempts;
    @Column(length = 2000)
    private String deliveryError;
    private Instant deliveryAttemptedAt;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant decidedAt;
    private Instant deliveredAt;
    @Version
    private long version;
}
