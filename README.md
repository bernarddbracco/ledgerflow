# LedgerFlow

**Open-source investment portfolio management platform for individual investors, designed to evolve toward institutional workflows**

LedgerFlow is an open-source financial technology project for organizing investment portfolios, recording financial operations, tracking positions and cash balances, integrating market data, and analyzing portfolio performance. Its domain is designed to support individual investors as well as institutional investment workflows as the platform evolves.

Built with Java 25, Spring Boot 4, React, TypeScript, PostgreSQL, and Apache Kafka, LedgerFlow emphasizes financial correctness, accounting integrity, auditability, security, reliable event-driven processing, and clear domain boundaries.

The current implementation provides owner-scoped investor and portfolio workflows. Broader institutional capabilities—such as organization administration, delegated access, and role-based operational workflows—remain part of the product evolution and are not represented as completed features.

> **Disclaimer:** LedgerFlow is an educational and open-source project. It does not execute real financial transactions, custody assets, or provide investment advice. Do not use it with real financial data or credentials.

## Live Demo

- **Frontend:** https://ledgerflow.bracco42.workers.dev/
- **Core API:** https://ledgerflow-x1x4.onrender.com/
- **Repository:** https://github.com/bracco42/ledgerflow

## Project Vision

LedgerFlow aims to provide individual investors with a centralized platform to:

- Organize investment portfolios and settlement accounts.
- Register purchases, sales, and other investment transactions linked to settlement accounts.
- Track asset positions, cost basis, cash balances, and the accounts associated with each cash movement.
- Monitor market prices and historical data.
- Calculate portfolio valuation and investment performance.
- Track dividends, interest, fees, taxes, and other cash movements.
- Maintain an auditable financial history.
- Import market data from approved sources.
- Understand portfolio allocation and evolution over time.

## Project Status

The project currently consists of three independently deployable services: the Java/Spring Boot LedgerFlow Core, the Java/Spring Boot Market Data microservice, and the Python/FastAPI Smart Import extraction service. Core owns user, portfolio, transaction, accounting, and valuation domains. Market Data independently integrates external providers, stores official market observations in its own Neon PostgreSQL database, and publishes domain events consumed by Core through Kafka. Smart Import performs document extraction only; the Core-side integration and complete portfolio-import workflow remain under development.

### Implemented

**Authentication and security**
- Email and password authentication.
- Email verification and password recovery.
- Google OAuth 2.0 / OpenID Connect.
- Session-based authentication and CSRF protection.
- Authenticated API endpoints and user ownership controls.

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
- Securities lending contracts for stocks and ETFs, supporting LEND/BORROW directions, explicit portfolio and settlement-account links, collateral terms, counterparties, lifecycle status, and auditable closure. LEND contracts are limited by available unencumbered position quantity.

**Cash management and accounting**
- Cash ledger for investment settlements, contributions, withdrawals, dividends, interest, amortization, fees, taxes, and signed adjustments.
- Investment BUY/SELL cash effects automatically linked to the transaction's settlement account.
- Manual cash movements require at least one owner-owned source or destination account; linked account currencies must match the ledger currency.
- Source and destination account links are preserved in reversals and audited corrections.
- Append-only cash ledger with compensating reversal entries.
- Daily per-currency closing-balance snapshots.
- Cash history calculated independently per currency; no FX conversion is implied.
- Opening cash predating the ledger must be represented explicitly as an opening contribution or signed adjustment.

**Market Data microservice**
- Independent Spring Boot 4 / Java 25 application with its own PostgreSQL database and Liquibase-managed schema.
- Separate persistence for provider registry, instrument identifiers, official prices, economic indicators, and import execution history.
- Provider adapters for Tesouro Direto, CVM, Banco Central do Brasil SGS, and the U.S. Bureau of Labor Statistics CPI-U.
- BCB SGS series support for CDI annualized and IPCA monthly observations.
- Authenticated manual import endpoints protected by a dedicated import token.
- B3 COTAHIST authorized-file import through multipart TXT or ZIP upload. The parser handles fixed-width 245-byte records and imports supported cash-market BRL unit quotes; no public B3 download feed is assumed.
- ISIN-aware instrument matching, import provenance, audit history, and idempotent price imports for B3 files.
- Independent import execution tracking and provider scheduling components.
- Transactional Outbox for reliable publication of market-data events to the shared Kafka topic.
- Dedicated Market Data CI workflow with Java 25 Maven verification, PostgreSQL integration tests, live public-provider smoke tests, and Docker image build.

ANBIMA is not currently an active provider integration. It remains a future integration subject to authorized access, licensing, and data availability.

**Core market-data consumption**
- Core consumes domain events from the shared Kafka topic.
- Event-ID deduplication and idempotent processing protect local projections from duplicate delivery.
- Core maintains local copies of official prices and economic-indicator observations needed by portfolio valuation.
- Core only applies prices to instruments already onboarded and mapped in its own catalog; unknown provider instruments do not block event consumption.
- Portfolio valuation uses Core-owned data and does not require synchronous calls to Market Data or external provider APIs.

**Event-driven architecture**
- Apache Kafka producer and consumer integration.
- PostgreSQL Transactional Outbox.
- Scheduled outbox publisher with batch row locking using SKIP LOCKED.
- Versioned event envelope with event ID, event type, schema version, and aggregate metadata.
- Consumer Inbox with event-ID deduplication and payload-collision detection.
- Idempotent event processing and projection updates.
- Retry scheduling and Dead Letter Topic handling.
- Investment transaction and market-price events update portfolio projections transactionally.

**Financial transaction processing**
- Account creation and retrieval.
- Atomic internal account transfers.
- Transaction management with @Transactional.
- Pessimistic locking and consistent account-locking order.
- Transfer idempotency using request keys and payload fingerprints.
- Safe replay of previously completed transfer requests.
- Paginated transaction history.

**Frontend, testing, and delivery**
- Responsive React and TypeScript frontend.
- Financial dashboard, account management, transfers, and transaction history.
- Authenticated Market Data Import Center with Tesouro Direto, CVM, BCB SGS, BLS CPI-U, authorized B3 COTAHIST TXT/ZIP upload, and recent import execution history. The UI calls the Core API; the Core forwards requests server-side and keeps the Market Data import token out of the browser.
- JUnit and Testcontainers unit and integration tests.
- GitHub Actions CI validates the Core backend with Java 25, runs frontend tests with Node.js 24, and creates a production frontend build.
- After both Core and frontend CI jobs pass on `main`, GitHub Actions builds and deploys the frontend to Cloudflare Workers.
- A dedicated Market Data CI workflow runs Maven verification with PostgreSQL integration tests and live public-provider smoke tests, then builds the Docker image.
- A separate Cloud Run deployment workflow starts only after Market Data Service CI completes successfully on `main`. It deploys the exact commit tested by CI.
- Core backend hosted on Render; frontend hosted on Cloudflare Workers; PostgreSQL hosted on Neon, with separate database ownership for Core and Market Data.
- Market Data is deployed on Google Cloud Run. Its dedicated Neon database and Liquibase migrations are operational; a Tesouro Direto import persisted 58 of 58 prices with zero failures. Market Data Outbox → Kafka → Core projection delivery has been tested successfully.

**Data protection note:** CPF/CNPJ values are masked in API responses and duplicate-error messages avoid exposing document digits. Normalized document digits are currently stored in PostgreSQL without application-level field encryption. Application-level encryption and secure key management are roadmap items and are required before production use with real personal or financial data.

### Observability and Reliability — Implemented

**OpenTelemetry instrumentation, Jaeger distributed tracing, Prometheus metrics, Grafana dashboards, and alert rules are implemented.** LedgerFlow has application-level observability across the Spring Boot backend and Cloudflare edge, with local investigation and hosted telemetry in Grafana Cloud.

**Spring Boot backend instrumentation**
- OpenTelemetry tracing through Spring Boot Actuator, Micrometer Observation/Tracing, and OTLP.
- HTTP server request observations and duration histograms, including latency percentiles and HTTP 5xx metrics.
- JDBC query spans and metrics through Datasource Micrometer. Query operations are observed with SQL sanitization enabled; bind parameter values are not exported.
- Spring Kafka producer and listener observations, with trace-context propagation through Kafka headers.
- Outbox batch-publication tracing, pending-event gauge, and publication success/failure counters.
- Kafka delivery-retry, successful Dead Letter Topic recovery, and failed DLT-publication counters.
- Kafka client metrics, including maximum observed consumer fetch lag.
- Trace/span correlation IDs in application log output. Application logs are forwarded to Grafana Cloud for centralized investigation alongside telemetry.

**Local observability stack**
- OpenTelemetry Collector receives OTLP traces and metrics.
- Jaeger provides local distributed-trace storage and investigation.
- Prometheus scrapes Collector metrics and its own remote-write health metrics.
- Grafana is provisioned with Prometheus and Jaeger data sources and a LedgerFlow operational dashboard.
- Prometheus alert rules cover HTTP error rate/latency, Outbox backlog/publication failures, Kafka retries/DLT failures, client-side fetch lag, Collector availability, and Grafana Cloud remote-write health.

**Hosted telemetry and edge observability**
- The Render Core backend exports traces and metrics to Grafana Cloud through OTLP.
- Application logs are forwarded to Grafana Cloud through the configured log-ingestion path.
- Telemetry credentials are supplied through environment variables and are not stored in source control.
- Cloudflare Workers logs, invocation logs, traces, and runtime issue reporting are enabled.
- Production trace sampling is currently configured at 100% for the Core validation phase; this should be reviewed against telemetry usage and retention.

**Operational boundaries**
- The local Jaeger stack is for development and investigation; its all-in-one storage is in memory.
- Prometheus alert rules currently surface alert states in Prometheus; notification delivery through Alertmanager is not configured.
- Kafka records-lag-max is a client-side fetch-lag signal, not a complete consumer-group lag measurement.
- Representative production traces have been verified end to end in Grafana Cloud. Continued monitoring is needed as new application paths and integrations are added.

### Verified Kafka Event Flows

The following event flows have been verified in the Core event-driven architecture:

- investment.transaction.created
- market.price.updated

Outbox publication and corresponding consumer processing have been confirmed for these flows, including the Market Data runtime publishing through Kafka and Core applying the resulting local projections.

### Cloud Run Deployment — Market Data Runtime and Kafka Integration Verified

The Market Data microservice is an independently deployable Java 25 / Spring Boot 4 service with its own PostgreSQL persistence, provider adapters for Tesouro Direto, CVM, Banco Central do Brasil SGS (including CDI and IPCA), and BLS CPI-U, plus authenticated B3 COTAHIST TXT/ZIP file ingestion. It is deployed on Google Cloud Run, connects to its dedicated Neon PostgreSQL database, and manages its schema through Liquibase. A manual Tesouro Direto `DAILY_MARK_TO_MARKET` import completed successfully with 58 records processed, 58 prices persisted in `market_prices`, and zero errors. The Market Data Outbox → Kafka → Core projection flow has also been verified. The former Render Market Data staging service remains suspended and is retained only as a fallback.

### Planned — Next Development Phases

The next development cycle prioritizes richer generic file identification and preview, institution-specific statement adapters, reconciliation, incremental synchronization, and operational safeguards. Market Data runtime deployment and its Kafka-to-Core event flow are already verified.

1. **Market Data and Import Center:** the Market Data microservice, provider adapters, authenticated import APIs, B3 COTAHIST TXT/ZIP ingestion, import-run history API, and authenticated frontend Import Center are implemented and deployed. The Core-side proxy forwards requests server-side and keeps the import token out of the browser. The first manual Tesouro Direto import persisted 58 of 58 prices with zero failures, and Market Data Outbox → Kafka → Core projection delivery has been verified. Remaining work includes richer generic file identification/preview, institution-specific statement adapters, reconciliation, and incremental synchronization.
2. **GCP foundation and operations:** the GCP project, Artifact Registry, Workload Identity Federation pool/provider, deployer/runtime service accounts, IAM access, GitHub Actions variables, Secret Manager secrets, and runtime secret access are configured. Market Data is deployed on Cloud Run; Neon connectivity, Liquibase migrations, provider import, and Kafka delivery to Core projections have been verified. Billing budgets/alerts and future scheduling safeguards remain planned. Keep PostgreSQL on Neon initially and do not migrate the Core or provision GKE/Cloud SQL prematurely.
3. **Microservices evolution:** extract bounded contexts incrementally when domain ownership, independent scaling, and operational needs justify it. Preserve independent data ownership, versioned contracts, Outbox/Inbox reliability, and distributed observability.
4. **Portfolio analytics:** build deterministic financial calculations for returns, benchmarks, volatility, drawdown, concentration, exposures, and historical performance.
5. **Spring AI portfolio intelligence:** add natural-language portfolio questions, explanations, insights, and assisted reporting. Java domain services remain authoritative for financial calculations; AI interprets traceable, authorized results.
6. **Advanced financial features:** fixed-income yield curves, accrued interest, mark-to-curve valuation, FX conversion, additional asset classes, and Swaps.
7. **Financial data protection:** implement application-level AES-256-GCM encryption for selected sensitive fields, envelope encryption with managed keys, key rotation, access policies, and auditability. Validate effects on search, indexing, reporting, and database-level exposure before enabling real financial data.

**Cross-cutting engineering work:** OpenAPI / Swagger documentation, load and performance testing, contract testing, infrastructure as code, operational runbooks, security hardening, and cost governance remain planned until implemented and verified.

## Architecture

### Current Logical Architecture

LedgerFlow is evolving from a modular monolith into independently deployable services. Core and Market Data are separate Spring Boot applications with independent data ownership and asynchronous Kafka communication. Smart Import is a separate Python/FastAPI extraction service called server-to-server; it does not own financial persistence.

    React + TypeScript Frontend
                |
             HTTPS / REST
                |
        +-------+--------+
        |                |
    LedgerFlow Core   Market Data Service
    Spring Boot       Spring Boot
    Java 25           Java 25
        |                |
    Core PostgreSQL   Market Data PostgreSQL
        |                |
    Core Outbox       Market Data Outbox
        |                |
        +------ Kafka --+
                |
       ledgerflow.domain-events
                |
        Core event consumers
                |
      Inbox / local projections
                |
      Portfolio positions/valuation

**Core owns**
- Users, authentication, investors, portfolios, instruments, transactions, cash ledger, positions, and portfolio valuation.
- Canonical instrument records and portfolio-specific context.
- Local projections of official market prices and economic indicators required for valuation.

**Market Data owns**
- External provider integrations and provider-specific access.
- Provider identifiers and external instrument mappings.
- Official market-price and economic-indicator observations.
- Import executions, source provenance, corrections, and import audit history.

**Data ownership rules**
- Each service owns its database; services do not share tables or schemas.
- Core does not call external provider APIs synchronously.
- Market Data publishes versioned domain events through its transactional Outbox.
- Core consumes events idempotently and stores local copies needed for its own business operations.
- Unknown external instruments are not automatically made canonical in Core; instrument onboarding and mapping remain controlled by Core.

### Deployment Topology

The current deployment topology is:

- **LedgerFlow Core:** Render.
- **Market Data:** Google Cloud Run.
- **Smart Import:** private Google Cloud Run service; called server-to-server by Core when integration is completed.
- **Frontend:** Cloudflare Workers.
- **PostgreSQL:** Neon, with separate databases/projects or isolated database ownership for Core and Market Data.
- **Messaging:** shared Kafka cluster and the ledgerflow.domain-events topic.
- **Observability:** OpenTelemetry, Grafana Cloud, and the local Collector/Jaeger/Prometheus/Grafana stack.

Market Data is deployed on Google Cloud Run in `southamerica-east1`. The service is connected to its dedicated Neon database, Liquibase migrations are applied, provider imports have been verified, and the Market Data Outbox → Kafka → Core projection flow is working. The former Render staging instance remains suspended as a fallback.

### Event-Driven Processing

The Core and Market Data services use the Transactional Outbox pattern to publish domain events reliably.

    Market Data import
           |
      Provider adapter
           |
      Market Data DB transaction
           |
      +----+----------------+
      |                     |
    Market data        Outbox event
      |                     |
      +----------+----------+
                 |
               Commit
                 |
          Outbox publisher
                 |
               Kafka
                 |
          Core event consumer
                 |
          Inbox deduplication
                 |
       Local price/indicator projection
                 |
          Portfolio valuation

Key characteristics:
- Business changes and Outbox events are persisted atomically within each service.
- Kafka publication waits for broker acknowledgment.
- Consumers use event IDs for deduplication.
- Inbox claims and projection updates are transactionally coordinated in Core.
- Retry handling and Dead Letter Topic configuration isolate repeated processing failures.
- Market Data events use aggregate keys to preserve ordering for related records.

### Future Service Candidates

**Portfolio Analytics / Valuation Service** is a later candidate for extraction. It may own derived analytical workloads such as historical position and quantity snapshots, daily/monthly/annual/ITD returns, performance by portfolio and instrument, and historical recalculation. Its projections must be rebuildable from authoritative Core records and controlled incremental feeds. It will not own canonical instruments, original transactions, Cash Ledger entries, or official prices.

Other potential future services include:
- **Notification Service:** email and other user notifications.

Before extracting additional services, the project must establish clear domain ownership, versioned event contracts, independent data ownership, service-level Outbox/Inbox patterns, idempotency, contract testing, failure recovery, and distributed observability.

**Architectural principle:** keep service boundaries explicit, data ownership independent, and asynchronous communication reliable. Add distributed-system complexity only where it solves a real domain or operational problem.

## Smart Import — Private Extraction Microservice

The Python/FastAPI Smart Import extraction service is deployed as a **private Google Cloud Run service**. The Core-side authenticated extraction bridge and initial upload/preview UI are implemented on `feat/smart-import-core-ui`. The complete portfolio-import workflow is still in progress: extracted candidates are preview-only and are not persisted. Its Cloud Run URL is `https://ledgerflow-smart-import-881765401322.southamerica-east1.run.app`; unauthenticated/public access remains disabled.

### Implemented and deployed

- Python 3.12+, FastAPI, and the official Google GenAI Python SDK.
- Gemini-based extraction for PDF and image documents; CSV/XLSX tabular content is prepared for structured extraction.
- Structured response contract separates position snapshots, investment transaction candidates, and cash-movement candidates.
- Numeric values are preserved as strings at the extraction boundary to avoid premature floating-point conversion.
- Upload size limit, supported-content-type checks, in-memory processing, health endpoint, and container build.
- Shared-secret service authentication on the extraction endpoint (`X-Smart-Import-Token`); missing server configuration fails closed.
- Extraction provenance metadata: generated extraction ID, source-file SHA-256, model identifier, and UTC extraction timestamp.
- Basic API tests for health, authentication, and upload validation; dedicated Python CI workflow.
- Private Cloud Run deployment workflow using GitHub Workload Identity Federation, Artifact Registry, and Secret Manager.
- Cloud Run IAM invocation is restricted to the dedicated `ledgerflow-core-invoker` service account (`roles/run.invoker` granted on this service only); the application also validates `X-Smart-Import-Token`.
- No database writes, portfolio mutation, or direct financial operation execution.

### Target architecture

```text
Authenticated LedgerFlow Frontend
             |
             v
       LedgerFlow Core (Java)
  authentication / ownership / billing
             |
      authenticated server call
             v
     Smart Import (Python)
       FastAPI + Gemini
             |
     structured extraction result
             v
       LedgerFlow Core (Java)
  normalize -> validate -> match instruments
       -> reconcile -> review
             |
       user confirmation
             v
  idempotent transactional persistence
```

The Core remains authoritative for identity, authorization, financial rules, instrument matching, reconciliation, idempotency, billing entitlements, and persistence. Python is limited to document interpretation and candidate extraction. A position shown on a statement is a snapshot, not proof of a BUY/SELL operation. The system must not double count snapshots and transactions.

### Configuration and local run

See [smart-import-service/README.md](smart-import-service/README.md) for prerequisites, supported formats, API usage, environment variables, service authentication, and Docker instructions.

Set `GEMINI_API_KEY` as an environment variable or secret-manager value. Never commit it, expose it to the browser, or include it in logs. Use synthetic/anonymized documents for initial testing and review the Gemini API data-use terms for the selected billing tier before processing confidential financial data.

### Not yet implemented

- Configure Render managed OIDC for Google Cloud on the Core service, using the project Workload Identity Pool provider that trusts the Render workspace. Set `GCP_WORKLOAD_IDENTITY_PROVIDER` and `GCP_SERVICE_ACCOUNT_EMAIL=ledgerflow-core-invoker@ledgerflow-platform.iam.gserviceaccount.com`; grant the Render federated principal `roles/iam.workloadIdentityUser` on that service account and grant the service account `roles/iam.serviceAccountOpenIdTokenCreator` on itself. The Core service also needs `SMART_IMPORT_BASE_URL`, `SMART_IMPORT_INVOKER_SERVICE_ACCOUNT`, and `SMART_IMPORT_SERVICE_TOKEN` in its server-side environment. Render managed OIDC requires a Pro workspace or higher; see https://render.com/docs/oidc.
- The Core stores a durable, owner-scoped extraction draft and returns it in the preview/history UI. It does not store the original uploaded file or create financial positions, transactions, or cash-ledger entries. Financial records remain untouched until deterministic normalization, reconciliation, review/confirmation, and transactional persistence are completed.
- Durable file provenance/audit storage, malware scanning, encrypted temporary storage, retention/deletion controls, secret rotation, and production observability.
- Deterministic Java normalization and validation.
- Portfolio-scoped reconciliation and duplicate detection.
- User review/confirmation UI and transactional persistence.
- Usage metering, subscription/credit enforcement, and automated tests with representative fixtures.

Keep Smart Import private. The Core bridge, durable extraction drafts, and preview are the first integration slice, not a production-ready portfolio-import workflow. Do not persist any candidate before deterministic validation, reconciliation, explicit user confirmation, transactional/idempotent writes, usage metering, and operational controls are implemented and verified.

## Technology Stack

### Backend
- Java 25
- Spring Boot 4
- Spring Web
- Spring Security
- Spring Security OAuth2 Client
- Spring Data JPA
- Hibernate
- Bean Validation
- Spring Boot Actuator
- Liquibase
- Maven

### Event-Driven Processing
- Apache Kafka
- Spring Kafka
- PostgreSQL Transactional Outbox
- Consumer Inbox and event-ID deduplication
- Retry policies and Dead Letter Topic
- Event-driven portfolio projections

### Frontend
- React
- TypeScript
- Vite
- Tailwind CSS
- Lucide React

### Database
- PostgreSQL
- Neon

### Testing
- JUnit
- Spring Boot Test
- Testcontainers
- PostgreSQL integration testing
- Live public-provider smoke tests for Market Data

### Infrastructure and Deployment
- Docker and Docker Compose
- Render — Core backend hosting
- Google Cloud Run — target runtime for the Market Data microservice
- Google Artifact Registry — existing container image repository in `southamerica-east1`
- Google Secret Manager — configured runtime secret storage for Market Data, with access granted to the dedicated runtime service account.
- Cloudflare Workers — frontend hosting
- Neon — PostgreSQL hosting
- Apache Kafka — asynchronous service communication between Core and Market Data
- Google GenAI SDK / Gemini — document extraction in Smart Import
- GitHub Actions — CI/CD, including automatic Market Data Cloud Run deployment after successful CI on `main` and manual private Smart Import deployment
- GitHub — source control

### Observability
- OpenTelemetry — distributed tracing and OTLP export.
- Micrometer Observation/Tracing and Spring Boot Actuator.
- Datasource Micrometer — JDBC query instrumentation.
- OpenTelemetry Collector — local OTLP receiver and telemetry pipeline.
- Jaeger — local distributed tracing.
- Prometheus — metrics scraping, recording, and alert rules.
- Grafana — dashboards and exploration; Grafana Cloud for hosted traces, metrics, and logs.
- Cloudflare Workers observability — edge logs, invocation logs, traces, and runtime issues.

See [docs/observability.md](docs/observability.md) for local setup, Grafana Cloud configuration, security boundaries, and troubleshooting.

## Implemented Functional Domains

### 1. Authentication and Security

LedgerFlow supports:
- Email and password authentication.
- Email verification.
- Password recovery.
- Google OAuth 2.0 / OpenID Connect.
- Session-based authentication.
- CSRF protection.
- Authenticated API endpoints and user ownership controls.

Protected operations are associated with the authenticated user's ownership context.

### 2. Investor and Portfolio Management

The platform supports:
- Investor/client registry.
- CPF/CNPJ check-digit validation.
- Duplicate identity protection.
- Masking of CPF/CNPJ values in API responses.
- Portfolio creation, listing, retrieval, updating, and archiving.
- Portfolio base-currency validation.
- Association of portfolios with active investors owned by the authenticated user.

The intended product audience is the individual investor (CPF). Support for legal-entity identifiers in the current registry does not imply a B2B product direction.

### 3. Investment Instruments

The instrument catalog provides standardized financial asset references, including:
- Asset class.
- Currency.
- Issuer.
- ISIN.
- Maturity date.
- Normalized identifiers.
- Activation and deactivation lifecycle.

### 4. Investment Transactions and FIFO Accounting

The investment domain includes:
- BUY and SELL operations.
- Trade and settlement dates.
- Fees and quantity precision.
- Idempotent transaction creation.
- Portfolio-level locking.
- Short-opening lots and short coverage.
- FIFO lot creation and allocation.
- Realized P&L and consolidated cost basis.
- Versioned allocation history.
- Audited transaction corrections and deterministic projection rebuilds.

Historical limitations are explicit: legacy open positions are adopted as opening lots without inventing unknown trades or contract terms. Corrections before the supported FIFO accounting baseline are restricted until the complete historical lot data can be reconstructed safely.

### 5. Cash Ledger

The cash ledger records:
- Investment settlements.
- Contributions and withdrawals.
- Dividends and interest.
- Amortization.
- Fees and taxes.
- Signed adjustments.

The ledger is append-only. Existing entries are not edited or deleted; corrections use compensating reversal entries.

Daily cash history is calculated independently for each currency. The ledger is the source of truth; daily snapshots are derived and rebuildable.

#### Securities Lending API

| Method | Endpoint | Description |
|---|---|---|
| POST | /api/securities-lending | Create a LEND or BORROW contract |
| GET | /api/securities-lending?portfolioId={portfolioId} | List contracts for a portfolio |
| POST | /api/securities-lending/{id}/close | Close an open contract with a required audit reason |

Securities lending currently supports EQUITY and ETF instruments. The settlement account currency must match the instrument currency. Lending quantity is checked against open investment lots less quantities already committed to open LEND contracts. Actual fees, taxes, and cash movements remain separate Cash Ledger entries; the module does not accrue estimated income automatically.

#### Cash Ledger API

| Method | Endpoint | Description |
|---|---|---|
| POST | /api/portfolios/{portfolioId}/cash-ledger-entries | Append a cash entry |
| GET | /api/portfolios/{portfolioId}/cash-ledger-entries | Retrieve cash ledger |
| POST | /api/portfolios/{portfolioId}/cash-ledger-entries/{entryId}/reversals | Reverse a manual entry |
| GET | /api/portfolios/{portfolioId}/cash-history?currency=BRL | Retrieve daily cash history |

Every manual entry requires a reason and records the authenticated actor. Investment settlements must be corrected through the investment transaction workflow.

### 6. Market Data and Portfolio Valuation

The Market Data microservice retrieves, normalizes, stores, and publishes official market observations. The Core consumes these events and maintains its own local data required for investment valuation.

**Provider integrations currently implemented**
- **CVM:** fund reference data and daily fund information from published datasets.
- **Tesouro Direto:** government-bond rates and quote data from published datasets.
- **Banco Central do Brasil SGS:** economic indicator series, including CDI annualized and IPCA monthly observations.
- **BLS:** U.S. CPI-U observations through the public API.
- **B3 COTAHIST:** authorized TXT/ZIP file upload and parsing through the authenticated manual import API. This is not an automatic public B3 feed; the user/operator must supply an authorized file.

**Provider access and limitations**
- Public-provider adapters include live smoke tests in the Market Data CI workflow.
- B3 import is based on authorized file acquisition and controlled fixtures in automated tests. The current Cloud Run deployment keeps `MARKET_DATA_B3_COTAHIST_FILE_ENABLED=false`, which disables only the optional scheduled local-file poller; the authenticated manual TXT/ZIP upload endpoint remains available when the service import token is configured.
- ANBIMA is not an active integration; it requires a future decision on authorized access, licensing, and data availability.
- A provider being implemented does not imply that every historical period, instrument, or data product is available.

**Core responsibilities**
- The Core owns canonical instruments and portfolio-specific context.
- External provider identifiers are mapped to Core instruments through controlled matching.
- Only known and mapped Core instruments receive market-price projections.
- The Core stores local copies of prices and indicator observations for valuation.
- Portfolio valuations are calculated from investor positions and quantities; Market Data does not calculate investor-specific portfolio performance.

The Market Data service is deployed on Google Cloud Run. Neon connectivity, Liquibase migrations, the first manual Tesouro Direto import (58 prices, zero failures), and Kafka delivery to Core projections have been verified. The former Render staging instance is suspended and retained as a fallback.

## API Domains

The following are logical API domains. Exact routes and implementation status should be checked against their respective controllers.

| Domain | Responsibility |
|---|---|
| Authentication | User authentication and identity |
| Accounts | Account management |
| Transfers | Internal account transfers |
| Investors | Investor registry |
| Portfolios | Portfolio management |
| Instruments | Financial instrument catalog |
| Investment Transactions | BUY/SELL operations |
| Positions | Investment positions |
| Securities Lending | Stock/ETF lending and borrowing contracts |
| Cash Ledger | Portfolio cash movements |
| Market Data | External provider imports and official observations |
| Valuation | Portfolio mark-to-market calculations |

### Account and Transfer API

| Method | Endpoint | Description |
|---|---|---|
| POST | /api/accounts | Create an account |
| GET | /api/accounts | Retrieve authenticated user's accounts |
| POST | /api/transfers | Transfer funds between accounts |
| GET | /api/transfers | Retrieve paginated transfer history |

Transfers use database transactions, pessimistic locking, stable account-locking order, idempotency keys, payload fingerprints, and safe replay of completed requests.

### Market Data Import API

Market Data manual import endpoints and import history are protected by the X-Market-Data-Import-Token header. The browser must not call these endpoints directly. The authenticated Core proxy injects the token server-side and exposes session-protected routes under `/api/market-data/imports`.

| Method | Endpoint | Description |
|---|---|---|
| POST | /api/imports/tesouro-direto | Import latest Tesouro Direto data |
| POST | /api/imports/cvm | Import latest CVM fund data |
| POST | /api/imports/bcb-sgs | Import recent BCB SGS observations |
| POST | /api/imports/bcb-sgs/history | Import BCB SGS history |
| POST | /api/imports/bls-cpi | Import BLS CPI observations |
| POST | /api/imports/b3-cotahist | Upload an authorized COTAHIST TXT or ZIP file (multipart field: file) |
| GET | /api/imports/runs | Retrieve recent import executions (limit 1–100) |

The Core proxy exposes `GET /api/market-data/imports/runs` and `POST /api/market-data/imports/{provider}` to authenticated sessions. The POST route accepts multipart form data; for `b3-cotahist`, the file field is `file`. The Core service requires `MARKET_DATA_BASE_URL` and `MARKET_DATA_IMPORT_TOKEN` environment variables.

## Roadmap

### Phase 1 — Core Financial Transaction Processing
- [x] Account management.
- [x] Account creation and retrieval.
- [x] Internal account transfers.
- [x] Transactional debit and credit.
- [x] Atomic transfer operations.
- [x] Concurrency control.
- [x] Insufficient-funds validation.
- [x] Paginated transaction history.
- [x] Integration testing.
- [x] Backend and frontend deployment.

### Phase 2 — Authentication and Security
- [x] Spring Security integration.
- [x] Email and password authentication.
- [x] Google OAuth 2.0 / OpenID Connect.
- [x] Email verification.
- [x] Password recovery.
- [x] Session-based authentication.
- [x] CSRF protection.
- [x] User ownership and authorization.
- [ ] Application-level AES-256 encryption for sensitive financial and portfolio data.
- [ ] Use authenticated encryption (for example, AES-256-GCM) and envelope encryption with keys managed outside the application database.
- [ ] Integrate a managed key service/KMS, initially evaluating Google Cloud KMS.
- [ ] Define key rotation, access policies, recovery procedures, and audit logging.
- [ ] Identify encrypted fields and preserve only the minimum metadata needed for relationships and operational queries.
- [ ] Review query, indexing, sorting, aggregation, reporting, and performance implications before encrypting each field.
- [ ] Verify that direct PostgreSQL reads and database backups do not reveal protected financial values without the application-managed keys.

### Phase 3 — Investment Management
- [x] Investor registry.
- [x] Investment instrument catalog.
- [x] Portfolio management.
- [x] Investment transaction history.
- [x] BUY/SELL operations.
- [x] Position projections.
- [x] FIFO lot accounting.
- [x] Realized P&L and cost basis.
- [x] Short-selling support.
- [x] Audited transaction corrections.
- [x] Securities lending contracts for stocks and ETFs (LEND/BORROW), with settlement accounts and auditable closure.

### Phase 4 — Cash Management and Accounting
- [x] Cash ledger.
- [x] Investment settlements.
- [x] Link BUY/SELL cash settlements to the selected owner settlement account.
- [x] Require owner-owned source and/or destination accounts for manual cash movements.
- [x] Validate linked account ownership and currency against the cash ledger.
- [x] Display source and destination accounts in cash movement history.
- [x] Link manual cash movements to an asset held in the selected portfolio, with portfolio-membership and currency validation.
- [x] Preserve settlement account links in audited corrections and reversals.
- [x] Contributions and withdrawals.
- [x] Dividends and interest.
- [x] Fees, taxes, and amortization.
- [x] Compensating reversal entries.
- [x] Daily per-currency cash history.

### Phase 5 — Event-Driven Architecture
- [x] Core Transactional Outbox.
- [x] Kafka producer and consumer integration.
- [x] Versioned domain event envelope.
- [x] Consumer Inbox and event-ID deduplication.
- [x] Retry policies.
- [x] Dead Letter Topic configuration.
- [x] Selected Core event-flow verification.
- [x] Market Data transactional Outbox and Kafka publisher implementation.
- [x] Core consumers and local projections for market prices and economic indicators.
- [x] Verify Market Data-to-Kafka-to-Core event delivery in the GCP runtime.

### Phase 6 — Observability and Reliability
- [x] OpenTelemetry instrumentation, Jaeger distributed tracing, Prometheus metrics, Grafana dashboards, and alert rules.
- [x] Centralized application log forwarding to Grafana Cloud, alongside traces and metrics.
- [x] Enable Cloudflare Workers logs, invocation logs, traces, and runtime issue reporting.
- [x] OpenTelemetry instrumentation in the Spring Boot backend.
- [x] HTTP server observations, distributed tracing, latency histograms, and 5xx metrics.
- [x] JDBC query spans and metrics with SQL sanitization.
- [x] Kafka producer and consumer tracing with trace-context propagation.
- [x] OTLP trace and metric export configuration.
- [x] Local OpenTelemetry Collector and Jaeger trace investigation stack.
- [x] Prometheus metrics collection and self-monitoring.
- [x] Grafana operational dashboard and data-source provisioning.
- [x] Outbox backlog and publication success/failure metrics.
- [x] Kafka retry, DLT recovery/failure, and client-side fetch-lag metrics.
- [x] Prometheus operational alert rules for HTTP, Outbox, Kafka, Collector, and remote-write health.
- [x] Grafana Cloud hosted trace and metrics export configuration for the Render Core backend.
- [x] Verify representative Core production traces end to end in Grafana Cloud.
- [ ] Configure Alertmanager notification routing and delivery channels.
- [ ] Establish long-term sampling, retention, and telemetry-cost policies.
- [ ] Validate Market Data telemetry export from its GCP runtime.

### Phase 7 — Market Data, Import Center, and GCP
- [x] Define the separate Market Data service boundary and its independent PostgreSQL ownership.
- [x] Implement provider adapters for CVM, Tesouro Direto, BCB SGS (CDI/IPCA), and BLS CPI-U.
- [x] Implement authorized B3 COTAHIST TXT/ZIP upload and parsing.
- [x] Implement provider normalization, import execution tracking, idempotent persistence, and Market Data Outbox publication.
- [x] Implement Core-side Kafka consumption and local price/indicator projections for verified event flows.
- [x] Create the GCP project and the `ledgerflow` Artifact Registry repository in `southamerica-east1`.
- [x] Add automatic GitHub Actions deployment to Cloud Run after successful Market Data CI on `main`, using Workload Identity Federation.
- [x] Configure the GCP Workload Identity Pool/provider and IAM bindings for dedicated deployer and runtime service accounts.
- [x] Create the required Secret Manager secrets and grant the runtime service account access.
- [x] Deploy the Market Data service to Cloud Run and pass the runtime health check.
- [x] Validate Neon connectivity and Liquibase startup, execute provider imports, and verify Market Data Outbox → Kafka → Core projection flows.
- [ ] Configure billing budgets and alerts before sustained cloud usage.
- [ ] Configure authenticated Cloud Scheduler triggers after validating single-execution and idempotency safeguards.
- [x] Keep PostgreSQL on the dedicated Neon Market Data database initially.
- [x] Add the authenticated provider Import Center UI, B3 COTAHIST TXT/ZIP upload form, and recent import execution history.
- [ ] Extend the Import Center with generic file identification, preview, richer validation, and institution-specific statement import workflows.
- [ ] Build institution-specific adapters for banks, brokerages, fund administrators, and custodians.
- [ ] Add reconciliation workflows and all-or-nothing persistence for inconsistent imports.
- [ ] Add country/market calendars and index-specific publication conventions.
- [ ] Extend historical corrections, source prioritization, and incremental/versioned synchronization.
- [ ] Evaluate ANBIMA integration when authorized access and a concrete requirement exist.

B3 COTAHIST ingestion is based on files obtained through authorized means. Automated collection that conflicts with B3 access terms is out of scope.

### Phase 8 — Microservices Evolution
- [x] Define Core and Market Data service boundaries.
- [x] Establish independent data ownership for Core and Market Data.
- [x] Implement asynchronous communication through the shared Kafka topic.
- [x] Implement service-level Market Data Outbox and Core Inbox/idempotent consumers.
- [x] Create a dedicated Market Data CI workflow.
- [x] Add automatic Cloud Run deployment after successful Market Data CI on `main`.
- [x] Complete GCP Workload Identity Federation, IAM bindings, dedicated service accounts, and Secret Manager runtime access.
- [x] Complete the Cloud Run deployment and pass the liveness health check.
- [x] Validate runtime database connectivity, Kafka event delivery, and resulting Core projections.
- [ ] Establish and validate the long-term production release and rollback strategy for Cloud Run.
- [ ] Add contract testing for cross-service event schemas.
- [ ] Document eventual consistency, replay, and failure-recovery procedures.
- [ ] Design and later evaluate Portfolio Analytics / Valuation Service extraction for historical snapshots, returns, performance, and analytical workloads.
- [ ] Evaluate Notification Service extraction.
- [ ] Establish service-level SLOs and operational ownership.

### Phase 9 — Portfolio Experience
- [ ] Complete portfolio dashboard.
- [ ] Asset allocation visualization.
- [ ] Historical portfolio performance.
- [ ] Daily, monthly, annual, and ITD returns.
- [ ] Performance by portfolio and instrument.
- [ ] Advanced realized and unrealized results.
- [ ] Dividend and income reporting.
- [ ] Portfolio reports and exports.
- [x] Improved fixed-income contract tracking, including optional issue/accrual-start dates and configurable annual coupon frequency.
- [x] Store pre-fixed rate, yield day basis (business/calendar days), and exponential/linear yield convention.
- [x] Generate editable coupon dates with per-coupon amortization percentage, amortization base (issue value or value on coupon date), and interest-reincorporation flag.
- [x] Index registration UI with daily/monthly frequency, rate basis, publication date, and index-specific reference-period settings (including IPCA prior-month reference).
- [ ] Separate projected fixed-income cash flows from confirmed Cash Ledger entries; post actual cash movements only when confirmed.

### Phase 10 — Advanced Financial Features
- [ ] Fixed-income yield curves.
- [ ] Accrued interest.
- [ ] Mark-to-curve valuation.
- [ ] FX conversion.
- [ ] Additional asset classes.
- [ ] Advanced portfolio analytics.
- [ ] Swaps module: model swap contracts and lifecycle (e.g. interest-rate and FX swaps), legs, reference indexes, reset schedules, cash-flow generation, valuation, and risk reporting.
- [ ] Historical and comparative reporting.
- [ ] Generic file-import center for ZIP files and institution-specific portfolio, position, and transaction statements.
- [ ] Spring AI-assisted portfolio analysis, explanations, insights, and natural-language queries. Financial calculations, validations, and accounting rules must remain deterministic and implemented in the Java domain layer.

### Phase 11 — Smart Import

- [x] Create the initial Python 3.12 / FastAPI extraction service using Gemini.
- [x] Support initial PDF, JPEG, PNG, WebP, CSV, and XLSX extraction inputs.
- [x] Define structured candidate contracts for position snapshots, investment transactions, and cash movements.
- [x] Enforce a shared-secret header on the Python extraction endpoint.
- [x] Return extraction ID, source-file SHA-256, model identifier, and extraction timestamp.
- [x] Add initial API tests, Dockerfile, dedicated CI workflow, and service documentation.
- [x] Deploy the extraction service privately to Cloud Run with IAM authentication and Secret Manager integration.
- [x] Create a dedicated Core invoker identity and grant service-level `roles/run.invoker`.
- [x] Implement the authenticated Java Core client, Google ID-token acquisition through Render OIDC / Google Workload Identity Federation, and server-side shared-token forwarding.
- [x] Add an authenticated, portfolio-owner-scoped Core endpoint for document analysis.
- [x] Add the initial Smart Import upload and extraction-preview UI under the Intelligence navigation group; extraction results are not persisted.
- [ ] Add representative synthetic document fixtures and extraction-quality/contract tests.
- [ ] Add malware scanning and secure file-retention/deletion policies.
- [x] Persist owner-scoped extraction drafts, file SHA-256 provenance, model metadata, and candidate counts in Core.
- [ ] Add immutable audit events and retention/deletion controls for extraction payloads.
- [ ] Normalize and validate extracted values deterministically in Java.
- [ ] Match extracted instruments against the owner-scoped Core instrument catalog.
- [ ] Reconcile position snapshots with existing positions and transactions without double counting.
- [ ] Add a review/confirmation experience before any financial record is created.
- [ ] Persist confirmed imports transactionally and idempotently.
- [ ] Enforce AI subscription allowance and prepaid-credit metering before provider calls.
- [ ] Add end-to-end tests across Core, Smart Import, and the frontend.

## Running Locally

### Prerequisites
- Java 25.
- Docker and Docker Compose.
- Node.js and npm.
- Maven (or use the Maven wrapper).

### 1. Clone the repository

    git clone https://github.com/bracco42/ledgerflow.git
    cd ledgerflow

### 2. Configure environment variables

Configure the Core database connection:

    export DB_URL="jdbc:postgresql://localhost:5432/ledgerflow"
    export DB_USERNAME="ledgerflow"
    export DB_PASSWORD="your_local_password"

Configure Google OAuth, email provider credentials, and frontend URL according to the application's environment configuration.

Never commit credentials, API keys, or .env files.

### 3. Start PostgreSQL

    docker compose up -d postgres

### 4. Start the Core backend

From the repository root:

    ./mvnw spring-boot:run

Core backend default address: http://localhost:8080

### 5. Start the Market Data service

From the Market Data service directory:

    cd market-data-service
    mvn spring-boot:run

The Market Data service uses its own PostgreSQL database. Configure MARKET_DATA_DB_URL, MARKET_DATA_DB_USERNAME, and MARKET_DATA_DB_PASSWORD. Configure Kafka variables when testing event publication.

### 6. Start the frontend

    cd frontend
    npm install
    npm run dev -- --host 0.0.0.0

Frontend default address: http://localhost:5173

Configure VITE_API_URL to point to the Core backend. Ensure the Core CORS configuration allows the local frontend origin.

### 7. Run tests

Core backend:

    ./mvnw clean test

Market Data:

    cd market-data-service
    mvn verify

Docker must be available for Testcontainers integration tests. Market Data live provider smoke tests can be enabled with -Dmarketdata.live=true.

### 8. Build the frontend

    cd frontend
    npm install
    npm run build

## Deployment

The frontend is deployed to Cloudflare Workers, the Core API is hosted on Render, and Market Data is deployed on Google Cloud Run with its Neon database and Kafka-to-Core event flow verified. Smart Import is deployed privately on Google Cloud Run. The Core bridge, durable extraction drafts, and initial upload/history/preview UI are implemented on the feature branch; deployment configuration and the remaining normalization, reconciliation, confirmation, financial persistence, and metering workflow still need completion.

| Component | Platform | Status |
|---|---|---|
| Frontend | Cloudflare Workers | Deployed |
| LedgerFlow Core | Render | Deployed |
| Market Data microservice | Google Cloud Run | Deployed; Neon/Liquibase, provider import, and Kafka-to-Core flow verified |
| Market Data Import Center UI | Cloudflare Workers | Deployed; manual Tesouro Direto import verified |
| Smart Import extraction service | Google Cloud Run | Deployed privately; IAM and shared-token authentication configured |
| Market Data fallback | Render | Temporary staging service suspended; retained as fallback |
| PostgreSQL | Neon | Separate data ownership for Core and Market Data |
| Messaging | Shared Kafka cluster | Configured through service environment |
| Core CI | GitHub Actions | Java 25 backend tests, Node.js 24 frontend tests, and production build |
| Frontend CD | GitHub Actions | Deploys to Cloudflare Workers on `main` after Core and frontend CI pass |
| Market Data CI | GitHub Actions | Maven verification, PostgreSQL integration tests, live provider smoke tests, Docker image build |
| Market Data CD | GitHub Actions | Deploys the exact CI-tested commit to Cloud Run after successful Market Data CI; deployment and liveness check verified |
| Source code | GitHub | Repository and pull requests |

### Google Cloud foundation

The following Google Cloud infrastructure has been configured:

- **Project:** `ledgerflow-platform` (project number `881765401322`).
- **Region:** `southamerica-east1`.
- **Artifact Registry:** repository `ledgerflow`.
- **Workload Identity Federation:** pool `github-actions`, provider `github`; GitHub Actions uses OIDC rather than a long-lived service-account key.
- **Deployment service account:** `ledgerflow-github-deployer@ledgerflow-platform.iam.gserviceaccount.com`.
- **Market Data runtime service account:** `ledgerflow-market-data-runtime@ledgerflow-platform.iam.gserviceaccount.com`.
- **Smart Import runtime service account:** `ledgerflow-smart-import-runtim@ledgerflow-platform.iam.gserviceaccount.com`.
- **Smart Import Core invoker identity:** `ledgerflow-core-invoker@ledgerflow-platform.iam.gserviceaccount.com`, granted `roles/run.invoker` only on `ledgerflow-smart-import`.
- **Secret Manager:** Market Data and Smart Import runtime service accounts receive access only to their respective runtime secrets. Smart Import uses `GEMINI_API_KEY` and `SMART_IMPORT_SERVICE_TOKEN`.
- **GitHub Actions repository variables:** `GCP_DEPLOY_SERVICE_ACCOUNT`, `GCP_WORKLOAD_IDENTITY_PROVIDER`, `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT`, and `OTEL_EXPORTER_OTLP_METRICS_ENDPOINT`.

The Market Data deployment workflow on `main` triggers after its dedicated CI succeeds, uses GitHub OIDC / Workload Identity Federation, builds and pushes the tested image to Artifact Registry, and deploys the service to Cloud Run. Market Data runtime connectivity, migrations, provider import, and Kafka delivery to Core projections have been verified. The separate Smart Import deployment workflow is manually triggered, uses the same GitHub OIDC deployment identity, and deploys `ledgerflow-smart-import` with `--no-allow-unauthenticated`. Its runtime secrets are sourced from Secret Manager. Never commit secret values or service-account keys.

## CI/CD Pipelines

All workflows are defined in `.github/workflows/`. The pipelines separate Core/frontend delivery, Market Data deployment, and the independently deployed Smart Import extraction service.

### Core and frontend — `ci.yml`
1. **Backend CI:** checks out the commit, configures Java 25 (Temurin), and runs `mvn test` for the Core application.
2. **Frontend CI:** configures Node.js 24, runs `npm ci`, `npm test`, and `npm run build` in `frontend/`.
3. **Frontend CD:** only on pushes or manual runs against `main`, and only after both CI jobs pass, installs dependencies, builds the frontend, and deploys the Worker and static assets to Cloudflare Workers using GitHub Actions secrets. Pull requests and `dev` validate but do not deploy.

### Market Data — `market-data-ci.yml` and `market-data-cloud-run.yml`
1. **Market Data CI:** on relevant changes to `market-data-service/` and its deployment workflows, configures Java 25 and runs `mvn verify -Dmarketdata.live=true`. This includes PostgreSQL/Testcontainers integration tests, live public-provider smoke tests, and a Docker image build.
2. **Market Data CD:** a separate `workflow_run` workflow starts only when Market Data Service CI completes successfully on `main`. It checks out and verifies the exact SHA tested by CI, authenticates to GCP using GitHub OIDC / Workload Identity Federation, builds and pushes the image to Artifact Registry, deploys the Market Data service to Cloud Run, and polls `/actuator/health/liveness`. A failed or cancelled CI run does not deploy.
3. **Verified deployment and runtime:** Cloud Run deployment, Neon connectivity, Liquibase migrations, manual Tesouro Direto import (58/58 prices), and Market Data Kafka delivery to Core projections have been verified. The Market Data Service CI run [#52562420588](https://github.com/bracco42/ledgerflow/actions/runs/52562420588) and Cloud Run deployment run [#52563579115](https://github.com/bracco42/ledgerflow/actions/runs/52563579115) completed successfully.

### Smart Import — `smart-import-ci.yml` and `smart-import-cloud-run.yml`
1. **Smart Import CI:** Python 3.12 compilation and API tests, plus Docker image build, run for relevant pull requests and pushes to `main`.
2. **Smart Import CD:** manually triggered with `workflow_dispatch`; GitHub Actions authenticates to GCP using GitHub OIDC / Workload Identity Federation, builds and pushes the image to Artifact Registry, and deploys `ledgerflow-smart-import` to Cloud Run with unauthenticated access disabled. Runtime secrets are read from Secret Manager.
3. **Invocation security:** Cloud Run IAM grants `roles/run.invoker` to the dedicated `ledgerflow-core-invoker` service account on this service only. The Python endpoint additionally validates `X-Smart-Import-Token`. Core obtains short-lived Google ID tokens through Render managed OIDC / Workload Identity Federation and forwards the shared token server-side. No service-account key or browser-visible secret is required.

### Scheduled provider imports — `market-data-imports.yml`
- GitHub Actions runs the scheduled/manual import workflow using the configured `MARKET_DATA_BASE_URL` and `MARKET_DATA_IMPORT_TOKEN` secrets.
- Scheduled jobs call Tesouro Direto at 12:00 UTC on weekdays (09:00 BRT), CVM at 12:15 UTC Monday–Saturday (09:15 BRT), BCB SGS at 12:30 UTC on weekdays (09:30 BRT), and BLS CPI-U at 18:00 UTC on weekdays. These are GitHub Actions schedules, not an in-service Cloud Scheduler.
- The workflow also supports `workflow_dispatch` and uses `MARKET_DATA_BASE_URL` plus `MARKET_DATA_IMPORT_TOKEN`. A successful manual Tesouro Direto import through the Import Center is verified; recurring scheduled executions should be monitored separately.
- B3 COTAHIST remains an authorized manual TXT/ZIP upload; it is not downloaded automatically.

### Import Center configuration
The frontend calls the Core API only. The Core server-side proxy forwards authenticated import requests to Market Data and injects the import token server-side; the token is never exposed to browser code. The Core Render service uses these environment variables for the server-side proxy (never place the token in frontend variables):
- `MARKET_DATA_BASE_URL`: the Cloud Run URL of the deployed Market Data service (configure the current production URL in Render; do not use a staging endpoint).
- `MARKET_DATA_IMPORT_TOKEN`: the same token configured in Google Secret Manager for the Market Data runtime.

The Market Data API remains independently protected by its dedicated import token. The successful manual import through the Import Center confirms the current manual import path is operational. Never place the token in frontend variables, source code, or committed configuration.

## Engineering Principles

- Financial data consistency and integrity.
- Atomic database transactions.
- Concurrency control.
- Idempotent operations.
- Immutable financial history where appropriate.
- Auditable corrections.
- Authentication and authorization.
- User data isolation.
- Clear business-domain boundaries and independent data ownership.
- Reliable asynchronous processing.
- Automated integration and resilience testing.
- Observability for distributed systems.
- Defense in depth for sensitive financial data.
- Incremental architectural evolution.

## Contributing

LedgerFlow is an open-source project and welcomes contributions in financial domain modeling, investment accounting, market data integrations, backend development, frontend experience, automated testing, documentation, and observability.

Contributions should preserve financial consistency, user data isolation, and traceability.

## Author

**Bernard Diniz Bracco**

Software Engineer | Senior Systems Analyst

- [LinkedIn](https://www.linkedin.com/in/bernard-diniz-bracco/)
- [GitHub](https://github.com/bracco42)

---

*LedgerFlow is an ongoing open-source software engineering project focused on financial systems, individual investment portfolio management, and reliable backend architecture.*
