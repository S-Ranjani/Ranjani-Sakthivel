package com.company.invoiceagent.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link AuditEvent} rows.
 */
public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {

    /** Returns all audit events for the given process, oldest first. */
    List<AuditEvent> findByProcessIdOrderByOccurredAtAsc(UUID processId);
}
