# LedgerFlow

**Open-source financial platform for investment portfolio management and financial operations.**

LedgerFlow is an independent engineering project for organizing investment portfolios, recording financial operations, tracking positions and cash balances, integrating market data, and analyzing portfolio information.

Built with Java 25, Spring Boot 4, React, TypeScript, PostgreSQL, Apache Kafka, and Python/FastAPI, the project emphasizes financial correctness, accounting integrity, auditability, security, event-driven processing, and clear domain boundaries.

The current implementation provides owner-scoped investor and portfolio workflows. Broader institutional capabilities—such as organization administration, delegated access, and role-based operational workflows—remain part of the product evolution and are not represented as completed features.

> **Disclaimer:** LedgerFlow is an educational and open-source project. It does not execute real financial transactions, custody assets, or provide investment advice. Do not use it with real financial data or credentials.

## Live Demo

- **Frontend:** https://ledgerflow.bernarddbracco.workers.dev/
- **Core API:** https://ledgerflow-x1x4.onrender.com/
- **Repository:** https://github.com/bernarddbracco/ledgerflow

## Project Status

LedgerFlow currently consists of three independently deployable services:

1. **LedgerFlow Core** — Java 25 / Spring Boot application responsible for authentication, users, portfolios, transactions, accounting, valuation, and the financial assistant.
2. **Market Data** — independent Java 25 / Spring Boot microservice with its own PostgreSQL database. It integrates external data providers and publishes market-data events consumed by Core through Kafka.
3. **Smart Import** — Python / FastAPI document-extraction service using Google Gemini, deployed privately on Google Cloud Run. The Core integration adds an authenticated proxy, owner-scoped extraction drafts, and the initial upload/preview/history UI; this integration has been merged into `main`. The complete portfolio-import workflow is not yet implemented or released.

Core and Market Data have separate data ownership. Market Data → Kafka → Core projection delivery has been tested successfully.

### Implemented

**Authentication and security**
- Email and password authentication.
- Email verification and password recovery.
- Google OAuth 2.0 / OpenID Connect.
- Session-based authentication and CSRF protection.
- Authenticated API endpoints and user ownership controls.

**Financial assistant with Spring AI and Gemini**
- Functional financial assistant integrated into the LedgerFlow Core.
- Spring AI with Google Gemini, using ChatClient to orchestrate model interactions.
- Tool calling to let the model request supported application capabilities through backend tools.
- User-scoped context and portfolio information, keeping each user's data context isolated.
- Portfolio context built from Core projections, including market value by currency, asset-class and issuer concentration, and fixed-income indexer exposure based on residual cost basis.
- CDI and IPCA observations consumed from Core's Kafka-fed Market Data projection; deterministic calculations remain in Java.
- The model interprets requests and explains results; authoritative financial data access and business rules remain in backend services.

**Investment and portfolio management**
- Owner-scoped investor registry with CPF/CNPJ check-digit validation.
- Duplicate identity protection and masked CPF/CNPJ values in API responses.
- Owner-scoped portfolio management, including creation, listing, retrieval, update, and archive.
- Portfolio base-currency validation using ISO 4217 codes.
- Investment instrument catalog, search, and lifecycle management.
- Instrument metadata including asset class, currency, issuer, ISIN, and maturity.
- Owner-scoped BUY/SELL transaction history with fees, trade and settlement dates, and 8-decimal quantity precision.
- Idempotent investment transaction creation with portfolio-level locking.
- Mandatory owner-owned settlement account for new BUY/SELL operations, validated against the instrument currency.
- Settlement account details included in investment transaction history.
- Short-selling support with explicit quantity confirmation.
- FIFO lot accounting, realized P&L, and consolidated cost basis.
- Short-opening lots, short coverage, per-sale strategy snapshots, and immutable versioned FIFO allocation history.
- Audited corrections of confirmed investment transactions, including revision checks, mandatory reason, actor ID, before/after values, and deterministic downstream projection rebuild.
- Portfolio position projections and owner-scoped position APIs.
- Securities lending contracts for stocks and ETFs, with explicit portfolio and settlement-account links, collateral terms, counterparties, lifecycle status, and auditable closure.

**Cash management and accounting**
- Cash ledger for investment settlements, contributions, withdrawals, dividends, interest, amortization, fees, taxes, and signed adjustments.
- Investment BUY/SELL cash effects automatically linked to the transaction's settlement account.
- Manual cash movements require at least one owner-owned source or destination account; linked account currencies must match the ledger currency.
- Source and destination account links are preserved in reversals and audited corrections.
- Append-only cash ledger with compensating reversal entries.
- Daily per-currency closing-balance snapshots.
- Cash history calculated independently per currency; no FX conversion is implied.

**Market Data microservice**
- Independent Spring Boot 4 / Java 25 application with its own PostgreSQL database and Liquibase-managed schema.
- Provider adapters for Tesouro Direto, CVM, Banco Central do Brasil SGS, and the U.S. Bureau of Labor Statistics CPI-U.
- BCB SGS series support for CDI annualized and IPCA monthly observations.
- Authenticated manual import endpoints protected by a dedicated import token.
- B3 COTAHIST authorized-file import through multipart TXT or ZIP upload.
- ISIN-aware instrument matching, import provenance, audit history, and idempotent price imports for B3 files.
- Transactional Outbox for reliable publication of market-data events to Kafka.
- Market Data deployed on Google Cloud Run, with its dedicated Neon database and Liquibase migrations operational.
- A Tesouro Direto import persisted 58 of 58 prices with zero failures; Market Data Outbox → Kafka → Core projection delivery has been tested successfully.

**Smart Import — extraction drafts (initial integration)**
- Accepts PDF, JPEG, PNG, WebP, CSV, and XLSX documents up to 15 MiB.
- Browser sends the document only to the authenticated Core API; Core verifies portfolio ownership before invoking the private Cloud Run service.
- Core uses Render-managed OIDC / Google Workload Identity Federation through Application Default Credentials, then obtains a short-lived Cloud Run ID token. A separate shared service token is sent server-to-server; neither credential is exposed to the browser.
- Core verifies the SHA-256 reported by the extraction service against the uploaded bytes and stores extraction metadata, candidate counts, and the JSON extraction payload in the owner-scoped `smart_import_jobs` table.
- The original uploaded file is not retained by Core. Extraction drafts are not financial records and do not create positions, investment transactions, or cash-ledger entries.
- **Implementation status:** the initial Core integration is implemented in `main`: authenticated upload, portfolio-ownership checks, private Cloud Run invocation, SHA-256 verification, owner-scoped extraction-draft persistence, extraction preview, and recent-draft history. **Deployment validation status:** the complete browser-to-Core-to-Cloud-Run-to-Core flow still requires a successful end-to-end verification in the deployed environment. This is a finite verification milestone, not an indication that implementation is still being developed; update this status once the deployed flow has been exercised successfully and its evidence recorded.
- The complete portfolio-import workflow is still under development. Deterministic normalization, instrument matching, duplicate detection, position/transaction reconciliation, correction/review, explicit confirmation, and transactional/idempotent financial persistence remain outstanding.
- **Privacy restriction:** the current Smart Import configuration uses the Gemini Developer API free tier. Do not submit real financial statements or documents containing personal, banking, or other sensitive information. Use synthetic or anonymized fixtures only until the Gemini plan and data-protection controls have been reviewed and approved.

**Event-driven architecture and transaction processing**
- Apache Kafka producer and consumer integration.
- PostgreSQL Transactional Outbox and Consumer Inbox with event-ID deduplication and payload-collision detection.
- Versioned event envelopes, idempotent event processing, retry scheduling, and Dead Letter Topic handling.
- Scheduled outbox publisher with batch row locking using SKIP LOCKED.
- Investment transaction and market-price events update portfolio projections transactionally.
- Account creation and retrieval; atomic internal transfers.
- Transaction management with @Transactional, pessimistic locking, and consistent account-locking order.
- Transfer idempotency using request keys and payload fingerprints.
- Paginated transaction history.

**Observability and reliability**
- OpenTelemetry instrumentation for traces and metrics.
- Jaeger for local distributed-trace investigation.
- Prometheus metrics and alert rules.
- Grafana dashboards and Grafana Cloud hosted telemetry.
- HTTP, JDBC, and Kafka observations, trace-context propagation, and trace/span correlation in application logs.
- Production traces verified end to end in Grafana Cloud. Alert notification delivery through Alertmanager and further operational hardening remain future work.

**Frontend, testing, and delivery**
- Responsive React and TypeScript frontend.
- Financial dashboard, investor and portfolio workflows, account management, transfers, and transaction history.
- Authenticated Market Data Import Center for supported providers and authorized B3 COTAHIST files.
- Smart Import initial integration: authenticated upload, extraction preview, and owner-scoped draft history are implemented in `main`; deployed end-to-end verification remains an explicit release-check milestone.
- JUnit and Testcontainers unit and integration tests.
- GitHub Actions CI for backend verification, frontend tests/build, and service-specific workflows.
- Docker-based builds and deployments to Render, Google Cloud Run, Neon, and Cloudflare Workers.

### CI/CD and release pipeline

GitHub Actions is the release orchestrator for the Core API and frontend. The pipeline is being migrated in a staged way so that the existing frontend delivery remains active while Render-controlled backend deployment is configured.

**Implemented in `.github/workflows/ci.yml`**
- Backend Maven verification and frontend tests/build run as independent CI jobs.
- The Render backend deploy job and Cloudflare frontend deploy job are configured to run in parallel after both CI jobs succeed.
- The backend job deploys the exact commit SHA validated by CI through the Render API, waits for the Render deploy to reach `live`, and checks the Core API liveness endpoint.
- The frontend continues deploying to Cloudflare Workers after the same backend and frontend CI jobs pass.
- A final validation job checks both the Core API and frontend after both deploy jobs succeed.
- Production deploy jobs run only for pushes to `main` or a manual workflow dispatch on `main`; pull requests run verification only.
- The workflow does not cancel an already-running pipeline on the same ref, avoiding interruption during deployment.

**One-time activation steps for coordinated deployments**
1. In Render, open the `ledgerflow` Core API web service and disable **Auto-Deploy** only after the GitHub configuration below is complete. Keep the service running.
2. Create a scoped Render API key with **Deploys: Run** permission. Render documents that this permission also covers viewing deploys and their status/history, which the workflow needs for polling.
3. In GitHub repository **Settings → Secrets and variables → Actions**, add:
   - Repository secret `RENDER_API_KEY`: the Render API key.
   - Repository variable `RENDER_SERVICE_ID`: the Core API service ID.
   - Repository variable `CI_CD_DEPLOY_ENABLED`: set to `true` to activate the coordinated backend/frontend deployment jobs.
4. Keep the existing Cloudflare repository secrets `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID` configured.
5. After disabling Render Auto-Deploy and enabling the GitHub variable, manually run the CI workflow on `main` once to deploy and verify the current commit through the new pipeline.

**Current rollout state**
- The Core API Render service is named `ledgerflow`, connected to `main`, and uses `/actuator/health/liveness` as its health-check path.
- Render Auto-Deploy was observed enabled with the `checksPass` trigger at the time this README section was updated. It has intentionally not been changed yet.
- The backend deploy job is guarded by `CI_CD_DEPLOY_ENABLED == 'true'`; until the secret and repository variables are configured and Render Auto-Deploy is disabled, the existing Render deployment behavior remains in place.
- The frontend deploy job remains active during this setup period. Once `CI_CD_DEPLOY_ENABLED` is enabled, backend and frontend deploys run in parallel.
- The pipeline currently verifies deployment success and service availability. Automatic rollback and release-tag creation are not implemented yet.

**Release versioning policy**
- Distinguish the latest commit integrated into `main` from the latest version successfully published.
- The published version should be recorded only after both deployments and post-deployment checks succeed.
- The proposed sequential version format uses two digits after the decimal point: `1.00`, `1.01`, …, `1.99`, then `2.00`.
- Failed CI checks or deployments must not consume a published version number.
- Git tags (for example, `v1.25`) should identify published releases and must be created only after deployment validation succeeds.


**Data protection note:** CPF/CNPJ values are masked in API responses and duplicate-error messages avoid exposing document digits. Normalized document digits are currently stored in PostgreSQL without application-level field encryption. Application-level encryption and secure key management are roadmap items and are required before production use with real personal or financial data.

## Architecture

LedgerFlow uses independently deployable services with separate data ownership and asynchronous Kafka communication.

```text
React + TypeScript Frontend
          |
       HTTPS / REST
          |
    LedgerFlow Core ---------------------> Private Smart Import
    Java 25 / Spring Boot                  Python / FastAPI
    - Auth and portfolios                  Cloud Run + Gemini
    - Transactions/accounting              Extraction only
    - Financial assistant
          |
    Core PostgreSQL
          |
      Core Outbox
          |
         Kafka
          ^
          |
   Market Data Service
   Java 25 / Spring Boot
          |
   Market Data PostgreSQL

Core -> Smart Import: Cloud Run ID token + server-side shared token
```

**Core owns**
- Users, authentication, investors, portfolios, instruments, transactions, cash ledger, positions, valuation, and financial-assistant orchestration.
- Canonical instrument records and portfolio-specific context.
- Local projections of official market prices and economic indicators required for valuation.

**Market Data owns**
- External provider integrations and provider-specific access.
- Provider identifiers and external instrument mappings.
- Official market-price and economic-indicator observations.
- Import executions, source provenance, corrections, and import audit history.

**Smart Import owns**
- Document extraction and candidate-data generation only.
- The Core integration in `main` invokes the private service, verifies the uploaded-file SHA-256, and stores owner-scoped extraction drafts; original files are not retained by Core. The deployed end-to-end flow must be verified before describing the integration as deployment-validated.
- Extraction drafts are not financial records. Core remains responsible for deterministic validation, reconciliation, explicit user confirmation, and final transactional persistence.

**Data ownership rules**
- Each service owns its database; services do not share tables or schemas.
- Core does not call external market-data providers synchronously.
- Market Data publishes versioned domain events through its transactional Outbox.
- Core consumes events idempotently and stores local copies needed for its own business operations.
- AI-generated output does not replace deterministic financial calculations or backend authorization.

## Planned — Next Development Phases

- Complete Smart Import normalization, instrument matching, reconciliation, duplicate detection, review/confirmation, transactional/idempotent financial persistence, retention controls, malware scanning, and usage metering.
- Expand document identification, preview, institution-specific statement adapters, reconciliation, and incremental synchronization.
- Add richer portfolio analytics, including historical performance, benchmarks, volatility, drawdown, and scenario analysis.
- Extend the financial assistant with richer reporting and analytical workflows, while keeping financial calculations deterministic and traceable.
- Add application-level encryption for selected sensitive fields, managed key lifecycle, and stronger data-protection controls.
- Continue performance, contract, load, security, and operational testing.

## Engineering Principles

- Financial correctness over model-generated assumptions.
- Explicit ownership boundaries and authorization.
- Idempotent processing and auditable changes.
- Deterministic business rules and calculations.
- Observable, testable, and independently deployable services.
