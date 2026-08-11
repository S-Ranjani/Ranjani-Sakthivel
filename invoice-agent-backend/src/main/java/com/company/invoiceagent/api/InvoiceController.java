package com.company.invoiceagent.api;

import com.company.invoiceagent.service.InvoiceOrchestrator;
import com.company.invoiceagent.service.ReasoningTraceService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * REST API for submitting invoices for processing and managing their lifecycle:
 * retrieval, review resolution, resume after failure, and delivery retry.
 */
@RestController
@RequestMapping("/api/invoices")
public class InvoiceController {
    private static final Logger logger = LoggerFactory.getLogger(InvoiceController.class);
    private final InvoiceOrchestrator orchestrator;

    public InvoiceController(InvoiceOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    /**
     * Processes raw invoice data (JSON or plain text) supplied directly as the request body.
     * MIME type is taken from {@code Content-Type}; {@code Idempotency-Key} is required and
     * prevents duplicate processing of the same submission.
     *
     * <pre>
     * POST /api/invoices/process/raw
     * Content-Type: application/json
     * Idempotency-Key: inv-001
     * Body: { "vendor": "...", "amount": ... }
     *
     * POST /api/invoices/process/raw
     * Content-Type: text/plain
     * Idempotency-Key: inv-002
     * Body: Invoice from XYZ vendor...
     * </pre>
     */
    @PostMapping(value = "/process/raw", consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.TEXT_PLAIN_VALUE})
    public ResponseEntity<InvoiceResponse> raw(
            @RequestBody String body,
            @RequestHeader("Idempotency-Key") String key,
            @RequestHeader("Content-Type") String mimeType) {
        return processResponse(orchestrator.process(new ProcessInvoiceRequest(key, body, mimeType, null)));
    }

    /**
     * Processes an invoice submitted as a multipart file upload. Supports
     * {@code application/json}, {@code text/plain}, {@code image/png}, {@code image/jpeg},
     * {@code image/webp}, and {@code application/pdf}. JSON/text files are extracted as text;
     * images and PDFs are base64-encoded for LLM vision processing.
     *
     * <pre>
     * curl -X POST http://localhost:8080/api/invoices/process/multipart \
     *   -F "idempotencyKey=inv-003" \
     *   -F "file=@invoice.json;type=application/json"
     *
     * curl -X POST http://localhost:8080/api/invoices/process/multipart \
     *   -F "idempotencyKey=inv-004" \
     *   -F "file=@invoice.png;type=image/png"
     * </pre>
     *
     * @throws Exception if the multipart file content cannot be read
     */
    @PostMapping(value = "/process/multipart", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<InvoiceResponse> multipart(
            @RequestParam("file") MultipartFile file,
            @RequestParam("idempotencyKey") String idempotencyKey) throws Exception {
        String mimeType = file.getContentType();
        if (mimeType == null || mimeType.isBlank()) {
            mimeType = "application/octet-stream";
        }
        mimeType = mimeType.split(";")[0].trim().toLowerCase();
        
        byte[] bytes = file.getBytes();

        // Clients often report the wrong content type for images; verify against magic bytes.
        if (mimeType.startsWith("image/")) {
            String detected = detectImageType(bytes);
            if (detected != null && !detected.equals(mimeType)) {
                logger.info("MIME type correction: client sent '{}', actual image is '{}'", mimeType, detected);
                mimeType = detected;
            }
        }
        
        ProcessInvoiceRequest request;

        if ("application/json".equals(mimeType) || "text/plain".equals(mimeType)) {
            request = new ProcessInvoiceRequest(
                    idempotencyKey,
                    new String(bytes, StandardCharsets.UTF_8),
                    mimeType,
                    null);
        }
        else if (mimeType.startsWith("image/") || "application/pdf".equals(mimeType)) {
            request = new ProcessInvoiceRequest(
                    idempotencyKey,
                    null,
                    mimeType,
                    Base64.getEncoder().encodeToString(bytes));
        }
        else {
            throw new IllegalArgumentException("Unsupported file type: " + mimeType
                    + ". Allowed: application/json, text/plain, image/*, application/pdf");
        }
        
        return processResponse(orchestrator.process(request));
    }
    
    /**
     * Detects image/PDF type from leading magic bytes, used to correct an incorrect
     * client-supplied content type.
     *
     * @return the detected MIME type, or {@code null} if unrecognized
     */
    private String detectImageType(byte[] bytes) {
        if (bytes == null || bytes.length < 12) return null;

        if (bytes[0] == (byte)0x89 && bytes[1] == (byte)0x50 && bytes[2] == (byte)0x4E && bytes[3] == (byte)0x47) {
            return "image/png"; // 89 50 4E 47
        }
        if (bytes[0] == (byte)0xFF && bytes[1] == (byte)0xD8 && bytes[2] == (byte)0xFF) {
            return "image/jpeg"; // FF D8 FF
        }
        if (bytes[0] == (byte)0x52 && bytes[1] == (byte)0x49 && bytes[2] == (byte)0x46 && bytes[3] == (byte)0x46
                && bytes.length > 11
                && bytes[8] == (byte)0x57 && bytes[9] == (byte)0x45 && bytes[10] == (byte)0x42 && bytes[11] == (byte)0x50) {
            return "image/webp"; // RIFF....WEBP
        }
        if (bytes[0] == (byte)0x25 && bytes[1] == (byte)0x50 && bytes[2] == (byte)0x44 && bytes[3] == (byte)0x46) {
            return "application/pdf"; // %PDF
        }
        return null;
    }

    /** Returns the current state of an invoice by id. */
    @GetMapping("/{id}")
    public InvoiceResponse get(@PathVariable UUID id) {
        return orchestrator.get(id);
    }

    /** Returns the recorded reasoning/tool-call trace for an invoice's processing pipeline. */
    @GetMapping("/{id}/trace")
    public List<ReasoningTraceService.TraceEvent> trace(@PathVariable UUID id) {
        return orchestrator.trace(id);
    }

    /** Returns the original uploaded image/PDF bytes, e.g. for the reviewer UI to preview the source document. */
    @GetMapping("/{id}/file")
    public ResponseEntity<byte[]> file(@PathVariable UUID id) {
        InvoiceOrchestrator.StoredFile file = orchestrator.file(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.mimeType()))
                .body(file.content());
    }

    /** Returns all invoices currently awaiting human review. */
    @GetMapping("/reviews/pending")
    public List<InvoiceResponse> pending() {
        return orchestrator.pending();
    }

    /**
     * Resolves an invoice pending human review with a final decision.
     *
     * @param request reviewer identity, outcome, reason, and optional corrected invoice data
     */
    @PostMapping("/{id}/review")
    public InvoiceResponse resolve(@PathVariable UUID id, @Valid @RequestBody ReviewRequest request) {
        return orchestrator.resolve(id, request);
    }

    /**
     * Re-runs the full processing pipeline (extraction, categorization, rules, decision,
     * delivery) for an invoice stuck in {@code PROCESSING} or left in {@code FAILED} state,
     * reloading the original file from disk. Intended for recovery after a timeout, crash,
     * or restart mid-processing.
     *
     * @return 202 Accepted, since reprocessing is asynchronous
     */
    @PostMapping("/{id}/resume")
    public ResponseEntity<InvoiceResponse> resume(@PathVariable UUID id) {
        return ResponseEntity.accepted().body(orchestrator.resume(id));
    }

    /**
     * Retries only the delivery step for an already-decided invoice whose delivery to the
     * external approval API previously failed. Does not re-extract, re-validate, or
     * re-decide. If delivery already succeeded, returns the existing result as a no-op.
     */
    @PostMapping("/{id}/delivery/retry")
    public InvoiceResponse retryDelivery(@PathVariable UUID id) {
        return orchestrator.retryDelivery(id);
    }

    private ResponseEntity<InvoiceResponse> processResponse(ProcessResult result) {
        HttpStatus status = result.existing() ? HttpStatus.OK : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(result.response());
    }
}
