package com.company.invoiceagent.service;

import com.company.invoiceagent.api.InvoiceResponse;
import com.company.invoiceagent.api.ProcessInvoiceRequest;
import com.company.invoiceagent.api.ProcessResult;
import com.company.invoiceagent.api.ReviewRequest;
import com.company.invoiceagent.exception.ToolExecutionException;
import com.company.invoiceagent.model.AgentDecision;
import com.company.invoiceagent.model.PipelineResult.CategoryAssessment;
import com.company.invoiceagent.model.PipelineResult.ExtractionResult;
import com.company.invoiceagent.model.Invoice;
import com.company.invoiceagent.model.PipelineResult.ValidationResult;
import com.company.invoiceagent.persistence.DeliveryStatus;
import com.company.invoiceagent.persistence.InvoiceRecord;
import com.company.invoiceagent.persistence.InvoiceRecordRepository;
import com.company.invoiceagent.persistence.ProcessState;
import com.company.invoiceagent.tools.ApprovalApiClientTool;
import com.company.invoiceagent.tools.CategoryAnomalyTool;
import com.company.invoiceagent.tools.DocumentParserTool.DocumentInput;
import com.company.invoiceagent.tools.DocumentParserRouter;
import com.company.invoiceagent.tools.RuleValidatorTool;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Coordinates the end-to-end invoice processing pipeline: extraction, category
 * grounding, rule validation, decisioning, and delivery. Also handles idempotent
 * request submission, the human-review resolution workflow, and delivery retries.
 */
@Service
public class InvoiceOrchestrator {
    private final InvoiceRecordRepository records;
    private final DocumentParserRouter parsers;
    private final CategoryAnomalyTool anomaly;
    private final RuleValidatorTool validator;
    private final RequiredFieldValidator requiredFields;
    private final DecisionEngine decisions;
    private final ApprovalApiClientTool approval;
    private final DocumentRequestService requestService;
    private final InvoiceResponseMapper responses;
    private final CategoryLearningService categoryLearning;
    private final ObjectMapper mapper;
    private final ReasoningTraceService trace;
    private final FileStorageService fileStorage;

    public InvoiceOrchestrator(
            InvoiceRecordRepository records,
            DocumentParserRouter parsers,
            CategoryAnomalyTool anomaly,
            RuleValidatorTool validator,
            RequiredFieldValidator requiredFields,
            DecisionEngine decisions,
            ApprovalApiClientTool approval,
            DocumentRequestService requestService,
            InvoiceResponseMapper responses,
            CategoryLearningService categoryLearning,
            ObjectMapper mapper,
            ReasoningTraceService trace,
            FileStorageService fileStorage) {
        this.records = records;
        this.parsers = parsers;
        this.anomaly = anomaly;
        this.validator = validator;
        this.requiredFields = requiredFields;
        this.decisions = decisions;
        this.approval = approval;
        this.requestService = requestService;
        this.responses = responses;
        this.categoryLearning = categoryLearning;
        this.mapper = mapper;
        this.trace = trace;
        this.fileStorage = fileStorage;
    }

    /**
     * Validates and processes a new invoice submission. If a record already exists for
     * the request's idempotency key, returns the cached result instead of re-running
     * the pipeline. Also rejects the invoice if an identical file has already been
     * submitted under a different idempotency key.
     *
     * @param request the incoming process-invoice request
     * @return the resulting invoice response, with a flag indicating whether an
     *     existing (cached) record was returned
     */
    public ProcessResult process(ProcessInvoiceRequest request) {
        DocumentRequestService.ValidatedDocument document = requestService.validate(request);
        var existing = records.findByIdempotencyKey(request.idempotencyKey());
        if (existing.isPresent()) {
            verifyHash(existing.get(), document.requestHash());
            return new ProcessResult(responses.toResponse(existing.get()), true);
        }
        InvoiceRecord record = new InvoiceRecord();
        record.setId(UUID.randomUUID());
        record.setIdempotencyKey(request.idempotencyKey());
        record.setRequestHash(document.requestHash());
        record.setRequestContent(document.input().content());
        record.setRequestMimeType(document.input().mimeType());
        if (document.input().base64Data() != null) {
            record.setStoredFilePath(fileStorage.store(record.getId(), document.input().mimeType(), document.input().base64Data()));
        }
        record.setState(ProcessState.PROCESSING);
        record.setDeliveryStatus(DeliveryStatus.NOT_ATTEMPTED);
        record.setCreatedAt(Instant.now());
        record.setUpdatedAt(Instant.now());
        try {
            records.saveAndFlush(record);
        } catch (DataIntegrityViolationException ex) {
            InvoiceRecord concurrent = records.findByIdempotencyKey(request.idempotencyKey()).orElseThrow();
            verifyHash(concurrent, document.requestHash());
            return new ProcessResult(responses.toResponse(concurrent), true);
        }

        // Reject if the same file content was already submitted under a different idempotency key.
        boolean hashDuplicate = records.existsByRequestHashAndIdNotAndStateIn(
                document.requestHash(), record.getId(),
                List.of(ProcessState.PROCESSING, ProcessState.PENDING_REVIEW, ProcessState.DECIDED));
        if (hashDuplicate) {
            record.setState(ProcessState.DECIDED);
            record.setOutcome(AgentDecision.Outcome.REJECTED);
            record.setSummary("Duplicate submission: identical file content already submitted under a different idempotency key");
            record.setUpdatedAt(Instant.now());
            record.setDecidedAt(Instant.now());
            records.saveAndFlush(record);
            trace.record(record.getId(), "DUPLICATE_HASH", Map.of("reason", "Same file content already exists"));
            return new ProcessResult(responses.toResponse(record), false);
        }
        
        executePipeline(record, document.input());
        return new ProcessResult(responses.toResponse(records.findById(record.getId()).orElseThrow()), false);
    }

    /**
     * Re-runs the pipeline for a record stuck in {@code PROCESSING} or a processing
     * failure state, using its originally stored request content.
     *
     * @param id id of the invoice record to resume
     * @return the resulting invoice response
     * @throws IllegalStateException if the record is not eligible to be resumed
     */
    public InvoiceResponse resume(UUID id) {
        InvoiceRecord record = records.findById(id).orElseThrow();
        if (record.getState() != ProcessState.PROCESSING && record.getState() != ProcessState.FAILED) {
            throw new IllegalStateException("Only PROCESSING or processing-FAILED records can be resumed");
        }
        if (record.getState() == ProcessState.FAILED && record.getOutcome() != null) {
            throw new IllegalStateException("A decided record must use the delivery retry endpoint");
        }
        record.setState(ProcessState.PROCESSING);
        record.setFailureReason(null);
        record.setUpdatedAt(Instant.now());
        records.save(record);
        String base64Data = record.getStoredFilePath() == null
                ? null
                : Base64.getEncoder().encodeToString(fileStorage.load(record.getStoredFilePath()));
        executePipeline(record, new DocumentInput(
                record.getRequestContent(), record.getRequestMimeType(), base64Data));
        return responses.toResponse(records.findById(id).orElseThrow());
    }

    /**
     * Resolves a record pending human review to a final {@code APPROVED} or
     * {@code REJECTED} outcome, optionally applying a corrected invoice, then attempts
     * delivery.
     *
     * @param id id of the invoice record to resolve
     * @param request the reviewer's outcome, reason, and optional invoice correction
     * @return the resulting invoice response
     * @throws IllegalArgumentException if the requested outcome is not a final
     *     outcome, or an approval is requested without a complete invoice or while
     *     critical violations remain
     * @throws IllegalStateException if the record is not currently pending review
     */
    @Transactional
    public InvoiceResponse resolve(UUID id, ReviewRequest request) {
        if (request.outcome() == AgentDecision.Outcome.PENDING_HUMAN_REVIEW) {
            throw new IllegalArgumentException("Review must resolve to APPROVED or REJECTED");
        }
        InvoiceRecord record = records.findById(id).orElseThrow();
        if (record.getState() != ProcessState.PENDING_REVIEW) {
            throw new IllegalStateException("Invoice is not pending review");
        }
        Invoice invoice = request.correctedInvoice() != null
                ? request.correctedInvoice()
                : readInvoice(record);
        if (request.outcome() == AgentDecision.Outcome.APPROVED) {
            List<String> missing = requiredFields.missing(invoice);
            if (invoice == null || missing.size() > 0) {
                throw new IllegalArgumentException("Approval requires a complete corrected/current invoice; missing " + missing);
            }
            CategoryAssessment category = categoryForReview(invoice);
            ValidationResult validation = validator.validate(record.getId(), invoice, category, record.getRequestContent());
            if (validation.hasCriticalViolation()) {
                throw new IllegalArgumentException("Approval is prohibited while CRITICAL violations remain");
            }
            persistInvoice(record, invoice);
            persistCategory(record, category);
            writeJson(record::setViolationsJson, validation.getViolations());
        }
        record.setOutcome(request.outcome());
        record.setReviewedBy(request.reviewer());
        record.setReviewReason(request.reason());
        record.setHumanReview(true);
        record.setSummary("Human " + request.outcome().name().toLowerCase() + ": " + request.reason());
        record.setState(ProcessState.DECIDED);
        record.setDecidedAt(Instant.now());
        record.setUpdatedAt(Instant.now());
        records.save(record);
        trace.record(id, "HITL_RESOLVED", Map.of(
                "outcome", record.getOutcome(), "reviewer", record.getReviewedBy(), "reason", request.reason()));
        deliver(record);
        return responses.toResponse(record);
    }
    /**
     * Retries delivery for a decided record whose delivery has not yet succeeded.
     * A no-op if delivery already succeeded.
     *
     * @param id id of the invoice record to retry
     * @return the resulting invoice response
     * @throws IllegalStateException if the record has not been decided
     */
    public InvoiceResponse retryDelivery(UUID id) {
        InvoiceRecord record = records.findById(id).orElseThrow();
        if (record.getState() != ProcessState.DECIDED || record.getOutcome() == null) {
            throw new IllegalStateException("Only decided records can retry delivery");
        }
        if (record.getDeliveryStatus() == DeliveryStatus.SUCCEEDED) {
            return responses.toResponse(record);
        }
        deliver(record);
        return responses.toResponse(record);
    }

    /**
     * Retrieves the current state of an invoice record.
     *
     * @param id id of the invoice record
     * @return the corresponding invoice response
     */
    public InvoiceResponse get(UUID id) {
        return responses.toResponse(records.findById(id).orElseThrow());
    }

    /** Original uploaded image/PDF bytes for an invoice, if one was stored (JSON/text uploads have none). */
    public StoredFile file(UUID id) {
        InvoiceRecord record = records.findById(id).orElseThrow();
        if (record.getStoredFilePath() == null) {
            throw new java.util.NoSuchElementException("No stored file for invoice: " + id);
        }
        return new StoredFile(fileStorage.load(record.getStoredFilePath()), record.getRequestMimeType());
    }

    /** Raw file bytes for a stored invoice document, together with their MIME type. */
    public record StoredFile(byte[] content, String mimeType) {
    }

    /**
     * Lists all invoice records currently pending human review, oldest first.
     *
     * @return the pending invoice responses
     */
    public List<InvoiceResponse> pending() {
        return records.findByStateOrderByCreatedAtAsc(ProcessState.PENDING_REVIEW).stream()
                .map(responses::toResponse)
                .toList();
    }

    /**
     * Retrieves the recorded pipeline trace history for an invoice.
     *
     * @param id id of the invoice record
     * @return the trace events for that record, in chronological order
     * @throws java.util.NoSuchElementException if no record exists with the given id
     */
    public List<ReasoningTraceService.TraceEvent> trace(UUID id) {
        if (!records.existsById(id)) {
            throw new java.util.NoSuchElementException("Invoice not found: " + id);
        }
        return trace.find(id);
    }

    /**
     * Runs a single invoice through the full pipeline: extraction, required-field
     * check, category grounding, rule validation, decision, and delivery. Any stage
     * may stop the pipeline early by routing the record to human review instead of
     * continuing.
     */
    private void executePipeline(InvoiceRecord record, DocumentInput input) {
        try {
            ExtractionResult extraction = runExtractionStage(record, input);
            if (extraction == null) {
                return; // Required fields were missing; already routed to human review.
            }

            Invoice invoice = extraction.getInvoice();
            CategoryAssessment category = runCategoryGroundingStage(record, invoice);
            ValidationResult validation = runRuleValidationStage(record, invoice, category);
            AgentDecision decision = runDecisionStage(record, extraction, validation);

            // Persist once now that every field set by the stages above is on `record`.
            record = records.saveAndFlush(record);

            if (decision.getOutcome() == AgentDecision.Outcome.PENDING_HUMAN_REVIEW) {
                trace.record(record.getId(), "HITL_REQUIRED", Map.of("reason", decision.getRationale()));
                return;
            }
            deliver(record);
        } catch (ToolExecutionException ex) {
            handleToolFailure(record, input, ex);
        } catch (Exception ex) {
            handleUnexpectedFailure(record, ex);
        }
    }

    /**
     * Extraction stage: parses the raw upload into structured invoice fields with a
     * confidence score, persists the result, and routes to human review if any
     * required field is missing.
     *
     * @return the extraction result, or {@code null} if required fields were missing
     *     (in which case the record has already been routed to human review)
     */
    private ExtractionResult runExtractionStage(InvoiceRecord record, DocumentInput input) {
        trace.record(record.getId(), "EXTRACTION_STARTED", Map.of(
                "parser", parsers.selectedStrategy(input.mimeType()), "mimeType", input.mimeType()));

        ExtractionResult extraction = parsers.extract(input);
        persistExtraction(record, extraction);
        trace.record(record.getId(), "EXTRACTION_COMPLETED", Map.of(
                "parser", extraction.getParserUsed(),
                "confidence", extraction.getConfidence(),
                "missingFields", extraction.getMissingFields()));

        if (!extraction.getMissingFields().isEmpty()) {
            trace.record(record.getId(), "REQUIRED_VALIDATION", Map.of(
                    "passed", false, "missingFields", extraction.getMissingFields()));
            routeToReview(record, "Missing mandatory fields: " + extraction.getMissingFields());
            return null;
        }
        trace.record(record.getId(), "REQUIRED_VALIDATION", Map.of("passed", true));
        return extraction;
    }

    /**
     * Category grounding stage: assigns or confirms the invoice's category and flags
     * whether it is anomalous for the vendor, then persists the result.
     */
    private CategoryAssessment runCategoryGroundingStage(InvoiceRecord record, Invoice invoice) {
        CategoryAssessment category = anomaly.assess(invoice);
        invoice.setCategory(CategoryAnomalyTool.normalizeCategory(category.proposedCategory()));
        invoice.setCategoryConfidence(category.confidence());
        persistInvoice(record, invoice);
        persistCategory(record, category);
        trace.record(record.getId(), "CATEGORY_GROUNDING", Map.of(
                "category", safe(invoice.getCategory()), "confidence", category.confidence(),
                "anomalous", category.anomalous(), "basis", category.basis(),
                "allowedCategories", category.allowedCategories()));
        return category;
    }

    /**
     * Rule validation stage: runs the configured deterministic business rules (amount
     * limits, duplicates, blacklist, etc.) against the invoice and persists any violations.
     */
    private ValidationResult runRuleValidationStage(InvoiceRecord record, Invoice invoice, CategoryAssessment category) {
        ValidationResult validation = validator.validate(record.getId(), invoice, category, record.getRequestContent());
        writeJson(record::setViolationsJson, validation.getViolations());
        trace.record(record.getId(), "RULE_VALIDATION", Map.of("violations", validation.getViolations()));
        return validation;
    }

    /**
     * Decision stage: applies {@link DecisionEngine} policy to the extraction and
     * validation results to determine the final outcome, and persists it.
     */
    private AgentDecision runDecisionStage(InvoiceRecord record, ExtractionResult extraction, ValidationResult validation) {
        AgentDecision decision = decisions.decide(extraction, validation);
        persistDecision(record, decision);
        trace.record(record.getId(), "DECISION", Map.of(
                "outcome", decision.getOutcome(), "rationale", decision.getRationale()));
        return decision;
    }

    /**
     * Handles an expected tool failure (parser, AI call, etc.) by routing the record to
     * human review instead of letting the pipeline fail unhandled.
     */
    private void handleToolFailure(InvoiceRecord record, DocumentInput input, ToolExecutionException ex) {
        if (record.getParserUsed() == null) {
            record.setParserUsed(parsers.selectedStrategy(input.mimeType()));
        }
        record.setFailureReason(safeMessage(ex));
        routeToReview(record, "Manual review required because " + ex.getToolName() + " failed");
        trace.record(record.getId(), "TOOL_FAILURE_HITL", Map.of(
                "tool", ex.getToolName(), "reason", safeMessage(ex)));
    }

    /**
     * Handles an unexpected pipeline exception by marking the record {@code FAILED}
     * rather than leaving it stuck in {@code PROCESSING}.
     */
    private void handleUnexpectedFailure(InvoiceRecord record, Exception ex) {
        record.setState(ProcessState.FAILED);
        record.setFailureReason(safeMessage(ex));
        record.setUpdatedAt(Instant.now());
        records.saveAndFlush(record);
        trace.record(record.getId(), "PROCESSING_FAILED", Map.of("error", safeMessage(ex)));
    }
    /** Copies extraction results (parser used, confidence, missing/low-confidence fields, invoice) onto the record. */
    private void persistExtraction(InvoiceRecord record, ExtractionResult extraction) {
        record.setParserUsed(extraction.getParserUsed());
        record.setExtractionConfidence(extraction.getConfidence());
        writeJson(record::setMissingFieldsJson, extraction.getMissingFields());
        writeJson(record::setFieldConfidencesJson, extraction.getFieldConfidences());
        persistInvoice(record, extraction.getInvoice());
    }

    /** Copies invoice fields (vendor, number, amount, date, category) onto the record; a no-op if invoice is null. */
    private void persistInvoice(InvoiceRecord record, Invoice invoice) {
        if (invoice == null) {
            return;
        }
        invoice.setCategory(CategoryAnomalyTool.normalizeCategory(invoice.getCategory()));
        record.setVendor(invoice.getVendor());
        record.setInvoiceNumber(invoice.getInvoiceNumber());
        record.setAmount(invoice.getAmount());
        record.setInvoiceDate(invoice.getDate());
        record.setCategory(invoice.getCategory());
        writeJson(record::setInvoiceJson, invoice);
    }

    /** Copies category assessment fields (category, confidence, anomaly flag, basis, allowed categories) onto the record. */
    private void persistCategory(InvoiceRecord record, CategoryAssessment category) {
        record.setCategory(CategoryAnomalyTool.normalizeCategory(category.proposedCategory()));
        record.setCategoryConfidence(category.confidence());
        record.setCategoryAnomalous(category.anomalous());
        record.setCategoryBasis(category.basis());
        writeJson(record::setAllowedCategoriesJson, category.allowedCategories());
    }

    /** Copies the decision outcome onto the record and updates its state accordingly. */
    private void persistDecision(InvoiceRecord record, AgentDecision decision) {
        record.setOutcome(decision.getOutcome());
        record.setSummary(decision.getRationale());
        record.setUpdatedAt(Instant.now());
        if (decision.getOutcome() == AgentDecision.Outcome.PENDING_HUMAN_REVIEW) {
            record.setState(ProcessState.PENDING_REVIEW);
        } else {
            record.setState(ProcessState.DECIDED);
            record.setDecidedAt(decision.getDecidedAt());
        }
    }

    /** Marks the record as pending human review with the given reason, persists it, and records a trace event. */
    private void routeToReview(InvoiceRecord record, String reason) {
        record.setState(ProcessState.PENDING_REVIEW);
        record.setOutcome(AgentDecision.Outcome.PENDING_HUMAN_REVIEW);
        record.setSummary(reason);
        record.setUpdatedAt(Instant.now());
        records.saveAndFlush(record);
        trace.record(record.getId(), "HITL_REQUIRED", Map.of("reason", reason));
    }

    /**
     * Delivery stage: sends the decided invoice to the approval API, updates delivery
     * status and timestamps, and triggers category learning on success.
     */
    private void deliver(InvoiceRecord record) {
        record.setDeliveryStatus(DeliveryStatus.IN_PROGRESS);
        record.setDeliveryAttempts(record.getDeliveryAttempts() + 1);
        record.setDeliveryAttemptedAt(Instant.now());
        record.setDeliveryError(null);
        record = records.saveAndFlush(record);
        trace.record(record.getId(), "DELIVERY_ATTEMPT", Map.of(
                "attempt", record.getDeliveryAttempts(), "outcome", record.getOutcome()));
        try {
            approval.deliver(record);
            record.setDeliveryStatus(DeliveryStatus.SUCCEEDED);
            record.setDeliveredAt(Instant.now());
            record.setUpdatedAt(Instant.now());
            records.saveAndFlush(record);
            trace.record(record.getId(), "DELIVERY_SUCCEEDED", Map.of(
                    "attempt", record.getDeliveryAttempts(), "outcome", record.getOutcome()));
            categoryLearning.learn(record.getId());
        } catch (Exception ex) {
            record.setDeliveryStatus(DeliveryStatus.FAILED);
            record.setDeliveryError(safeMessage(ex));
            record.setUpdatedAt(Instant.now());
            records.saveAndFlush(record);
            trace.record(record.getId(), "DELIVERY_FAILED", Map.of(
                    "attempt", record.getDeliveryAttempts(), "error", safeMessage(ex)));
        }
    }
    /**
     * Determines the category assessment to use during human review: honors a
     * reviewer-supplied category as-is, otherwise re-runs the anomaly check.
     */
    private CategoryAssessment categoryForReview(Invoice invoice) {
        String category = CategoryAnomalyTool.normalizeCategory(invoice.getCategory());
        if (category != null) {
            invoice.setCategory(category);
            double confidence = invoice.getCategoryConfidence() == null ? 1.0 : invoice.getCategoryConfidence();
            return new CategoryAssessment(category, confidence, false, List.of(category), "human correction");
        }
        return anomaly.assess(invoice);
    }

    /** Deserializes the invoice stored on the record, or returns null if none is stored. */
    private Invoice readInvoice(InvoiceRecord record) {
        if (record.getInvoiceJson() == null || record.getInvoiceJson().isBlank()) {
            return null;
        }
        try {
            return mapper.readValue(record.getInvoiceJson(), Invoice.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Stored invoice evidence cannot be read", ex);
        }
    }

    /** Ensures a reused idempotency key was submitted with the same request content. */
    private void verifyHash(InvoiceRecord record, String hash) {
        if (!hash.equals(record.getRequestHash())) {
            throw new IllegalStateException("Idempotency key already exists for a different payload");
        }
    }

    private void writeJson(java.util.function.Consumer<String> setter, Object value) {
        try {
            setter.accept(mapper.writeValueAsString(value));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not persist invoice evidence", ex);
        }
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private String safeMessage(Exception ex) {
        String message = ex.getMessage();
        String safe = message == null ? "" : message.substring(0, Math.min(message.length(), 500));
        return ex.getClass().getSimpleName() + (safe.isBlank() ? "" : ": " + safe);
    }
}
