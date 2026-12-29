# LedgerFlow

**Open-Source Investment Portfolio Management Platform for Individual Investors**

LedgerFlow is an open-source financial technology project focused on helping individual investors organize investments, manage portfolio transactions, track positions and cash balances, monitor market prices, and understand portfolio performance.

Built with Java, Spring Boot, React, and PostgreSQL, LedgerFlow combines financial domain modeling with modern software engineering practices, emphasizing accounting accuracy, transaction integrity, data consistency, security, and reliable event-driven processing.

The product is focused on Brazilian individual investors (CPF), not institutional asset management or B2B workflows.

> **Disclaimer:** LedgerFlow is an educational and open-source project. It does not execute real financial transactions, custody assets, or provide investment advice. Do not use it with real financial data or credentials.

## Live Demo

- **Frontend:** https://ledgerflow.bracco42.workers.dev/
- **Backend API:** https://ledgerflow-x1x4.onrender.com/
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

**Market data and valuation**
- Instrument price history with source, currency, and effective timestamp.
- Event-driven mark-to-market valuation.
- Market value and unrealized P&L.
- Audited market-price correction and lifecycle management.
- Stale market-price events are ignored to prevent older snapshots from rolling valuations backwards.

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
- Transaction management with `@Transactional`.
- Pessimistic locking and consistent account-locking order.
- Transfer idempotency using request keys and payload fingerprints.
- Safe replay of previously completed transfer requests.
- Paginated transaction history.

**Frontend, testing, and delivery**
- Responsive React and TypeScript frontend.
- Financial dashboard, account management, transfers, and transaction history.
- JUnit and Testcontainers integration tests.
- GitHub Actions CI/CD: backend tests and frontend build run on pushes and pull requests; successful pushes to `main` deploy the frontend to Cloudflare Workers.
- Backend deployment on Render.
- Frontend deployment on Cloudflare Workers.
- PostgreSQL hosting with Neon.
- Cloudflare Workers observability enabled for Worker logs, invocation logs, traces, and runtime issues (edge layer only).

**Data protection note:** the demo masks CPF/CNPJ in API responses and avoids exposing document digits in duplicate-error messages, but normalized document digits are stored in PostgreSQL. Field-level encryption and key management are required before production use with real personal data.

### Observability and Reliability — Implemented

**OpenTelemetry instrumentation, Jaeger distributed tracing, Prometheus metrics, Grafana dashboards, and alerting are implemented.** LedgerFlow has application-level observability across the Spring Boot backend and Cloudflare edge, with local investigation and hosted telemetry in Grafana Cloud. The setup covers HTTP, JDBC, Kafka, Outbox processing, operational metrics, dashboards, and alert rules.

**Spring Boot backend instrumentation**
- OpenTelemetry tracing through Spring Boot Actuator, Micrometer Observation/Tracing, and OTLP.
- HTTP server request observations and duration histograms, including latency percentiles and HTTP 5xx metrics.
- JDBC query spans and metrics through Datasource Micrometer. Query operations are observed with SQL sanitization enabled; bind parameter values are not exported.
- Spring Kafka producer and listener observations, with trace-context propagation through Kafka headers.
- Outbox batch-publication tracing, pending-event gauge, and publication success/failure counters.
- Kafka delivery-retry, successful Dead Letter Topic recovery, and failed DLT-publication counters.
- Kafka client metrics, including maximum observed consumer fetch lag.
- Trace/span correlation IDs in application log output. Application logs are also forwarded to Grafana Cloud, where they can be queried alongside the platform's telemetry.

**Local observability stack**
- OpenTelemetry Collector receives OTLP traces and metrics.
- Jaeger provides local distributed-trace storage and investigation.
- Prometheus scrapes Collector metrics and its own remote-write health metrics.
- Grafana is provisioned with Prometheus and Jaeger data sources and a LedgerFlow operational dashboard.
- Prometheus alert rules cover HTTP error rate/latency, Outbox backlog/publication failures, Kafka retries/DLT failures, client-side fetch lag, Collector availability, and Grafana Cloud remote-write health.

**Hosted backend telemetry**
- The Render backend exports traces and metrics directly to Grafana Cloud through OTLP using a dedicated access-policy token with `traces:write` and `metrics:write` scopes.
- Application logs are forwarded to Grafana Cloud through the configured log-ingestion path, making logs available for centralized investigation alongside traces and metrics.
- Telemetry export is configured through Render environment variables and service integration settings; credentials are not stored in source control.
- Production trace sampling is configured at 100% for the current learning/validation phase. This increases telemetry volume and should be reviewed against Grafana Cloud usage and retention.
- Grafana Cloud stores and explores hosted traces through its Tempo-compatible tracing backend. Jaeger remains the local tracing backend; the two are not the same deployment.

**Edge observability — Cloudflare Workers**
- Worker logs and invocation logs, with persistence enabled.
- Worker traces, with persistence enabled.
- Runtime issue reporting.
- Query-string redaction for observability data.

**Operational boundaries**
- The local Jaeger stack is for development and investigation; its all-in-one storage is in memory.
- Prometheus alert rules currently surface alert states in Prometheus; notification delivery through Alertmanager is not configured.
- Kafka `records-lag-max` is a client-side fetch-lag signal, not a complete consumer-group lag measurement.
- Representative production traces have been verified end to end in Grafana Cloud. Continued monitoring is still needed as new application paths and integrations are added.

### Verified Kafka Event Flows

The following event flows have been verified end to end:

- `investment.transaction.created`
- `market.price.updated`

For these events, Outbox publication and corresponding consumer processing were confirmed.

Retry and Dead Letter Topic configuration are implemented. This does not mean every possible failure and recovery scenario has been tested in production.

### Planned — Next Development Phases

The next development cycle prioritizes the Market Data service and its cloud deployment before introducing AI-assisted portfolio analysis.

1. **Market Data and Import Center:** complete the independent provider-ingestion service; establish a generic file-import pipeline beginning with authorized ZIP/COTAHIST files; prepare institution-specific adapters for bank, brokerage, and fund-administrator statements; add provider scheduling, retries, reconciliation, and incremental synchronization.
2. **GCP foundation:** use Google Cloud as the initial cloud platform for the Market Data service. Configure project, billing budgets and alerts, IAM/service accounts, Artifact Registry, Cloud Run, and Cloud Scheduler. Keep PostgreSQL on Neon initially; do not migrate the Core or provision GKE/Cloud SQL prematurely.
3. **Microservices evolution:** extract bounded contexts incrementally, beginning with Market Data. Preserve independent data ownership, versioned contracts, Outbox/Inbox reliability, and distributed observability.
4. **Portfolio analytics:** build deterministic financial calculations for returns, benchmarks, volatility, drawdown, concentration, exposures, and historical performance.
5. **Spring AI portfolio intelligence:** add natural-language portfolio questions, explanations, insights, and assisted reporting. Java domain services remain authoritative for financial calculations; AI interprets traceable, authorized results.
6. **Advanced financial features:** fixed-income yield curves, accrued interest, mark-to-curve valuation, FX conversion, additional asset classes, and Swaps.

OpenAPI / Swagger documentation, load/performance testing, infrastructure as code, and operational cost governance remain cross-cutting engineering improvements.

## Architecture

### Current Architecture — Modular Monolith

LedgerFlow currently follows a modular monolithic architecture. Business domains are organized within one backend application and share a PostgreSQL database.

```text
                 React + TypeScript
                         |
                     HTTPS / REST
                         |
                  Spring Boot API
                      Java 25
                         |
              Spring Security / OAuth2
                         |
                 Application Services
                         |
       +-----------------+------------------+
       |                 |                  |
    Accounts         Investments         Portfolios
                         |                  |
                    Transactions         Positions
                         |                  |
                    FIFO Accounting     Valuation
                         |                  |
       +-----------------+------------------+
                         |
                    PostgreSQL
                         |
                 Transactional Outbox
                         |
                    Apache Kafka
                         |
                Domain Event Consumers
                         |
                 Inbox / Projections
```

The modular monolith keeps domain boundaries clear while preserving transactional consistency and avoiding premature distributed-system complexity. The diagram is a logical view of modules inside one deployable backend, not a set of independently deployed services.

### Event-Driven Processing

The application uses the Transactional Outbox pattern to reliably publish domain events.

```text
          Financial Operation
                  |
                  v
          Spring Boot Service
                  |
                  v
          PostgreSQL Transaction
                  |
          +-------+--------+
          |                |
     Business Data      Outbox Event
          |                |
          +-------+--------+
                  |
                Commit
                  |
                  v
           Outbox Publisher
                  |
                  v
             Apache Kafka
                  |
                  v
          Domain Event Consumer
                  |
                  v
           Inbox Deduplication
                  |
                  v
        Portfolio Projection Update
```

Key characteristics:

- Business changes and Outbox events are persisted atomically.
- Kafka publication waits for broker acknowledgment.
- Consumers use event IDs for deduplication.
- Inbox claims and projection updates are transactionally coordinated.
- Retry handling and Dead Letter Topic configuration isolate repeated processing failures.
- Investment transaction events use portfolio identifiers as message keys to preserve per-portfolio ordering.

### Future Architecture — Microservices Evolution

Microservices are a long-term architectural direction, not the current deployment model.

The project will first strengthen its modular monolith and extract services only when there is a clear technical or operational justification.

**Market Data Integration Service is the first planned extraction.** Its responsibility is limited to external-provider integration and ingestion, including:

- Integrations with CVM, B3 (subject to licensing and data availability), Tesouro Direto, ANBIMA, Banco Central do Brasil, and authorized economic-indicator providers.
- Manual and scheduled imports, with a shared execution workflow.
- Retrieval of external fund and instrument reference data; the service supplies normalized data to the Core but does not create canonical instruments there.
- Basic input normalization and integrity validation.
- Import execution tracking, including status, timestamps, counts, errors, retries, and recovery.
- Independent, incremental, versioned synchronization so one provider's failure does not block successful data from other providers.
- APIs and incremental batches for delivering imported data to the Core; bulk price data is not published as one Kafka event per price.

The Core retains ownership of canonical `InvestmentInstrument` records and identifiers, official prices and price history (`instrument_prices`), economic-indicator observations, instrument matching, price validation and persistence through `InstrumentPriceService`, and portfolio valuation through the current `PortfolioValuationService`. Valuation does not depend on real-time calls to the integration service.

**Portfolio Analytics / Valuation Service is a later, separate candidate for extraction.** It may own derived analytical workloads such as historical position and quantity snapshots, daily/monthly/annual/ITD returns, performance by portfolio and instrument, and historical recalculation. Its projections must be rebuildable from authoritative Core records and controlled incremental feeds. It will not own canonical instruments, original transactions, Cash Ledger entries, or official prices.

Other potential future services include:

- **Notification Service:** email and other user notifications.

Before extracting a service, the project must establish clear domain ownership, versioned event contracts, independent data ownership, service-level Outbox/Inbox patterns, idempotency, contract testing, failure recovery, and distributed observability.

**Architectural principle:** evolve from a modular monolith into independently deployable services incrementally. Do not introduce distributed-system complexity before it solves a real problem.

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

### Infrastructure and Deployment
- Docker
- Docker Compose
- Render — current Core backend hosting
- Google Cloud Run — planned Market Data service hosting
- Google Artifact Registry — planned container image registry
- Google Cloud Scheduler — planned scheduled import triggers
- Cloudflare Workers — frontend hosting
- Neon — PostgreSQL hosting (initially retained for Market Data)
- GitHub Actions — CI/CD
- GitHub — source control

### Observability
- OpenTelemetry — distributed tracing and OTLP export.
- Micrometer Observation/Tracing and Spring Boot Actuator.
- Datasource Micrometer — JDBC query instrumentation.
- OpenTelemetry Collector — local OTLP receiver and telemetry pipeline.
- Jaeger — local distributed tracing.
- Prometheus — metrics scraping, recording, and alert rules.
- Grafana — dashboards and exploration; Grafana Cloud for hosted traces and metrics.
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
| POST | `/api/securities-lending` | Create a LEND or BORROW contract |
| GET | `/api/securities-lending?portfolioId={portfolioId}` | List contracts for a portfolio |
| POST | `/api/securities-lending/{id}/close` | Close an open contract with a required audit reason |

Securities lending currently supports EQUITY and ETF instruments. The settlement account currency must match the instrument currency. Lending quantity is checked against open investment lots less quantities already committed to open LEND contracts. Actual fees, taxes, and cash movements remain separate Cash Ledger entries; the module does not accrue estimated income automatically.

#### Cash Ledger API

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/portfolios/{portfolioId}/cash-ledger-entries` | Append a cash entry |
| GET | `/api/portfolios/{portfolioId}/cash-ledger-entries` | Retrieve cash ledger |
| POST | `/api/portfolios/{portfolioId}/cash-ledger-entries/{entryId}/reversals` | Reverse a manual entry |
| GET | `/api/portfolios/{portfolioId}/cash-history?currency=BRL` | Retrieve daily cash history |

Every manual entry requires a reason and records the authenticated actor. Investment settlements must be corrected through the investment transaction workflow.

### 6. Market Data and Portfolio Valuation

Reference-index observations entered manually are personal to the submitting user.
Imported observations are shared and are read-only through the manual editing API.
The Core records the origin independently of the source label, so a manually entered
value can cite a provider without becoming an imported observation. The planned
Market Data Integration Service can deliver imported observations to the Core.

Observations created before personal ownership was recorded are retained as
unassigned legacy data. They are excluded from the normal user view until their
origin and ownership can be reconciled explicitly.

The current application supports:
- Instrument price history.
- Price source and currency tracking.
- Effective price timestamps.
- Price lifecycle management.
- Audited price corrections.
- Event-driven mark-to-market valuation.
- Market value and unrealized P&L.
- Stale event protection.

The planned Market Data Integration Service will retrieve and normalize external data from CVM, B3 (subject to licensing and data availability), Tesouro Direto, ANBIMA, Banco Central do Brasil, and authorized providers of economic indicators such as CDI, IPCA, and CPI.

The service will track each provider's import execution independently and deliver completed or partially completed datasets to the Core through APIs and incremental, versioned batches. A failed provider must not block data successfully imported from other sources. Manual and scheduled synchronization will use the same workflow, with retries, idempotency, deduplication, and support for historical corrections.

The Core remains the canonical owner of instruments, official instrument prices and history, economic-indicator observations, instrument matching, and valuation. Asset prices and economic-indicator observations remain separate concepts in the Core data model. Official market prices are shared reference data; portfolio valuations are calculated from each investor's positions and quantities.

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
| Market Data | Instrument price history |
| Valuation | Portfolio mark-to-market calculations |

### Account and Transfer API

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/accounts` | Create an account |
| GET | `/api/accounts` | Retrieve authenticated user's accounts |
| POST | `/api/transfers` | Transfer funds between accounts |
| GET | `/api/transfers` | Retrieve paginated transfer history |

Transfers use database transactions, pessimistic locking, stable account-locking order, idempotency keys, payload fingerprints, and safe replay of completed requests.

## Roadmap

### Phase 1 — Core Financial Transaction Processing
- [x] Account management and retrieval.
- [x] Atomic internal account transfers and transactional debit/credit.
- [x] Concurrency control, stable account-locking order, and insufficient-funds validation.
- [x] Transfer idempotency, safe replay, and paginated transaction history.
- [x] Integration testing and initial frontend/backend deployment.

### Phase 2 — Authentication and Security
- [x] Spring Security integration.
- [x] Email/password authentication, email verification, and password recovery.
- [x] Google OAuth 2.0 / OpenID Connect.
- [x] Session-based authentication and CSRF protection.
- [x] User ownership and authorization controls.

### Phase 3 — Investment Management
- [x] Investor registry and investment instrument catalog.
- [x] Portfolio management and owner-scoped investment transactions.
- [x] BUY/SELL operations, position projections, and FIFO lot accounting.
- [x] Realized P&L, cost basis, and short-selling support.
- [x] Audited investment transaction corrections and deterministic projection rebuilds.
- [x] Securities lending contracts for stocks and ETFs (LEND/BORROW), with settlement accounts and auditable closure.

### Phase 4 — Cash Management and Accounting
- [x] Append-only Cash Ledger and investment settlements.
- [x] Link BUY/SELL cash settlements to the selected owner settlement account.
- [x] Validate ownership and currency for linked cash accounts.
- [x] Contributions, withdrawals, dividends, interest, amortization, fees, and taxes.
- [x] Compensating reversal entries and daily per-currency cash history.
- [x] Fixed-income contract metadata, yield conventions, configurable coupon schedules, and index registration settings.
- [ ] Separate projected fixed-income cash flows from confirmed Cash Ledger entries; post actual movements only when confirmed.

### Phase 5 — Event-Driven Architecture
- [x] Transactional Outbox and Apache Kafka producer/consumer integration.
- [x] Versioned domain event envelope.
- [x] Consumer Inbox, event-ID deduplication, and payload-collision detection.
- [x] Retry policies and Dead Letter Topic configuration.
- [x] Selected investment transaction and market-price event flows verified end to end.
- [x] Failure-injection and recovery testing.

### Phase 6 — Observability and Reliability
- [x] OpenTelemetry instrumentation and distributed tracing.
- [x] Jaeger local tracing, Prometheus metrics, Grafana dashboards, and alert rules.
- [x] HTTP, JDBC, Kafka, Outbox, and operational metrics instrumentation.
- [x] Centralized application log forwarding and hosted telemetry in Grafana Cloud.
- [x] Cloudflare Workers logs, invocation logs, traces, and runtime issue reporting.
- [x] Representative production traces verified end to end in Grafana Cloud.
- [ ] Configure Alertmanager notification routing and delivery channels.
- [ ] Establish long-term sampling, retention, and telemetry-cost policies.

### Phase 7 — Market Data, Import Center, and GCP
- [ ] Complete the independent Market Data Integration Service and provider registry.
- [ ] Configure the GCP project, billing account, budgets, and billing alerts.
- [ ] Configure least-privilege IAM and dedicated service accounts.
- [ ] Configure Artifact Registry for versioned container images.
- [ ] Deploy the Java/Spring Market Data service to Cloud Run with scale-to-zero, request limits, and bounded instance concurrency.
- [ ] Configure Cloud Scheduler to invoke authenticated import endpoints.
- [ ] Keep PostgreSQL on Neon initially; evaluate managed database migration only with a cost and operational justification.
- [ ] Implement a generic Import Center with upload, file identification, parsing, validation, preview, persistence, and execution history.
- [ ] Support ZIP as the initial archive format and authorized B3 COTAHIST ZIP/TXT imports.
- [ ] Build extensible institution-specific adapters for banks, brokerages, and fund administrators.
- [ ] Enforce idempotency, deduplication, auditability, and all-or-nothing persistence for inconsistent imports.
- [ ] Implement CVM, Tesouro Direto, and Banco Central integrations.
- [ ] Implement CDI and IPCA ingestion; add CPI when a reliable provider and methodology are defined.
- [ ] Add country/market calendars and index-specific publication conventions.
- [ ] Implement external instrument identifier mapping, source prioritization, price validation, and historical corrections.
- [ ] Support manual and scheduled imports with monitoring, retries, recovery, and incremental/versioned synchronization.
- [ ] Define API and batch contracts for delivering normalized data to the Core.
- [ ] Evaluate ANBIMA integration when authorized access and a concrete requirement exist.

B3 COTAHIST ingestion is based on files obtained through authorized means. Automated collection that conflicts with B3 access terms is out of scope.

### Phase 8 — Microservices Evolution
- [ ] Define bounded contexts and service boundaries.
- [ ] Extract Market Data as an independently deployable service for external-provider ingestion.
- [ ] Establish independent data ownership and versioned API/event contracts.
- [ ] Implement service-level Outbox/Inbox patterns and idempotent processing.
- [ ] Use Kafka for asynchronous communication where it provides clear value.
- [ ] Establish independent CI/CD pipelines and deployment configuration.
- [ ] Add contract, integration, resilience, and failure-recovery testing.
- [ ] Extend distributed observability across service boundaries.
- [ ] Evaluate Portfolio Analytics / Valuation Service extraction for historical snapshots, returns, and analytical workloads.
- [ ] Evaluate Notification Service extraction.
- [ ] Document eventual consistency and recovery strategies.

### Phase 9 — Portfolio Experience, Analytics, and Spring AI
- [ ] Complete portfolio dashboard and asset-allocation visualization.
- [ ] Implement daily, monthly, annual, and ITD returns.
- [ ] Implement performance by portfolio and instrument.
- [ ] Add historical comparisons, dividend/income reporting, and exports.
- [ ] Build deterministic analytics for benchmarks, volatility, drawdown, concentration, exposure, and scenarios.
- [ ] Integrate Spring AI for contextual portfolio analysis and natural-language queries.
- [ ] Generate explanations of portfolio performance and risk using trusted domain outputs.
- [ ] Add assisted reports and period/instrument comparisons.
- [ ] Ensure AI responses reference traceable, authorized data sources.
- [ ] Implement AI governance: privacy, access control, auditability, model/provider configuration, and cost limits.
- [ ] Keep all authoritative financial calculations and validations in deterministic Java domain services; AI explains and assists rather than inventing figures.

### Phase 10 — Advanced Financial Features and Engineering
- [ ] Fixed-income yield curves and accrued interest.
- [ ] Mark-to-curve valuation.
- [ ] FX conversion and international financial calendars/conventions.
- [ ] Additional asset classes and advanced analytical scenarios.
- [ ] Swaps module: contracts, legs, reference indexes, reset schedules, cash flows, valuation, and risk reporting.
- [ ] Advanced historical and comparative reporting.
- [ ] OpenAPI / Swagger documentation.
- [ ] Load, stress, and performance testing.
- [ ] Infrastructure as code with Terraform, including GCP resources.
- [ ] Operational cost, security, backup, and disaster-recovery reviews.

## Running Locally

### Prerequisites
- Java 25.
- Docker and Docker Compose.
- Node.js and npm.

### 1. Clone the repository

```bash
git clone https://github.com/bracco42/ledgerflow.git
cd ledgerflow
```

### 2. Configure environment variables

Configure the database connection:

```bash
export DB_URL="jdbc:postgresql://localhost:5432/ledgerflow"
export DB_USERNAME="ledgerflow"
export DB_PASSWORD="your_local_password"
```

Configure Google OAuth, email provider credentials, and frontend URL according to the application's environment configuration.

Never commit credentials, API keys, or `.env` files.

### 3. Start PostgreSQL

```bash
docker compose up -d postgres
```

### 4. Start the backend

From the repository root:

```bash
./mvnw spring-boot:run
```

Backend default address: `http://localhost:8080`

### 5. Start the frontend

```bash
cd frontend
npm install
npm run dev -- --host 0.0.0.0
```

Frontend default address: `http://localhost:5173`

Configure `VITE_API_URL` to point to the backend. Ensure the backend CORS configuration allows the local frontend origin.

### 6. Run backend tests

```bash
./mvnw clean test
```

Docker must be available for Testcontainers integration tests.

### 7. Build the frontend

```bash
cd frontend
npm run build
```

## Deployment

The GitHub Actions workflow runs backend tests and the frontend production build for pushes and pull requests. For pushes to `main`, the frontend deployment job runs only after both checks pass. The Core backend is hosted separately on Render. The Market Data service is planned for Google Cloud Run; GCP resources are not yet provisioned.

| Component | Platform |
|---|---|
| Frontend | Cloudflare Workers |
| Core Backend | Render |
| Market Data Service | Google Cloud Run (planned; not yet deployed) |
| Database | Neon PostgreSQL |
| CI/CD | GitHub Actions |
| Source Code | GitHub |

## Engineering Principles

- Financial data consistency and integrity.
- Atomic database transactions.
- Concurrency control.
- Idempotent operations.
- Immutable financial history where appropriate.
- Auditable corrections.
- Authentication and authorization.
- User data isolation.
- Clear business-domain boundaries.
- Reliable asynchronous processing.
- Automated integration testing.
- Observability for distributed systems.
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
