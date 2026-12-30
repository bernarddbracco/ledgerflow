# LedgerFlow Smart Import Service

Python/FastAPI service for extracting candidate financial data from user-supplied
PDF, image, CSV, and XLSX documents with the Gemini Developer API.

> This is a deployed private extraction service, not a complete portfolio-import workflow.
> It does not authenticate LedgerFlow users, persist data, reconcile holdings, or
> write financial records. Keep Cloud Run IAM authentication enabled; the Core invoker
> identity has service-level `roles/run.invoker`, and the endpoint also validates the
> `X-Smart-Import-Token` header. The Core-side HTTP client is implemented in the feature branch and uses Google Workload Identity Federation to obtain a short-lived Cloud Run ID token, plus the shared service token. Core persists the extracted JSON as an owner-scoped draft with SHA-256 verification; the uploaded file itself is not stored.

## Deployment

The service is deployed privately to Google Cloud Run in `southamerica-east1` at
`https://ledgerflow-smart-import-881765401322.southamerica-east1.run.app`.
Public/unauthenticated invocation is disabled. Runtime secrets are supplied by
Google Secret Manager. The dedicated `ledgerflow-core-invoker` service account is
allowed to invoke this service; Core must obtain a Google Cloud ID token for this
service audience and send the shared `X-Smart-Import-Token` header.

## Local setup

Requires Python 3.12+.

```bash
cd smart-import-service
python -m venv .venv
# Windows PowerShell: .venv\Scripts\Activate.ps1
# Linux/macOS: source .venv/bin/activate
pip install -r requirements.txt
```

Set environment variables outside source control. `SMART_IMPORT_SERVICE_TOKEN` is a shared server-to-server secret that must be configured in the LedgerFlow Core and Smart Import service; do not expose it to browser clients:

```bash
# Linux/macOS
export GEMINI_API_KEY="your-key"
export GEMINI_MODEL="gemini-2.5-flash"
export SMART_IMPORT_SERVICE_TOKEN="long-random-secret"

# Windows PowerShell
$env:GEMINI_API_KEY="your-key"
$env:GEMINI_MODEL="gemini-2.5-flash"
$env:SMART_IMPORT_SERVICE_TOKEN="long-random-secret"
```

Run:

```bash
uvicorn app.main:app --reload --port 8081
```

Health check: `GET http://localhost:8081/health`

## Analyze a document

```bash
curl -X POST http://localhost:8081/api/v1/imports/analyze \
  -H "X-Smart-Import-Token: $SMART_IMPORT_SERVICE_TOKEN" \\
  -F "file=@statement.pdf;type=application/pdf"
```

Supported content types: PDF, JPEG, PNG, WebP, CSV, and XLSX. Upload size is
limited by `SMART_IMPORT_MAX_FILE_BYTES` (15 MiB by default). The service reads
the upload in memory and does not intentionally persist the original file.

## Environment

| Variable | Default | Purpose |
|---|---|---|
| `GEMINI_API_KEY` | unset | Gemini Developer API key; required for extraction |
| `GEMINI_MODEL` | `gemini-2.5-flash` | Model used for extraction |
| `SMART_IMPORT_SERVICE_TOKEN` | unset | Required shared secret for authenticated Core-to-service calls; endpoint returns 503 if missing |
| `SMART_IMPORT_MAX_FILE_BYTES` | `15728640` | Maximum upload size |
| `LOG_LEVEL` | `INFO` | Application log level |
| `PORT` | `8080` | HTTP port in the container |

Never commit API keys, upload contents, or real financial statements. Use synthetic
or anonymized fixtures during development. Review the Gemini API data-use terms for
the selected billing tier before sending any personal or confidential financial data.

## Extraction contract and safety boundaries

- The response includes an extraction UUID, SHA-256 of the uploaded file, model identifier, and extraction timestamp for provenance. These metadata values do not prove the extracted content is correct.
- The response is a proposal: document classification, position snapshots,
  investment transaction candidates, cash-movement candidates, warnings, and
  uncertain fields.
- Numeric values are returned as strings to avoid floating-point conversion.
  Locale normalization, currency validation, instrument matching, and business
  validation belong in the Java Core.
- A statement position is not a BUY transaction. The Core must reconcile snapshots
  against existing positions and transactions to prevent duplicate accounting.
- The service never writes to LedgerFlow databases and cannot execute operations.
- The authenticated Core must own user/portfolio authorization and only call this
  service server-to-server. Cloud Run IAM and the shared service-token check are
  implemented; request correlation, idempotency, malware scanning, and retention
  controls remain required before the complete import workflow is production-ready.
- Treat extracted text and model output as untrusted. The Core must validate all
  fields deterministically and require explicit user review/confirmation before
  persistence.
- Model output can be incomplete or wrong. Never treat a successful HTTP response
  as proof that extracted financial data is correct.

## Next steps

1. Add automated unit tests and representative synthetic document fixtures.
2. Configure Render managed OIDC / Google Workload Identity Federation for the Core service and validate private Cloud Run invocation with the dedicated invoker service account.
3. Add request correlation and durable import-job tracking.
4. Add extraction provenance (file hash, page/worksheet, model/version, timestamp).
5. Implement deterministic normalization and validation in Java.
6. Implement owner-scoped reconciliation and duplicate detection in Core.
7. Extend the preview into a review/confirmation UI and transactional, idempotent persistence.
8. Add usage metering and billing entitlement checks in Core before provider calls.
9. Evaluate malware scanning, encrypted temporary storage, retention/deletion, and
   production observability.
