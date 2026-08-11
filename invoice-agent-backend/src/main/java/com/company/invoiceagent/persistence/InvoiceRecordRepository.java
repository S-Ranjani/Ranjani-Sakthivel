package com.company.invoiceagent.persistence;

import com.company.invoiceagent.model.AgentDecision;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link InvoiceRecord} entities.
 */
public interface InvoiceRecordRepository extends JpaRepository<InvoiceRecord, UUID> {

    /** Looks up a record by its idempotency key, used to detect resubmitted requests. */
    Optional<InvoiceRecord> findByIdempotencyKey(String key);

    /**
     * Used by {@code RuleValidatorTool}'s duplicate-invoice check: reports whether another
     * record exists with the same vendor and invoice number (case-insensitive), created
     * within the duplicate-detection window, that is not this record, not already
     * rejected/failed, and still in one of the given active states.
     */
    boolean existsByVendorIgnoreCaseAndInvoiceNumberIgnoreCaseAndCreatedAtAfterAndIdNotAndStateInAndOutcomeNotAndDeliveryStatusNot(
            String vendor,
            String invoiceNumber,
            Instant since,
            UUID excludedId,
            Collection<ProcessState> states,
            AgentDecision.Outcome excludedOutcome,
            DeliveryStatus excludedDeliveryStatus);

    /** Detects a duplicate by exact file content (SHA-256 hash), excluding this record and rejected/failed ones. */
    boolean existsByRequestHashAndIdNotAndStateIn(
            String requestHash,
            UUID excludedId,
            Collection<ProcessState> states);

    /** Returns all records in the given state, oldest first. */
    List<InvoiceRecord> findByStateOrderByCreatedAtAsc(ProcessState state);
}
