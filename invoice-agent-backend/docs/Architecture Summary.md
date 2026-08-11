# Invoice Processing Agent

## Architecture Summary

```
┌─────────────────────────────────────────────────────────────────┐
│                        REST API Layer                            │
│                     InvoiceController.java                       │
│   /process  |  /process/raw  |  /process/multipart              │
└──────────────────────────┬──────────────────────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────────────────────┐
│                   Validation & Idempotency                       │
│   DocumentRequestService  →  SHA-256 hash  →  DB check          │
└──────────────────────────┬──────────────────────────────────────┘
                           │
                           ▼
┌─────────────────────────────────────────────────────────────────┐
│                    InvoiceOrchestrator                           │
│   (the "agent" — decides which tools run and in what order)     │
├─────────────────────────────────────────────────────────────────┤
│  Stage 1: EXTRACTION         (DocumentParserRouter)             │
│  Stage 2: CATEGORY GROUNDING (CategoryAnomalyTool)              │
│  Stage 3: RULE VALIDATION    (RuleValidatorTool)                │
│  Stage 4: DECISION           (DecisionEngine)                   │
│  Stage 5: DELIVERY           (ApprovalApiClientTool)            │
└─────────────────────────────────────────────────────────────────┘
```

---

## How Different Input Types Travel Through the System

### Entry Point: InvoiceController

| Endpoint | Input Type | What happens |
|----------|-----------|--------------|
| `POST /api/invoices/process` | JSON envelope | Client sends `{ idempotencyKey, content, mimeType, base64Data }` |
| `POST /api/invoices/process/raw` | Raw body | Content-Type header determines format; Idempotency-Key header required |
| `POST /api/invoices/process/multipart` | File upload | Multipart form with `file` + `idempotencyKey` fields |

**File:** `src/main/java/com/company/invoiceagent/api/InvoiceController.java`

---

## Input Type: JSON (`application/json`)

### Flow:
```
Client sends JSON invoice
       │
       ▼
InvoiceController
  - Detects mimeType = "application/json"
  - Builds ProcessInvoiceRequest(key, content=jsonString, mimeType, base64Data=null)
       │
       ▼
DocumentRequestService.validate()
  - Confirms mimeType is in allowed list
  - Verifies content is present (not base64 for JSON)
  - Computes SHA-256 hash for idempotency
  - Returns ValidatedDocument(DocumentInput, hash)
       │
       ▼
InvoiceOrchestrator.process()
  - Checks idempotency (same key? return cached result)
  - Creates InvoiceRecord, state=PROCESSING
  - Saves to database
  - Calls executePipeline()
       │
       ▼
DocumentParserRouter.parserFor("application/json")
  - Strategy = "auto" → selects "json" parser (because mimeType is application/json)
       │
       ▼
JsonDocumentParserTool.extract()
  - Uses Jackson ObjectMapper to deserialize JSON directly into Invoice.class
  - NO AI call needed — pure deterministic parsing
  - Confidence = 1.0 if all required fields present, 0.0 otherwise
  - Returns ExtractionResult(invoice, confidence, missingFields, "json", fieldConfidences={})
```

**Key files:**
- `InvoiceController.java` — receives the request
- `DocumentRequestService.java` — validates input format
- `DocumentParserRouter.java` — routes to correct parser
- `JsonDocumentParserTool.java` — deterministic JSON deserialization

### Example JSON input:
```json
{
  "vendor": "Acme Corp",
  "amount": 1500.00,
  "date": "2026-03-15",
  "invoiceNumber": "INV-001",
  "lineItems": [
    { "description": "Widget", "quantity": 10, "unitPrice": 150.00, "lineTotal": 1500.00 }
  ]
}
```

---

## Input Type: Plain Text (`text/plain`)

### Flow:
```
Client sends plain text invoice
       │
       ▼
InvoiceController
  - Detects mimeType = "text/plain"
  - Builds ProcessInvoiceRequest(key, content=textString, mimeType, base64Data=null)
       │
       ▼
DocumentRequestService.validate()
  - Same as JSON: validates, hashes
       │
       ▼
DocumentParserRouter.parserFor("text/plain")
  - Strategy = "auto" → selects "llm" parser (because mimeType is NOT application/json)
       │
       ▼
LlmDocumentParserTool.extract()
  - Builds a prompt with the JSON schema + extraction instructions
  - Calls ClaudeAiClient.complete(AiRequest)
    → AiRequest has: systemInstruction=prompt, untrustedContent=textString, mimeType, base64Data=null
       │
       ▼
ClaudeAiClient.complete()
  - Builds Claude API message with text-only content (no image block)
  - POST https://api.anthropic.com/v1/messages
  - Headers: x-api-key, anthropic-version: 2023-06-01
  - Body: { model, max_tokens, messages: [{ role: "user", content: [{ type: "text", text: ... }] }] }
  - Claude reads the text and extracts structured data
  - Returns AiResult(jsonString, "claude", modelName)
       │
       ▼
LlmDocumentParserTool (continued)
  - Strips any markdown code fences from Claude's response
  - Parses JSON into Invoice object
  - Validates fieldConfidences (must include vendor, amount, date, invoiceNumber)
  - Validates bounding boxes if present
  - Returns ExtractionResult(invoice, confidence, missingFields, "llm", fieldConfidences)
```

**Key files:**
- `LlmDocumentParserTool.java` — orchestrates AI extraction
- `ClaudeAiClient.java` — HTTP call to Claude API
- `AiRequest.java` / `AiResult.java` — provider-neutral data carriers

### Example text input:
```
Invoice from Acme Corp
Invoice #: INV-2024-001
Date: March 15, 2026
Amount: $1,500.00
Items: 10x Widget @ $150.00 each
```

---

## Input Type: Image (`image/png`, `image/jpeg`, `image/webp`)

### Flow:
```
Client uploads image file via multipart
       │
       ▼
InvoiceController.multipart()
  - Reads file bytes
  - Detects ACTUAL image type from magic bytes (not just Content-Type header)
    → PNG: bytes[0..3] = 89 50 4E 47
    → JPEG: bytes[0..2] = FF D8 FF
    → WebP: bytes[0..3] = RIFF, bytes[8..11] = WEBP
  - Corrects mimeType if client sent wrong one
  - Base64-encodes the image bytes
  - Builds ProcessInvoiceRequest(key, content=null, mimeType="image/webp", base64Data=encodedString)
       │
       ▼
DocumentRequestService.validate()
  - Confirms mimeType starts with "image/"
  - Verifies base64Data is valid Base64
  - Decodes to check payload size (≤ 10MB)
  - Returns ValidatedDocument
       │
       ▼
DocumentParserRouter.parserFor("image/webp")
  - Strategy = "auto" → selects "llm" parser (mimeType is NOT application/json)
       │
       ▼
LlmDocumentParserTool.extract()
  - Same prompt as text, but AiRequest now has base64Data set
       │
       ▼
ClaudeAiClient.complete()
  - Detects base64Data is present → builds multimodal message
  - Message content array has TWO parts:
    1. { "type": "text", "text": "<prompt + invoice text>" }
    2. { "type": "image", "source": { "type": "base64", "media_type": "image/webp", "data": "..." } }
  - Claude Vision reads the image and extracts invoice data
  - Returns structured JSON
       │
       ▼
LlmDocumentParserTool (continued)
  - Same validation as text path
  - Returns ExtractionResult
```

**Key difference from text:** The `ClaudeAiClient` adds an `image` content block when `base64Data` is present. Claude's vision model reads the actual image pixels.

**Magic byte detection in InvoiceController:**
```java
// WebP: RIFF....WEBP
if (bytes[0]==0x52 && bytes[1]==0x49 && bytes[2]==0x46 && bytes[3]==0x46
    && bytes[8]==0x57 && bytes[9]==0x45 && bytes[10]==0x42 && bytes[11]==0x50)
    → "image/webp"
```

---

## Input Type: PDF (`application/pdf`)

### Flow:
```
Client uploads PDF file
       │
       ▼
InvoiceController.multipart()
  - Reads file bytes
  - Detects PDF from magic bytes: bytes[0..3] = 25 50 44 46 (%PDF)
  - Base64-encodes the PDF bytes
  - Builds ProcessInvoiceRequest(key, content=null, mimeType="application/pdf", base64Data=encodedPdf)
       │
       ▼
DocumentRequestService.validate()
  - Confirms "application/pdf" is in allowed list
  - Validates Base64, checks size
       │
       ▼
DocumentParserRouter.parserFor("application/pdf")
  - Strategy = "auto" → selects "llm" (not JSON)
       │
       ▼
LlmDocumentParserTool.extract()
  - Sends to Claude with base64Data containing the PDF
       │
       ▼
ClaudeAiClient.complete()
  - Same as image path: adds image content block with media_type="application/pdf"
  - Claude can read PDFs natively via vision
  - Extracts text and structured data from PDF pages
       │
       ▼
  Returns ExtractionResult (same as other paths)
```

**Note:** PDF follows the same path as images — both are base64-encoded and sent to Claude's vision endpoint.

---

## After Extraction: The Common Pipeline (All Input Types)

Once extraction produces an `Invoice` object, the remaining stages are **identical** regardless of input type:

```
ExtractionResult (Invoice + confidence + missingFields)
       │
       ▼
┌─── Stage 2: Category Grounding ──────────────────────────────┐
│  CategoryAnomalyTool.assess(invoice)                         │
│                                                              │
│  1. Look up vendor history in VendorCategory table           │
│     → "What categories has this vendor been approved for?"   │
│  2. If sufficient history: use historical categories         │
│     If new vendor: use fallback categories from config       │
│  3. If invoice already has a category from extraction:       │
│     → Use it directly (no AI call)                           │
│  4. Otherwise: ask Claude to classify into allowed list      │
│  5. Check: is category in allowed list? Is confidence OK?    │
│     → anomalous = true/false                                 │
│                                                              │
│  Returns: CategoryAssessment(category, confidence,           │
│           anomalous, allowedCategories, basis)                │
└──────────────────────────────────────────────────────────────┘
       │
       ▼
┌─── Stage 3: Rule Validation ─────────────────────────────────┐
│  RuleValidatorTool.validate(invoice, category)               │
│                                                              │
│  Checks (each produces a RuleViolation):                     │
│  ┌────────────────────────┬──────────┬──────────────────┐    │
│  │ Rule                   │ Severity │ Outcome          │    │
│  ├────────────────────────┼──────────┼──────────────────┤    │
│  │ NEGATIVE_AMOUNT        │ CRITICAL │ Auto-reject      │    │
│  │ HARD_AMOUNT_LIMIT      │ CRITICAL │ Auto-reject      │    │
│  │ VENDOR_BLACKLIST       │ CRITICAL │ Auto-reject      │    │
│  │ DUPLICATE              │ CRITICAL │ Auto-reject      │    │
│  │ ZERO_AMOUNT            │ WARNING  │ Human review     │    │
│  │ AMOUNT_REVIEW          │ WARNING  │ Human review     │    │
│  │ FUTURE_INVOICE_DATE    │ WARNING  │ Human review     │    │
│  │ LINE_ITEM_SUM mismatch │ WARNING  │ Human review     │    │
│  │ LINE_ARITHMETIC error  │ WARNING  │ Human review     │    │
│  │ INCOMPLETE_LINE_ITEM   │ WARNING  │ Human review     │    │
│  │ RESTRICTED_LINE_ITEM   │ WARNING  │ Human review     │    │
│  │ CATEGORY_ANOMALY       │ WARNING  │ Human review     │    │
│  └────────────────────────┴──────────┴──────────────────┘    │
│                                                              │
│  Returns: ValidationResult(violations, isDuplicate)          │
└──────────────────────────────────────────────────────────────┘
       │
       ▼
┌─── Stage 4: Decision ────────────────────────────────────────┐
│  DecisionEngine.decide(extraction, validation)               │
│                                                              │
│  Priority order:                                             │
│  1. Any CRITICAL violation?  → REJECTED                      │
│  2. Low confidence OR any WARNING? → PENDING_HUMAN_REVIEW    │
│  3. All checks pass? → APPROVED                              │
│                                                              │
│  NO AI involved here. Pure if/else over numbers & booleans.  │
│                                                              │
│  Returns: AgentDecision(outcome, rationale, violations)      │
└──────────────────────────────────────────────────────────────┘
       │
       ▼
┌─── Stage 5: Delivery ────────────────────────────────────────┐
│  (Only if APPROVED or REJECTED — not for PENDING_REVIEW)     │
│                                                              │
│  ApprovalApiClientTool.deliver(record)                       │
│  - POST to configured approval API endpoint                  │
│  - Resilience4j retry (3 attempts) + circuit breaker         │
│  - Body: { processId, invoiceNumber, outcome, summary }      │
│                                                              │
│  On success: deliveryStatus=SUCCEEDED, learn category        │
│  On failure: deliveryStatus=FAILED, can retry later          │
└──────────────────────────────────────────────────────────────┘
       │
       ▼
┌─── Post-Delivery: Category Learning ─────────────────────────┐
│  (Only when delivery SUCCEEDED and outcome=APPROVED)         │
│                                                              │
│  CategoryLearningService.learn(recordId)                     │
│  - Saves vendor → category mapping to VendorCategory table   │
│  - Increments approvedCount                                  │
│  - Next time this vendor submits, category grounding uses    │
│    this history instead of fallback defaults                  │
└──────────────────────────────────────────────────────────────┘
```

---

## Visual Summary: Where AI Is Used vs. Deterministic Logic

```
                    ┌─────────────┐
                    │  AI (Claude) │
                    └──────┬──────┘
                           │
        ┌──────────────────┼──────────────────┐
        │                  │                  │
        ▼                  ▼                  ▼
 Text/Image/PDF      Category           (nowhere else)
  Extraction        Classification
 (LlmDocumentParser)  (CategoryAnomalyTool
                       .classifyViaAi())

        │                  │
        ▼                  ▼
┌──────────────────────────────────────────────┐
│         DETERMINISTIC JAVA RULES             │
│  (No AI — reproducible, auditable)           │
├──────────────────────────────────────────────┤
│  • JSON parsing (Jackson)                    │
│  • Required field check                      │
│  • Amount limits                             │
│  • Vendor blacklist                          │
│  • Duplicate detection (DB query)            │
│  • Line item arithmetic                      │
│  • Category anomaly check (confidence math)  │
│  • Decision engine (if/else)                 │
│  • Delivery + retry                          │
│  • Idempotency (SHA-256 hash)                │
└──────────────────────────────────────────────┘
```

---

## File Map

| Layer | File | Responsibility |
|-------|------|----------------|
| **API** | `api/InvoiceController.java` | REST endpoints, file upload, magic-byte detection |
| **API** | `api/DiagnosticController.java` | Claude connectivity test |
| **API** | `api/ProcessInvoiceRequest.java` | Input DTO |
| **API** | `api/InvoiceResponse.java` | Output DTO |
| **Validation** | `service/DocumentRequestService.java` | MIME validation, SHA-256 hashing |
| **Orchestration** | `service/InvoiceOrchestrator.java` | The "agent" — pipeline ordering |
| **Parsing** | `tools/DocumentParserRouter.java` | Routes to JSON or LLM parser |
| **Parsing** | `tools/impl/JsonDocumentParserTool.java` | Deterministic JSON→Invoice |
| **Parsing** | `tools/impl/LlmDocumentParserTool.java` | Claude-based extraction |
| **AI** | `ai/AiClient.java` | Provider-neutral interface |
| **AI** | `ai/ClaudeAiClient.java` | Claude API implementation |
| **AI** | `ai/DisabledAiClient.java` | Fallback when provider=none |
| **Category** | `tools/CategoryAnomalyTool.java` | RAG-lite category grounding |
| **Category** | `service/CategoryLearningService.java` | Post-approval category storage |
| **Rules** | `tools/RuleValidatorTool.java` | All business rules |
| **Decision** | `service/DecisionEngine.java` | APPROVED/REJECTED/REVIEW |
| **Delivery** | `tools/ApprovalApiClientTool.java` | External API call + resilience |
| **Config** | `config/AiProperties.java` | Claude settings |
| **Config** | `config/BusinessRulesProperties.java` | Thresholds, blacklists |
| **Config** | `config/ParserProperties.java` | Strategy, MIME allowlist |
| **Persistence** | `persistence/InvoiceRecord.java` | JPA entity |
| **Persistence** | `persistence/VendorCategory.java` | Vendor→category history |
| **Audit** | `service/ReasoningTraceService.java` | Full audit trail (JSONL) |

---

## State Machine

```
                    ┌────────────┐
                    │ PROCESSING │
                    └─────┬──────┘
                          │
              ┌───────────┼───────────┐
              │           │           │
              ▼           ▼           ▼
       ┌──────────┐ ┌─────────┐ ┌────────┐
       │ DECIDED  │ │ PENDING │ │ FAILED │
       │          │ │ REVIEW  │ │        │
       └────┬─────┘ └────┬────┘ └────┬───┘
            │             │           │
            │    Human resolves       │ resume()
            │      ┌──────┘           │
            │      ▼                  ▼
            │  ┌──────────┐     Back to PROCESSING
            │  │ DECIDED  │
            │  └────┬─────┘
            │       │
            ▼       ▼
       ┌───────────────┐
       │   DELIVERY    │
       │ (SUCCEEDED or │
       │   FAILED)     │
       └───────────────┘
```

---

## Idempotency

Every request requires an `idempotencyKey`. The system:
1. Computes SHA-256 of (mimeType + payload bytes)
2. Checks if a record with the same key already exists
3. If yes and same hash → returns cached result (HTTP 200)
4. If yes and different hash → throws error (HTTP 409)
5. If no → processes normally (HTTP 202)

This ensures the same invoice isn't processed twice, even if the client retries.
