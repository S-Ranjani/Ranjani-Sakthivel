# Invoice Processing Agent - Project Overview

## What This Project Does

A neuro-symbolic invoice processing system built with Spring Boot that:

1. **Extracts** invoice data from multiple formats (JSON, plain text, images, PDFs)
2. **Validates** data against business rules (amount thresholds, required fields, blacklists)
3. **Routes** invoices through a decision engine (auto-approve, auto-reject, or human review)
4. **Delivers** approved invoices to downstream systems with retry/recovery
5. **Tracks** full audit trail and reasoning for each invoice

**Core Philosophy**: "LLM proposes, rules dispose"
- AI extracts facts and categories (signals)
- Deterministic Java rules make final decisions (outcomes)
- No AI in the decision engine

The API is protected with HTTP Basic authentication and two roles — `UPLOADER` and `APPROVER` — and ships with a companion Angular frontend (`frontend/`).

---

## Quick Start (5 Minutes)

### 1. Prerequisites
- JDK 17+
- (Optional) Anthropic Claude API key from https://console.anthropic.com/settings/keys

### 2. Setup
```powershell
# Optionally enable AI-based extraction for images/PDFs
$env:CLAUDE_API_KEY = 'sk-ant-your-key-here'
$env:INVOICE_AI_PROVIDER = 'claude'
```

### 3. Run
```powershell
.\run.ps1
```

### 4. Test
Open Postman and import `postman-collection.json`, then run requests against `http://localhost:8080/api/invoices` using Basic auth (default dev credentials: `uploader` / `uploader123`, or `approver` / `approver123` for review endpoints).

---

## Project Structure

```
invoice-agent/
├── src/main/java/com/company/invoiceagent/
│   ├── api/                      # HTTP endpoints
│   │   ├── InvoiceController.java         # Main REST API (process, status, file, review, resume, retry)
│   │   ├── AuthController.java            # GET /api/auth/me — current user + role
│   │   ├── GlobalExceptionHandler.java    # Error responses
│   │   ├── ProcessInvoiceRequest.java     # Request DTOs
│   │   ├── InvoiceResponse.java           # Response DTOs
│   │   ├── ReviewRequest.java             # Human review input
│   │   └── MockApprovalController.java    # Mock downstream API (dev only)
│   │
│   ├── service/                  # Business logic
│   │   ├── InvoiceOrchestrator.java       # Main pipeline orchestration
│   │   ├── DecisionEngine.java            # Decision logic (approve/reject/review)
│   │   ├── DocumentRequestService.java    # Input validation
│   │   ├── RequiredFieldValidator.java    # Mandatory field checks
│   │   ├── CategoryLearningService.java   # Vendor category learning
│   │   ├── ReasoningTraceService.java     # Audit trail logging
│   │   ├── FileStorageService.java        # Saves uploaded invoice bytes to disk
│   │   └── InvoiceResponseMapper.java     # DTO mapping
│   │
│   ├── tools/                    # Reusable components
│   │   ├── DocumentParserRouter.java      # Parser selection (JSON vs LLM)
│   │   ├── DocumentParserTool.java        # Parser interface
│   │   ├── RuleValidatorTool.java         # Business rule validation
│   │   ├── CategoryAnomalyTool.java       # Category anomaly detection
│   │   ├── ApprovalApiClientTool.java     # Downstream API calls
│   │   ├── impl/
│   │   │   ├── JsonDocumentParserTool.java    # Deterministic JSON parser
│   │   │   └── LlmDocumentParserTool.java     # LLM-based extraction
│   │   └── DocumentInput.java            # Input metadata
│   │
│   ├── ai/                       # AI provider abstraction
│   │   ├── AiClient.java                  # Provider-neutral interface
│   │   ├── AiRequest.java                 # AI request structure
│   │   ├── AiResult.java                  # AI response structure
│   │   ├── ClaudeAiClient.java            # Anthropic Claude API implementation
│   │   └── DisabledAiClient.java          # No-op for testing
│   │
│   ├── persistence/              # Database entities & repositories
│   │   ├── InvoiceRecord.java             # Invoice state & metadata
│   │   ├── InvoiceRecordRepository.java   # JPA repository
│   │   ├── AuditEvent.java                # Audit trail events
│   │   ├── AuditEventRepository.java      # Audit repository
│   │   ├── VendorCategory.java            # Vendor category history
│   │   ├── VendorCategoryRepository.java  # Category repository
│   │   ├── ProcessState.java              # Enum: PROCESSING, PENDING_REVIEW, DECIDED, FAILED
│   │   └── DeliveryStatus.java            # Enum: NOT_ATTEMPTED, IN_PROGRESS, SUCCEEDED, FAILED
│   │
│   ├── model/                    # Data models
│   │   ├── Invoice.java                   # Invoice structure
│   │   ├── LineItem.java                  # Line item details
│   │   ├── ExtractionResult.java          # Parser output
│   │   ├── RuleViolation.java             # Violation details
│   │   ├── ValidationResult.java          # Validation output
│   │   ├── CategoryAssessment.java        # Category confidence & anomaly
│   │   ├── AgentDecision.java             # Decision outcome
│   │   └── BoundingBox.java               # Image region coordinates
│   │
│   ├── config/                   # Configuration & initialization
│   │   ├── AppConfig.java                 # Spring bean definitions
│   │   ├── BusinessRulesProperties.java   # Business rule settings
│   │   ├── AiProperties.java              # AI provider settings (Claude)
│   │   ├── ApprovalApiProperties.java     # Downstream API settings
│   │   ├── ParserProperties.java          # Parser settings
│   │   ├── FileStorageProperties.java     # invoice.storage.* settings
│   │   ├── SecurityConfig.java            # HTTP Basic auth, roles, CORS
│   │   └── SecurityProperties.java        # invoice.security.users settings
│   │
│   ├── exception/
│   │   └── ToolExecutionException.java    # Custom exception
│   │
│   └── InvoiceAgentApplication.java       # Spring Boot entry point
│
├── src/test/java/com/company/invoiceagent/
│   └── ...                                # JUnit 5 + Mockito + MockMvc tests (56 tests)
│
├── src/main/resources/
│   ├── application.yml                    # Spring Boot config (ai, parser, storage, security, rules, approval-api)
│   ├── application-dev.properties         # Dev profile overrides
│   ├── logback-spring.xml                 # Logging configuration
│   └── sample-invoices/                   # Sample test files
│       ├── sample-invoice.json
│       └── sample-invoice.txt
│
├── frontend/                              # Angular 19 SPA (login, Upload, Review Queue)
│
├── pom.xml                                # Maven dependencies
├── mvnw                                   # Maven wrapper (Unix)
├── mvnw.cmd                               # Maven wrapper (Windows)
├── .mvn/wrapper/                          # Maven wrapper configuration
│
├── .gitignore                             # Git exclusions
│
├── README.md                              # Getting started
├── ENV-SETUP.md                           # Environment configuration guide
├── POSTMAN-TESTING-GUIDE.md               # Testing all endpoints
├── PROJECT-OVERVIEW.md                    # This file
│
├── postman-collection.json                # 25 test scenarios
├── run.ps1                                # Start script (Windows)
├── docker-compose.yml                     # Optional: PostgreSQL for prod
│
└── data/                                  # H2 database + uploaded invoice files (local, git-ignored)
    ├── invoices.mv.db
    └── invoice-files/


```

---

## Key Files & Their Purpose

### Configuration Files
| File | Purpose | Commit? |
|------|---------|---------|
| `application.yml` | Spring Boot defaults (overridden by environment variables) | ✅ YES |
| `application-dev.properties` | Dev-profile overrides | ✅ YES |
| `.gitignore` | Git exclusion rules | ✅ YES |

There is no `.env` file mechanism in this project. Configuration is overridden by exporting environment variables directly in the shell before running `.\run.ps1` (e.g. `$env:CLAUDE_API_KEY = '...'`), or by passing `-D` system properties to Maven/the JAR.

### Documentation
| File | Purpose |
|------|---------|
| `README.md` | Quick start, API examples |
| `ENV-SETUP.md` | Environment variable setup and management |
| `POSTMAN-TESTING-GUIDE.md` | How to test endpoints in Postman |
| `PROJECT-OVERVIEW.md` | This architecture guide |

### Startup Scripts
| File | Purpose |
|------|---------|
| `run.ps1` | Start the application with the `dev` profile (Windows) |

### Build & Dependencies
| File | Purpose |
|------|---------|
| `pom.xml` | Maven dependencies and build config |
| `mvnw.cmd` | Maven wrapper entry point (Windows) |
| `.mvn/wrapper/` | Maven wrapper configuration |

### Testing
| File | Purpose |
|------|---------|
| `postman-collection.json` | 25 test scenarios for all endpoints |
| `src/main/resources/sample-invoices/` | Sample invoice files for testing |

---

## Processing Pipeline

```
┌──────────────────────────────────────────────────────────────────┐
│ 1. INPUT: Invoice (JSON / text / image / PDF)                    │
└──────────────────────────────┬───────────────────────────────────┘
                               ↓
┌──────────────────────────────────────────────────────────────────┐
│ 2. EXTRACTION                                                    │
│    - JsonDocumentParserTool: Deterministic, fast                 │
│    - LlmDocumentParserTool: Vision-based (requires Claude)       │
│    Output: Invoice with extracted fields + confidence            │
└──────────────────────────────┬───────────────────────────────────┘
                               ↓
┌──────────────────────────────────────────────────────────────────┐
│ 3. REQUIRED FIELD VALIDATION                                     │
│    Check: vendor, amount, date, invoiceNumber present            │
│    If MISSING → PENDING_HUMAN_REVIEW (skip anomaly check)        │
└──────────────────────────────┬───────────────────────────────────┘
                               ↓
┌──────────────────────────────────────────────────────────────────┐
│ 4. CATEGORY ANOMALY DETECTION                                    │
│    - Look up vendor history (approved invoices only)             │
│    - Check if category matches expected pattern                  │
│    - Flag unusual categories for review                          │
└──────────────────────────────┬───────────────────────────────────┘
                               ↓
┌──────────────────────────────────────────────────────────────────┐
│ 5. BUSINESS RULE VALIDATION                                      │
│    CRITICAL violations (auto-reject):                            │
│    - Amount > hard limit ($50k)                                  │
│    - Vendor on blacklist                                         │
│    - Negative/zero amounts                                       │
│    - Future dates                                                │
│                                                                  │
│    WARNING violations (route to HITL):                           │
│    - Amount > normal threshold ($5k)                             │
│    - Line item sum mismatch                                      │
│    - Low extraction confidence                                   │
│    - Category anomaly (low-confidence)                           │
│                                                                  │
│    INFO violations (log only):                                   │
│    - Duplicate vendor (within 90 days)                           │
└──────────────────────────────┬───────────────────────────────────┘
                               ↓
┌──────────────────────────────────────────────────────────────────┐
│ 6. DECISION ENGINE                                               │
│    Pure logic (no AI):                                           │
│    - CRITICAL violation → REJECTED                               │
│    - WARNING violation → PENDING_HUMAN_REVIEW                    │
│    - High confidence + no violations → APPROVED                  │
│    - Low confidence → PENDING_HUMAN_REVIEW                       │
└──────────────────────────────┬───────────────────────────────────┘
                               ↓
┌──────────────────────────────────────────────────────────────────┐
│ 7. DELIVERY                                                      │
│    If APPROVED: Send to ApprovalApiClientTool                    │
│    - Retry up to 3x on transient errors                          │
│    - Never retry on HTTP 4xx                                     │
│    - Idempotency-Key header prevents duplicates                  │
│                                                                  │
│    If delivery fails: deliveryStatus=FAILED (decision unchanged) │
│    Use /delivery/retry to resume                                 │
└──────────────────────────────┬───────────────────────────────────┘
                               ↓
┌──────────────────────────────────────────────────────────────────┐
│ 8. OUTPUT: Persisted InvoiceRecord                               │
│    - Process state: PROCESSING → PENDING_REVIEW → DECIDED        │
│    - Decision: APPROVED / REJECTED / PENDING_HUMAN_REVIEW        │
│    - Delivery state: NOT_ATTEMPTED → IN_PROGRESS → SUCCEEDED/FAILED
│    - Audit trail: Full trace of all decisions                    │
└──────────────────────────────────────────────────────────────────┘
```

---

## REST API Endpoints

All `/api/**` endpoints require HTTP Basic authentication. Endpoints marked **APPROVER** require that role; everything else under `/api/invoices/**` just requires an authenticated user (either `UPLOADER` or `APPROVER`).

### Authentication
- `GET /api/auth/me` — Returns `{ username, role }` for the current authenticated user

### Processing
- `POST /api/invoices/process` — Envelope (wraps content in JSON)
- `POST /api/invoices/process/raw` — Raw body (JSON or text)
- `POST /api/invoices/process/multipart` — File upload (auto-routes)

### Query
- `GET /api/invoices/{id}` — Invoice status and decision
- `GET /api/invoices/{id}/trace` — Full audit trail
- `GET /api/invoices/{id}/file` — Original uploaded bytes (image/PDF/JSON/text), as saved by `FileStorageService`
- `GET /api/invoices/reviews/pending` — Invoices awaiting review **(APPROVER)**

### Human Review
- `POST /api/invoices/{id}/review` — Approve/reject with optional corrections **(APPROVER)**

### Recovery
- `POST /api/invoices/{id}/resume` — Resume stuck processing
- `POST /api/invoices/{id}/delivery/retry` — Retry failed delivery

### Monitoring
- `GET /actuator/health` — Application health (no auth required)

Note: the previous `GET /api/invoices/debug/env` endpoint has been removed — it leaked whether `CLAUDE_API_KEY` was configured and is no longer part of the API.

---

## Technology Stack

| Layer | Technology |
|-------|-----------|
| Framework | Spring Boot 3.3.4 (Java 17+) |
| API | Spring Web (REST) |
| Security | Spring Security (HTTP Basic, role-based access) |
| AI Provider | Anthropic Claude (`ClaudeAiClient`) |
| Database | H2 (local) / PostgreSQL (production) |
| ORM | Spring Data JPA |
| Validation | Spring Validation |
| HTTP | Spring RestClient |
| Configuration | Spring ConfigurationProperties |
| AOP | Spring AOP (Resilience4j) |
| Resilience | Resilience4j (retry, circuit breaker) |
| Logging | SLF4J + Logback |
| JSON | Jackson |
| Utilities | Lombok (optional) |
| Testing | JUnit 5, Mockito, MockMvc (56 tests) |
| Frontend | Angular 19 (`frontend/`), served separately at `http://localhost:4200` |

---

## Configuration Management

### How Configuration Is Loaded

1. **Environment setup**: Set environment variables directly in your PowerShell session (e.g. `$env:CLAUDE_API_KEY = '...'`)
2. **Spring Boot read**: Application reads from `System.getenv()` via `${VAR:default}` placeholders in `application.yml`, or from `application-dev.properties` for dev-profile overrides
3. **Start**: `.\run.ps1` starts the app with `-Dspring.profiles.active=dev`; it also prints whether `CLAUDE_API_KEY` was found

### Externalized Properties

All business logic settings are externalized in `application.yml`:

```yaml
invoice:
  ai:
    provider: ${INVOICE_AI_PROVIDER:none}
    timeout: ${CLAUDE_TIMEOUT:30s}
  storage:
    directory: ${INVOICE_STORAGE_DIRECTORY:./data/invoice-files}
  security:
    users:
      - username: ${UPLOADER_USERNAME:uploader}
        password: ${UPLOADER_PASSWORD:uploader123}
        role: UPLOADER
      - username: ${APPROVER_USERNAME:approver}
        password: ${APPROVER_PASSWORD:approver123}
        role: APPROVER
  rules:
    normal-amount-threshold: ${NORMAL_AMOUNT_THRESHOLD:5000.00}
    hard-reject-threshold: ${HARD_REJECT_THRESHOLD:50000.00}
    required-fields: [vendor, amount, date, invoiceNumber]
    blacklist: [Blocked Vendor Ltd]
```

Change values by exporting the corresponding environment variable before starting the app:
```powershell
$env:NORMAL_AMOUNT_THRESHOLD = '10000.00'
.\run.ps1
```

---

## Development Workflow

### Daily Development
```powershell
# (One-time, optional) set a Claude API key for image/PDF extraction
$env:CLAUDE_API_KEY = 'sk-ant-your-key-here'
$env:INVOICE_AI_PROVIDER = 'claude'

# Start application
.\run.ps1

# Test with Postman (use Basic auth: uploader/uploader123 or approver/approver123)
# (import postman-collection.json)

# Or run the frontend
cd frontend
npm install
npm start

# View logs
# (console output + logs/reasoning-trace.jsonl)

# Stop: Ctrl+C
```

### Making Changes

1. **Code change** (e.g., new business rule)
2. **Save file**
3. **IDE recompiles automatically** (if using IntelliJ/Eclipse)
4. **Browser/Postman detects change** (if using Live Reload)
5. Or manually restart: `Ctrl+C`, then `.\run.ps1`

### Testing Changes

1. **Unit tests**: `.\mvnw.cmd test` — runs the JUnit 5 + Mockito + MockMvc suite (56 tests covering `DecisionEngine`, `RuleValidatorTool`, `CategoryAnomalyTool`, `DocumentParserRouter`, `DocumentRequestService`, `FileStorageService`, `InvoiceOrchestrator`, and `InvoiceController`)
2. **Integration tests**: Use Postman collection
3. **Manual testing**: See POSTMAN-TESTING-GUIDE.md

---

## Database

### H2 (Default Local)
- **File**: `./data/invoices.mv.db`
- **Web Console**: http://localhost:8080/h2-console (not exposed by default)
- **Pro**: No installation, portable, good for testing
- **Con**: Single-user, not for production

### PostgreSQL (Production)
- **Setup**: Run with `-Dspring.profiles.active=postgres` (see `docker-compose.yml`)
- **Connection**: See `application.yml` for connection settings
- **Pro**: Multi-user, production-grade, scalable
- **Con**: Requires Docker or local installation

### Switching Databases

Set environment variables before starting:
```powershell
# For H2 (default):
.\run.ps1

# For PostgreSQL:
$env:DB_URL = 'jdbc:postgresql://localhost:5432/invoice_agent'
$env:DB_USER = 'invoice'
$env:DB_PASSWORD = 'yourpassword'
.\mvnw.cmd spring-boot:run "-Dspring.profiles.active=postgres"
```

---

## Logging & Audit

### Application Logs
- **Location**: Console output + `logs/` directory
- **Format**: JSON lines (JSONL) for parseable audit trail
- **Retention**: 30-day rolling file retention

### Reasoning Trace
- **What**: Full audit trail of extraction, validation, category assessment, decision
- **Query**: GET `/api/invoices/{id}/trace`
- **Stored**: AuditEvent entities in database + JSONL files

### Debugging

Enable debug logging via environment variable:
```powershell
$env:LOG_LEVEL = 'DEBUG'
.\run.ps1
```

---

## Security

### Authentication & Authorization
- ✅ HTTP Basic authentication required on all `/api/**` endpoints (Spring Security, `SecurityConfig`)
- ✅ Two roles: `UPLOADER` (submit invoices, read records) and `APPROVER` (adds pending-review list and review decisions)
- ✅ Users configured via `invoice.security.users` in `application.yml`; default dev credentials `uploader/uploader123` and `approver/approver123`, overridable via `UPLOADER_USERNAME`/`UPLOADER_PASSWORD`/`APPROVER_USERNAME`/`APPROVER_PASSWORD`
- ✅ `GET /api/auth/me` returns the current user's username and role
- ✅ CORS restricted to `http://localhost:4200` (the Angular dev server)
- ✅ Sessions are stateless — every request carries the Basic auth header

### API Key Management
- ✅ `CLAUDE_API_KEY` set as an environment variable, never hardcoded
- ✅ Rotatable (change key, restart)
- ❌ Do NOT commit API keys to version control
- ❌ There is no `/api/invoices/debug/env` endpoint anymore — it used to leak whether the key was configured and has been removed

### HTTPS (Production)
- Use reverse proxy (nginx, Apache)
- SSL/TLS termination outside Spring
- Spring listens on HTTP (proxy handles encryption)

### Database Security
- ✅ H2: Single-user, local only
- ✅ PostgreSQL: Use strong passwords, limit network access

### Input Validation
- ✅ Required fields validated
- ✅ MIME types allowlisted
- ✅ Base64 validation
- ✅ Payload size limits

---

## Troubleshooting

### Application won't start
```powershell
# Check Java version
java -version  # Should be 17+

# Run with debug output
$env:LOG_LEVEL = 'DEBUG'
.\run.ps1
```

### CLAUDE_API_KEY is null
```powershell
# Set it in the same PowerShell session before running
$env:INVOICE_AI_PROVIDER = 'claude'
$env:CLAUDE_API_KEY = 'sk-ant-your-key'
.\run.ps1
```

### 401 Unauthorized on API requests
- Every `/api/**` request needs HTTP Basic credentials. Use `-u uploader:uploader123` (curl) or an `Authorization: Basic ...` header (PowerShell/Postman).
- Reviewing endpoints (`/api/invoices/reviews/pending`, `/api/invoices/{id}/review`) need the `approver` credentials specifically — `uploader` gets HTTP 403.

### Port 8080 already in use
```powershell
# Find what's using port 8080
netstat -ano | findstr :8080

# Kill the process (replace PID)
taskkill /PID 12345 /F

# Or use a different port
$env:SERVER_PORT = 9090
.\run.ps1
```

### Tests fail with "idempotency key already exists"
- Use unique `idempotencyKey` values in each test
- Or clear H2 database: delete `./data/invoices.mv.db` and restart

---

## Next Steps

1. **Read [ENV-SETUP.md](ENV-SETUP.md)** — How to configure environment variables
2. **Read [README.md](README.md)** — API usage examples
3. **Read [POSTMAN-TESTING-GUIDE.md](POSTMAN-TESTING-GUIDE.md)** — How to test all endpoints
4. **Import `postman-collection.json` into Postman** — 25 test scenarios
5. **Run `.\run.ps1`** — Start the application
6. **Execute a test** — POST /api/invoices/process to process an invoice (with Basic auth credentials)
7. **Run `.\mvnw.cmd test`** — Execute the JUnit 5 / Mockito / MockMvc test suite
8. **Run the frontend** — `cd frontend && npm install && npm start`, then open `http://localhost:4200`

---

## Support & Contribution

For issues or questions:
1. Check the troubleshooting section above
2. Review the logging output and audit trail
3. Test with Postman collection scenarios
4. Check documentation files (ENV-SETUP.md, POSTMAN-TESTING-GUIDE.md, README.md)

To contribute:
1. Create a feature branch
2. Make your changes
3. Test thoroughly with the Postman collection and `.\mvnw.cmd test`
4. Commit (ensure no API keys are committed)
5. Push and create a pull request
