# LedgerFlow Smart Import Service

Private Python/FastAPI document-extraction service using the Gemini Developer API. It extracts candidate investment positions, transactions, and cash movements from PDF, image, CSV, and XLSX documents.

> **Scope:** extraction only. This service does not authenticate LedgerFlow users, persist financial records, reconcile holdings, or execute financial operations. Core owns authorization, draft persistence, validation, reconciliation, review, confirmation, and any future financial writes.

## Deployment

The service is deployed privately to Google Cloud Run in `southamerica-east1`:

`https://ledgerflow-smart-import-881765401322.southamerica-east1.run.app`

Unauthenticated Cloud Run invocation is disabled. The dedicated `ledgerflow-core-invoker` service account is granted `roles/run.invoker` on this service. Requests must include both a Google-issued Cloud Run ID token (audience = service URL) and the shared `X-Smart-Import-Token` header.

## Integration status in LedgerFlow Core

**Implementation status:** the initial Core integration is implemented in `main`: authenticated upload, portfolio-ownership checks, private Cloud Run invocation, SHA-256 verification, owner-scoped extraction-draft persistence, extraction preview, and recent-draft history. **Deployment validation status:** the browser-to-Core-to-private-Cloud-Run-to-Core flow still requires a successful end-to-end verification in the deployed environment. This is a finite verification milestone, not an indication that the initial integration remains under development; update this status after exercising the deployed flow successfully and recording the evidence. The complete portfolio-import workflow remains under development.

- `POST /api/smart-import/analyze?portfolioId={uuid}` — authenticated multipart upload.
- `GET /api/smart-import/jobs?portfolioId={uuid}` — list the latest 25 drafts for the authenticated owner and portfolio.
- `GET /api/smart-import/jobs/{jobId}` — reopen a draft belonging to the authenticated owner.
- Core checks portfolio ownership before analysis and scopes history/retrieval to the authenticated owner.
- Core independently calculates SHA-256 from the uploaded bytes and rejects a response whose `source_file_sha256` does not match.
- Core persists extraction metadata, candidate counts, and the JSON payload in `smart_import_jobs`. The original uploaded file is not retained by Core.
- The browser never receives the Cloud Run ID token or shared service token.

These are extraction drafts only. The current UI supports upload, preview, and recent history; it does not yet offer field correction, deterministic financial validation, instrument matching, duplicate detection, reconciliation, confirmation, or financial persistence. No positions, investment transactions, or cash-ledger entries are created by this feature yet.

## Core → Cloud Run authentication (Render)

The Core Java client uses Google Application Default Credentials (ADC). Render's managed OIDC integration creates the external-account credential configuration and sets `GOOGLE_APPLICATION_CREDENTIALS` automatically after the required Render environment variables are configured. **Do not set or override `GOOGLE_APPLICATION_CREDENTIALS` manually.**

On the Render **Core web service**, configure:

| Variable | Value / purpose |
|---|---|
| `GCP_WORKLOAD_IDENTITY_PROVIDER` | Required. Full Google Workload Identity Provider resource name: `projects/{PROJECT_NUMBER}/locations/global/workloadIdentityPools/{POOL_ID}/providers/{PROVIDER_ID}`. |
| `GCP_SERVICE_ACCOUNT_EMAIL` | Required for this service-account impersonation setup. `ledgerflow-core-invoker@ledgerflow-platform.iam.gserviceaccount.com`. Render uses it when generating the ADC credential configuration. |
| `SMART_IMPORT_BASE_URL` | `https://ledgerflow-smart-import-881765401322.southamerica-east1.run.app` |
| `SMART_IMPORT_INVOKER_SERVICE_ACCOUNT` | Same invoker service-account email; Core uses it to request the Cloud Run ID token through IAM Credentials. |
| `SMART_IMPORT_SERVICE_TOKEN` | Shared secret matching the Smart Import service's Secret Manager value. Never expose it in frontend variables or commit it to source control. |

Render-managed OIDC for GCP requires a Pro workspace or higher. Configure the Google Workload Identity Pool provider to trust the Render workspace issuer and restrict its subject/attribute condition to the Core service. Grant that federated Render service principal `roles/iam.workloadIdentityUser` on the invoker service account. Grant the invoker service account `roles/iam.serviceAccountOpenIdTokenCreator` on itself so the Core client can call `generateIdToken`. The invoker service account must also retain `roles/run.invoker` on the Smart Import Cloud Run service.

Enable the Google IAM, Security Token Service, and IAM Service Account Credentials APIs. Use the **project number**, not project ID, in the provider resource name. After changing Render environment variables, deploy the Core service before testing.

References:
- [Render managed OIDC](https://render.com/docs/oidc)
- [Google Cloud Workload Identity Federation](https://cloud.google.com/iam/docs/workload-identity-federation)

## Local setup

Requires Python 3.12+.

```bash
cd smart-import-service
python -m venv .venv
# Windows PowerShell: .venv\\Scripts\\Activate.ps1
# Linux/macOS: source .venv/bin/activate
pip install -r requirements.txt
```

Set secrets outside source control:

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

Run locally:

```bash
uvicorn app.main:app --reload --port 8081
```

Health check: `GET http://localhost:8081/health`.

## Analyze a document

```bash
curl -X POST http://localhost:8081/api/v1/imports/analyze \
  -H "X-Smart-Import-Token: $SMART_IMPORT_SERVICE_TOKEN" \
  -F "file=@statement.pdf;type=application/pdf"
```

Supported content types: PDF, JPEG, PNG, WebP, CSV, and XLSX. The upload limit is 15 MiB. The service processes the upload in memory and does not intentionally persist the original file.

## Environment variables (Smart Import service)

| Variable | Default | Purpose |
|---|---|---|
| `GEMINI_API_KEY` | unset | Gemini Developer API key; required for extraction |
| `GEMINI_MODEL` | `gemini-2.5-flash` | Model used for extraction |
| `SMART_IMPORT_SERVICE_TOKEN` | unset | Shared server-to-server secret; endpoint returns 503 if missing |
| `SMART_IMPORT_MAX_FILE_BYTES` | `15728640` | Maximum upload size (15 MiB) |
| `LOG_LEVEL` | `INFO` | Application log level |
| `PORT` | `8080` | HTTP port in the container |

## Extraction contract and safety boundaries

- The response includes an extraction UUID, SHA-256 of the uploaded file, model identifier, and extraction timestamp. These values provide provenance, not proof of correctness.
- The response contains document classification, position snapshots, investment transaction candidates, cash-movement candidates, warnings, and uncertain fields.
- Numeric values are returned as strings to avoid floating-point conversion. Locale normalization, currency validation, instrument matching, and business validation belong in Java Core.
- A statement position is a snapshot, not a BUY transaction. Core must reconcile snapshots against existing positions and transactions to prevent duplicate accounting.
- Treat extracted text and model output as untrusted. A successful HTTP response is not proof that extracted financial data is correct.
- The Core draft currently stores the full extraction JSON payload in PostgreSQL. The original file is not stored, but extracted content may still contain sensitive information. No automatic draft-retention/deletion policy is implemented yet.
- The current integration does not provide request idempotency, immutable audit events, malware scanning, or production usage metering.

**Testing rule:** use synthetic or anonymized fixtures only. Do not upload real statements, account details, CPF/CNPJ values, or production financial documents until data-retention/deletion, security review, malware scanning, observability, and privacy requirements are implemented and approved.

## Remaining work

1. Add deterministic normalization and financial validation in Core.
2. Match extracted instruments against the Market Data catalog and Core instrument catalog.
3. Reconcile position snapshots against existing positions and investment transactions; detect duplicates.
4. Build editable review/correction UI with clear provenance and warnings.
5. Require explicit confirmation before any financial write.
6. Implement transactional and idempotent persistence for positions, investment transactions, and cash movements.
7. Add request correlation, immutable audit events, and operational observability.
8. Define extraction-draft retention, deletion, and data-protection controls.
9. Add representative synthetic fixtures, end-to-end tests, malware scanning, and usage metering.
