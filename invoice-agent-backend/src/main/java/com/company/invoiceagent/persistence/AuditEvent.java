package com.company.invoiceagent.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A single pipeline step recorded by {@code ReasoningTraceService} (e.g. "EXTRACTION_STARTED",
 * "DECISION", "DELIVERY_SUCCEEDED"). All events sharing a {@code processId} form the
 * auditable trace of one invoice's journey through the pipeline, exposed via
 * {@code GET /api/invoices/{id}/trace}.
 */
@Entity
@Table(
        name = "audit_events",
        indexes = @Index(name = "idx_audit_process_time", columnList = "processId,occurredAt")
)
@Getter
@Setter
@NoArgsConstructor
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Which InvoiceRecord this event belongs to. */
    @Column(nullable = false)
    private UUID processId;

    @Column(nullable = false)
    private Instant occurredAt;

    /** Short stage name, e.g. "EXTRACTION_COMPLETED" or "HITL_REQUIRED". */
    @Column(nullable = false)
    private String stage;

    /** Arbitrary JSON with whatever details are useful for that stage (confidence, violations, etc.). */
    @Lob
    private String detailsJson;
}
