package com.company.invoiceagent.service;

import com.company.invoiceagent.api.ProcessInvoiceRequest;
import com.company.invoiceagent.api.ProcessResult;
import com.company.invoiceagent.exception.ToolExecutionException;
import com.company.invoiceagent.model.AgentDecision;
import com.company.invoiceagent.model.PipelineResult.CategoryAssessment;
import com.company.invoiceagent.model.PipelineResult.ExtractionResult;
import com.company.invoiceagent.model.Invoice;
import com.company.invoiceagent.model.PipelineResult.ValidationResult;
import com.company.invoiceagent.persistence.InvoiceRecord;
import com.company.invoiceagent.persistence.InvoiceRecordRepository;
import com.company.invoiceagent.persistence.ProcessState;
import com.company.invoiceagent.tools.ApprovalApiClientTool;
import com.company.invoiceagent.tools.CategoryAnomalyTool;
import com.company.invoiceagent.tools.DocumentParserTool.DocumentInput;
import com.company.invoiceagent.tools.DocumentParserRouter;
import com.company.invoiceagent.tools.RuleValidatorTool;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Every collaborator is mocked here so the test focuses purely on the orchestrator's
 * own control flow (idempotency, routing to review, exception-to-review translation) -
 * none of this exercises a real database, Claude API, or approval endpoint.
 */
@ExtendWith(MockitoExtension.class)
class InvoiceOrchestratorTest {
    @Mock private InvoiceRecordRepository records;
    @Mock private DocumentParserRouter parsers;
    @Mock private CategoryAnomalyTool anomaly;
    @Mock private RuleValidatorTool validator;
    @Mock private RequiredFieldValidator requiredFields;
    @Mock private DecisionEngine decisions;
    @Mock private ApprovalApiClientTool approval;
    @Mock private DocumentRequestService requestService;
    @Mock private InvoiceResponseMapper responses;
    @Mock private CategoryLearningService categoryLearning;
    @Mock private ReasoningTraceService trace;
    @Mock private FileStorageService fileStorage;

    private InvoiceOrchestrator orchestrator;
    private final AtomicReference<InvoiceRecord> savedRecord = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        orchestrator = new InvoiceOrchestrator(records, parsers, anomaly, validator, requiredFields,
                decisions, approval, requestService, responses, categoryLearning, mapper, trace, fileStorage);

        // saveAndFlush/save just return whatever record was passed in - and remember the last one so
        // findById can "reload" it later, mimicking how a real repository would.
        lenient().when(records.saveAndFlush(any())).thenAnswer(inv -> {
            savedRecord.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        lenient().when(records.save(any())).thenAnswer(inv -> {
            savedRecord.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        lenient().when(records.findById(any())).thenAnswer(inv -> Optional.ofNullable(savedRecord.get()));
        lenient().when(parsers.selectedStrategy(anyString())).thenReturn("json");
        lenient().when(responses.toResponse(any())).thenAnswer(inv -> {
            InvoiceRecord record = inv.getArgument(0);
            return dummyResponse(record.getState(), record.getOutcome());
        });
    }

    private com.company.invoiceagent.api.InvoiceResponse dummyResponse(ProcessState state, AgentDecision.Outcome outcome) {
        return new com.company.invoiceagent.api.InvoiceResponse(
                null,                // id
                state,                // state
                outcome,              // outcome
                null,                 // invoiceNumber
                null,                 // vendor
                null,                 // amount
                null,                 // invoiceDate
                null,                 // category
                null,                 // invoice
                null,                 // parser
                null,                 // extractionConfidence
                null,                 // missingFields
                null,                 // fieldConfidences
                null,                 // categoryConfidence
                null,                 // categoryAnomalous
                null,                 // categoryBasis
                null,                 // allowedCategories
                null,                 // violations
                false,                // humanReview
                null,                 // reviewedBy
                null,                 // reviewReason
                null,                 // summary
                null,                 // processingFailure
                null,                 // deliveryStatus
                0,                    // deliveryAttempts
                null,                 // deliveryError
                null,                 // deliveryAttemptedAt
                null,                 // createdAt
                null,                 // updatedAt
                null,                 // decidedAt
                null);                // deliveredAt
    }

    private ProcessInvoiceRequest jsonRequest() {
        return new ProcessInvoiceRequest("key-1", "{\"vendor\":\"Acme\"}", "application/json", null);
    }

    private DocumentRequestService.ValidatedDocument validated(String hash) {
        return new DocumentRequestService.ValidatedDocument(
                new DocumentInput("{\"vendor\":\"Acme\"}", "application/json", null), hash);
    }

    private Invoice invoice() {
        Invoice invoice = new Invoice();
        invoice.setVendor("Acme Corp");
        invoice.setInvoiceNumber("INV-1");
        invoice.setAmount(new BigDecimal("100.00"));
        return invoice;
    }

    @Test
    void happyPathAutoApproves() {
        when(requestService.validate(any())).thenReturn(validated("hash-1"));
        when(records.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(parsers.extract(any())).thenReturn(new ExtractionResult(invoice(), 0.95, List.of(), "json", Map.of()));
        when(anomaly.assess(any())).thenReturn(new CategoryAssessment("SOFTWARE", 0.9, false, List.of("SOFTWARE"), "history"));
        when(validator.validate(any(), any(), any(), any())).thenReturn(new ValidationResult(List.of(), false));
        when(decisions.decide(any(), any())).thenReturn(
                new AgentDecision("INV-1", AgentDecision.Outcome.APPROVED, "All checks passed", List.of(), false, Instant.now()));

        ProcessResult result = orchestrator.process(jsonRequest());

        assertThat(result.existing()).isFalse();
        assertThat(result.response().outcome()).isEqualTo(AgentDecision.Outcome.APPROVED);
        verify(approval).deliver(any());
        verify(categoryLearning).learn(any());
    }

    @Test
    void identicalReplayReturnsCachedResponseWithoutReprocessing() {
        InvoiceRecord existing = new InvoiceRecord();
        existing.setId(java.util.UUID.randomUUID());
        existing.setIdempotencyKey("key-1");
        existing.setRequestHash("hash-1");
        existing.setState(ProcessState.DECIDED);
        existing.setOutcome(AgentDecision.Outcome.APPROVED);
        when(requestService.validate(any())).thenReturn(validated("hash-1"));
        when(records.findByIdempotencyKey("key-1")).thenReturn(Optional.of(existing));

        ProcessResult result = orchestrator.process(jsonRequest());

        assertThat(result.existing()).isTrue();
        verify(parsers, never()).extract(any());
    }

    @Test
    void replayWithDifferentPayloadForSameKeyIsRejected() {
        InvoiceRecord existing = new InvoiceRecord();
        existing.setId(java.util.UUID.randomUUID());
        existing.setIdempotencyKey("key-1");
        existing.setRequestHash("hash-original");
        when(requestService.validate(any())).thenReturn(validated("hash-different"));
        when(records.findByIdempotencyKey("key-1")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> orchestrator.process(jsonRequest()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("different payload");
    }

    @Test
    void missingRequiredFieldsRoutesToHumanReviewWithoutCallingDecisionEngine() {
        when(requestService.validate(any())).thenReturn(validated("hash-1"));
        when(records.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(parsers.extract(any()))
                .thenReturn(new ExtractionResult(invoice(), 0.4, List.of("date"), "json", Map.of()));

        ProcessResult result = orchestrator.process(jsonRequest());

        assertThat(result.response().state()).isEqualTo(ProcessState.PENDING_REVIEW);
        assertThat(result.response().outcome()).isEqualTo(AgentDecision.Outcome.PENDING_HUMAN_REVIEW);
        verify(decisions, never()).decide(any(), any());
        verify(approval, never()).deliver(any());
    }

    @Test
    void parserFailureRoutesToHumanReviewInsteadOfPropagating() {
        when(requestService.validate(any())).thenReturn(validated("hash-1"));
        when(records.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(parsers.extract(any()))
                .thenThrow(new ToolExecutionException("JsonDocumentParserTool", "Invalid invoice JSON"));

        ProcessResult result = orchestrator.process(jsonRequest());

        assertThat(result.response().state()).isEqualTo(ProcessState.PENDING_REVIEW);
        verify(approval, never()).deliver(any());
    }
}
