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

1. **Market Data Integration Service:** the independent Spring Boot module, PostgreSQL/Liquibase foundation, initial provider/instrument/price/import persistence model, and transactional Outbox/Kafka publishing scaffold are present in `main`. Provider adapters, authenticated import APIs, complete import workflows, and end-to-end Core projections remain in progress on PR #79 and are not part of the current `main` deployment.
2. **Microservices evolution:** continue the incremental extraction of bounded contexts. Market Data has an initial independent service foundation; production-ready provider ingestion, independent operational ownership, and verified Core integration remain outstanding.
3. **Portfolio Analytics / Valuation Service:** eventually isolate historical position snapshots, daily/monthly/annual/ITD returns, performance calculations, and analytical workloads from the Core transactional database.
4. **Portfolio experience:** richer dashboards, performance analytics, and reporting.
5. **Advanced financial features:** fixed-income yield curves, accrued interest, mark-to-curve valuation, FX conversion, and Swaps.

OpenAPI / Swagger documentation and load/performance testing remain cross-cutting engineering improvements.

## Architecture

### Current Architecture — Core Modular Monolith + Market Data Service Foundation

LedgerFlow Core remains a modular monolith: its business domains are organized within one backend application and share the Core PostgreSQL database. The repository also contains an independently buildable Market Data Spring Boot service foundation under `market-data-service/`, with its own datasource, Liquibase schema, initial provider/price/import persistence model, and transactional Outbox/Kafka publishing scaffold. The provider adapters and complete ingestion workflows are not yet part of `main`; see PR #79 for the in-progress implementation.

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

**Market Data Integration Service is the first service extraction in progress.** An initial independent Spring Boot service foundation is present in `main`; provider adapters and production ingestion workflows remain under development. Its intended responsibility is limited to external-provider integration and ingestion, including:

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
- Render — backend hosting
- Cloudflare Workers — frontend hosting
- Neon — PostgreSQL hosting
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
- [x] Transactional Outbox.
- [x] Kafka producer and consumer.
- [x] Versioned domain event envelope.
- [x] Consumer Inbox and event-ID deduplication.
- [x] Retry policies.
- [x] Dead Letter Topic configuration.
- [x] Selected end-to-end event flow verification.
- [x] Expanded failure-injection and recovery testing.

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
- [x] Grafana Cloud hosted trace and metrics export configuration for the Render backend.
- [x] Production trace sampling configured at 100% for the current validation phase.
- [x] Verify representative production traces end to end in Grafana Cloud and validate span coverage.
- [ ] Configure Alertmanager notification routing and delivery channels.
- [ ] Establish long-term sampling, retention, and telemetry-cost policies.

### Phase 7 — Market Data Integrations
- [x] Create the independent Market Data Spring Boot service foundation, initial provider/instrument/price/import persistence model, Liquibase schema, and transactional Outbox/Kafka publishing scaffold.
- [ ] Implement production provider adapters, authenticated import APIs, execution tracking, and end-to-end Core projection flows.
- [ ] CVM integration.
- [ ] B3 integration, subject to licensing and data availability.
- [ ] Banco Central do Brasil integration.
- [ ] Tesouro Direto integration.
- [ ] ANBIMA integration, including authorized access to reference data, fixed-income instruments, rates, and market datasets.
- [ ] Reference-index catalog and maintenance (e.g. CDI, IPCA, and future CPI support), including daily/monthly periodicity and index-specific publication conventions.
- [ ] Automated, monitored imports of CDI and IPCA from authoritative/authorized providers, with CPI added when a reliable provider and methodology are defined.
- [ ] Country and market business calendars for Brazil, the United States, and other supported portfolio countries; holiday ingestion, business-day calculations, and date-adjustment conventions.
- [ ] External instrument identifier mapping.
- [ ] Source prioritization and price validation.
- [ ] Historical market data imports.
- [ ] Scheduled and manual imports.
- [ ] Import execution monitoring, retries, recovery, and error tracking.
- [ ] Incremental and versioned synchronization, including historical corrections.
- [ ] Core-side fund onboarding/upsert workflow using normalized CVM reference data.
- [ ] API and batch contracts between Market Data Integration and the Core.

### Phase 8 — Microservices Evolution
- [x] Establish the initial independently buildable Market Data service module and separate database boundary.
- [x] Define the initial Market Data-to-Core ownership boundary and Outbox event envelope scaffold.
- [ ] Complete production provider ingestion and validate versioned cross-service event contracts end to end.
- [ ] Complete the Market Data Integration Service extraction for external-provider ingestion only.
- [ ] Establish independent data ownership.
- [ ] Implement service-level Outbox and Inbox patterns.
- [ ] Establish asynchronous communication through Kafka.
- [ ] Design and later evaluate Portfolio Analytics / Valuation Service extraction for historical snapshots, returns, performance, and analytical workloads.
- [ ] Evaluate Notification Service extraction.
- [ ] Implement cross-service observability.
- [ ] Establish independent CI/CD pipelines.
- [ ] Add contract, integration, and resilience testing.
- [ ] Document eventual consistency and failure-recovery strategies.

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
- [ ] Swaps module: model swap contracts and lifecycle (e.g. interest-rate and FX swaps), legs, reference indexes, reset schedules, cash-flow generation, valuation, and risk reporting. This is a future scope item; no swaps functionality is implemented yet.
- [ ] Historical and comparative reporting.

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

The GitHub Actions workflow runs backend tests and the frontend production build for pushes and pull requests. For pushes to `main`, the frontend deployment job runs only after both checks pass. LedgerFlow Core remains hosted on Render. The independent Market Data service foundation is targeted for a separate staging deployment on Google Cloud Run; this staging deployment does not replace Core or make the provider integrations in PR #79 part of `main`.

| Component | Platform |
|---|---|
| Frontend | Cloudflare Workers |
| LedgerFlow Core API | Render |
| Core and Market Data PostgreSQL | Neon PostgreSQL (separate databases) |
| Market Data staging | Google Cloud Run (project `ledgerflow-platform`, region `southamerica-east1`) |
| Container images | Google Artifact Registry (`ledgerflow` repository) |
| CI/CD | GitHub Actions |
| Source Code | GitHub |

### Google Cloud staging infrastructure

The following Google Cloud identity and deployment foundation has been configured for the Market Data staging deployment:

- **Project:** `ledgerflow-platform` (project number `881765401322`).
- **Region:** `southamerica-east1`.
- **Cloud Run staging service:** `ledgerflow-market-data-staging`.
- **Artifact Registry:** repository `ledgerflow` in `southamerica-east1`.
- **Workload Identity Federation:** pool `github-actions`, provider `github`; GitHub Actions authenticates using OIDC, without a long-lived service-account key.
- **Deployment service account:** `ledgerflow-github-deployer@ledgerflow-platform.iam.gserviceaccount.com`.
- **Runtime service account:** `ledgerflow-market-data-runtime@ledgerflow-platform.iam.gserviceaccount.com`.
- **Secret Manager:** runtime access is granted to the eight application secrets listed below. Secret values are not stored in GitHub variables or source control.

GitHub repository Actions variables used by the deployment workflow:

- `GCP_DEPLOY_SERVICE_ACCOUNT`
- `GCP_WORKLOAD_IDENTITY_PROVIDER`
- `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT`
- `OTEL_EXPORTER_OTLP_METRICS_ENDPOINT`

Secret Manager secret names referenced by the Cloud Run service:

- `market-data-db-url`
- `market-data-db-password`
- `market-data-import-token`
- `kafka-bootstrap-servers`
- `kafka-security-protocol`
- `kafka-sasl-mechanism`
- `kafka-sasl-jaas-config`
- `grafana-cloud-otlp-authorization`

The deployment workflow is manually triggered from GitHub Actions and targets the staging service only. It builds `market-data-service/Dockerfile`, pushes an immutable commit-tagged image to Artifact Registry, deploys Cloud Run, and checks the Actuator liveness endpoint. The current `main` service is a foundation build; provider-specific import endpoints and ingestion adapters are not claimed as deployed. Never commit secret values, service-account keys, database passwords, Kafka credentials, or Grafana authorization tokens.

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
