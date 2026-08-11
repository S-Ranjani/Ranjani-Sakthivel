package com.company.invoiceagent.service;

import com.company.invoiceagent.persistence.AuditEvent;
import com.company.invoiceagent.persistence.AuditEventRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Records and retrieves the audit trail of pipeline stage events for an invoice's
 * processing history, persisting each event and also logging it to a dedicated logger.
 */
@Service
public class ReasoningTraceService {
    private static final Logger TRACE = LoggerFactory.getLogger("REASONING_TRACE");
    private final ObjectMapper mapper;
    private final AuditEventRepository events;

    public ReasoningTraceService(ObjectMapper mapper, AuditEventRepository events) {
        this.mapper = mapper;
        this.events = events;
    }

    /**
     * Persists a trace event for a processing stage and logs it to the reasoning-trace logger.
     * Persistence failures are logged but not propagated.
     *
     * @param processId id of the invoice record the event belongs to
     * @param stage name of the pipeline stage the event describes
     * @param details arbitrary event details, serialized to JSON
     */
    public void record(UUID processId, String stage, Map<String, ?> details) {
        Instant occurredAt = Instant.now();
        try {
            String detailsJson = mapper.writeValueAsString(details);
            AuditEvent event = new AuditEvent();
            event.setProcessId(processId);
            event.setOccurredAt(occurredAt);
            event.setStage(stage);
            event.setDetailsJson(detailsJson);
            events.save(event);
            TRACE.info(mapper.writeValueAsString(Map.of(
                    "timestamp", occurredAt,
                    "processId", processId,
                    "stage", stage,
                    "details", details)));
        } catch (Exception ex) {
            TRACE.warn("trace_persistence_failed processId={} stage={}", processId, stage);
        }
    }
    /**
     * Retrieves the ordered trace history for a processing record.
     *
     * @param processId id of the invoice record
     * @return trace events in chronological order
     */
    public List<TraceEvent> find(UUID processId) {
        return events.findByProcessIdOrderByOccurredAtAsc(processId).stream()
                .map(event -> new TraceEvent(
                        event.getOccurredAt(),
                        event.getStage(),
                        readDetails(event.getDetailsJson())))
                .toList();
    }

    /** Deserializes the stored details JSON, returning a placeholder map if it cannot be read. */
    private Map<String, Object> readDetails(String json) {
        try {
            return mapper.readValue(json, new TypeReference<>() {
            });
        } catch (Exception ex) {
            return Map.of("unavailable", true);
        }
    }

    /** A single recorded pipeline stage event. */
    public record TraceEvent(Instant timestamp, String stage, Map<String, Object> details) {
    }
}
