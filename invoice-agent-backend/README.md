# Invoice Agent (backend)

A Java 21 / Spring Boot 3 service that processes invoices submitted as JSON, plain text, images, or PDFs. Text-like input can be parsed deterministically or read by Claude; images/PDFs always go through Claude. Every extracted fact then passes through deterministic business rules before the system decides to auto-approve, auto-reject, or route to a human reviewer.

The default setup uses file-backed H2, runs with `invoice.ai.provider=none` (JSON-only, no API key needed), and delivers decisions to a built-in mock approval endpoint — so the whole pipeline runs locally with zero external dependencies out of the box. A companion Angular app lives in the sibling `../invoice-agent-ui` directory.

## Architecture in one sentence

This is a **neuro-symbolic** pipeline: the AI (Claude) is only ever asked to *propose* facts — extracted fields, a category guess — and plain, deterministic Java code (`RuleValidatorTool`, `DecisionEngine`) makes every actual approve/reject/review decision. The AI can corrupt a fact; it can never skip a rule.

## Request flow

```
Controller → DocumentRequestService (SHA-256 hash, idempotency)
           → InvoiceOrchestrator.executePipeline()
                 1. Extraction        — JsonDocumentParserTool (plain JSON) or LlmDocumentParserTool (text/image/PDF via Claude)
                 2. Category grounding — CategoryAnomalyTool: checks this vendor's approved-category history first,
                                         only asks Claude when there's no usable history, always constrained to an explicit allowed list
                 3. Rule validation    — RuleValidatorTool: amount thresholds, vendor blacklist, duplicate detection,
                                         restricted line items (alcohol/tobacco), line-item arithmetic, prompt-injection scan
                 4. Decision           — DecisionEngine: pure if/else over violations + confidence, no AI call
                 5. Delivery           — ApprovalApiClientTool posts the decision to the approval API (mocked in dev),
                                         then CategoryLearningService records the vendor/category pair for next time
```

Any critical violation (blacklisted vendor, duplicate, amount over the hard limit) rejects immediately. Any warning-level issue or low extraction confidence routes to `PENDING_REVIEW` for a human. Everything else auto-approves.

## Key classes

- `InvoiceController` — `/process/raw` (raw body) and `/process/multipart` (file upload) for submission; `/{id}`, `/{id}/trace`, `/{id}/file` for reading back; `/{id}/resume`, `/{id}/delivery/retry` for recovery; `/reviews/pending`, `/{id}/review` for human review.
- `InvoiceOrchestrator` — the one class that decides what runs next and in what order; owns idempotency, the pipeline sequence, human review, and delivery retries.
- `DocumentParserRouter` — picks `JsonDocumentParserTool` or `LlmDocumentParserTool` based on MIME type and the configured strategy. `AiClient` is a provider-neutral interface; `ClaudeAiClient` is the only real implementation, `DisabledAiClient` is used when `invoice.ai.provider=none`.
- `RuleValidatorTool` — every deterministic check lives here, including a regex-based scan of the raw submitted text for prompt-injection attempts (e.g. "ignore previous instructions"), flagged as `PROMPT_INJECTION_SUSPECTED`.
- `CategoryAnomalyTool` — the "RAG-lite" grounding step: looks up a vendor's real approval history in the database instead of a vector store, and only calls Claude when that history is missing or thin.
- `FileStorageService` — writes the original uploaded image/PDF bytes to disk under `invoice.storage.directory` (default `./data/invoice-files`); only the resulting file path is persisted in the database, never the file's content.
- `InvoiceRecord` / `ProcessState` / `DeliveryStatus` — process state and delivery state are tracked independently; a decided invoice stays `DECIDED` even if delivery fails, and `/delivery/retry` recovers that separately.
- `SecurityConfig` / `SecurityProperties` — HTTP Basic auth, two hardcoded demo roles (`UPLOADER`, `APPROVER`) defined in `application.yml`, held in memory only (no user database).

## Authentication

All `/api/**` endpoints require HTTP Basic auth. `/actuator/health` and `/mock/approval/**` are open.

| Username | Password | Role | Can do |
|----------|----------|------|--------|
| `uploader` | `uploader123` | `UPLOADER` | Submit invoices, read individual records |
| `approver` | `approver123` | `APPROVER` | Everything UPLOADER can do, plus list/resolve pending reviews |

Override via `UPLOADER_USERNAME`, `UPLOADER_PASSWORD`, `APPROVER_USERNAME`, `APPROVER_PASSWORD` environment variables.

CORS is enabled for `http://localhost:4200` (the Angular dev server).

```powershell
curl.exe -u uploader:uploader123 http://localhost:8080/api/auth/me
```

## Running it

Requires JDK 21+. No local Maven install needed — the repo includes the Maven Wrapper.

```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

Starts on `http://localhost:8080`. Health check:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

H2 database file lives at `./data/invoices.mv.db`.

### Enabling Claude (optional — required for text/image/PDF input)

Without a key, `invoice.ai.provider` defaults to `none`: JSON invoices still process end-to-end, but text/image/PDF submissions fail extraction and route straight to human review.

```powershell
$env:CLAUDE_API_KEY = 'sk-ant-your-key-here'
$env:INVOICE_AI_PROVIDER = 'claude'
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

Or set `invoice.ai.claude-api-key` directly in `src/main/resources/application-dev.properties` (never commit a real key there).

### Configuration

Edit `src/main/resources/application.yml` / `application-dev.properties`:
- `invoice.parser.strategy` — `auto` (JSON→deterministic, everything else→Claude), `json`, or `llm`
- `invoice.ai.provider` — `claude` or `none`
- `invoice.rules.*` — amount thresholds, blacklist, restricted categories, duplicate window, confidence thresholds
- `invoice.storage.directory` — where uploaded files are written

## Submitting an invoice

```powershell
$headers = @{
  'Idempotency-Key' = 'sample-json-001'
  Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes('uploader:uploader123'))
}
$response = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/invoices/process/raw `
  -Headers $headers -ContentType 'application/json' `
  -InFile .\src\main\resources\sample-invoices\sample-invoice.json
$id = $response.id
```

File upload:

```powershell
curl.exe -i -X POST http://localhost:8080/api/invoices/process/multipart `
  -u uploader:uploader123 `
  -F "idempotencyKey=sample-multipart-001" `
  -F "file=@src/main/resources/sample-invoices/sample-invoice.json;type=application/json"
```

A first submission returns HTTP 202. Repeating the same idempotency key with the exact same payload returns the existing record with HTTP 200; reusing the key with a *different* payload returns HTTP 409. Submitting byte-identical content under a *different* key is caught separately (content-hash duplicate) and auto-rejected.

## Reading results back

```powershell
Invoke-RestMethod "http://localhost:8080/api/invoices/$id" -Headers $headers
Invoke-RestMethod "http://localhost:8080/api/invoices/$id/trace" -Headers $headers
Invoke-RestMethod "http://localhost:8080/api/invoices/$id/file" -Headers $headers -OutFile downloaded-invoice
```

`/trace` returns the full stage-by-stage audit log (`EXTRACTION_STARTED`, `CATEGORY_GROUNDING`, `RULE_VALIDATION`, `DECISION`, `DELIVERY_ATTEMPT`, ...). `/file` returns the original uploaded bytes for images/PDFs only — JSON/text submissions have none.

## Recovery

```powershell
Invoke-RestMethod -Method Post "http://localhost:8080/api/invoices/$id/resume" -Headers $headers
Invoke-RestMethod -Method Post "http://localhost:8080/api/invoices/$id/delivery/retry" -Headers $headers
```

`resume` only works on records stuck `PROCESSING` or failed before a decision. `delivery/retry` only works on a decided-but-undelivered record. Delivery retries (`APPROVAL_MAX_ATTEMPTS`, `APPROVAL_RETRY_WAIT`) and the circuit breaker only trigger on timeouts/network errors/5xx — never on 4xx.

## Human review

```powershell
$approverHeaders = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes('approver:approver123')) }
Invoke-RestMethod http://localhost:8080/api/invoices/reviews/pending -Headers $approverHeaders

$review = @{ outcome = 'APPROVED'; reviewer = 'alice'; reason = 'Verified against PO' } | ConvertTo-Json
Invoke-RestMethod -Method Post "http://localhost:8080/api/invoices/$id/review" -Headers $approverHeaders -ContentType 'application/json' -Body $review
```

Approval requires a complete invoice (current or corrected) and blocks while any `CRITICAL` violation remains. Rejection just needs a reviewer and reason.

## Frontend

A separate Angular 19 app lives in `../invoice-agent-ui` — login, an Upload page, and a Review Queue with bounding-box highlighting, calling this backend at `http://localhost:8080`. See its own README for setup.

## Tests

56 JUnit 5 + Mockito + MockMvc tests covering `DecisionEngine`, `RuleValidatorTool`, `CategoryAnomalyTool`, `DocumentParserRouter`, `DocumentRequestService`, `FileStorageService`, `InvoiceOrchestrator`, and `InvoiceController`.

```powershell
.\mvnw.cmd test
```

## Known limitations

Worth stating outright rather than discovering later: the rule engine is hand-written `if`/`else`, not a reusable rule-engine framework; there's no multi-step AI reasoning or agent loop (every AI call is single-shot); the prompt-injection check is a regex heuristic, not proof of an attack; only one AI provider (Claude) is supported; and the two demo user accounts are hardcoded in config with no real user management.
