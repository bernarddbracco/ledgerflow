# LedgerFlow

**A financial transaction processing platform built with Java, Spring Boot, React, and PostgreSQL.**

LedgerFlow is a personal software engineering project focused on financial systems, secure account management, transaction processing, data consistency, concurrency control, and reliable backend architecture.

The project demonstrates engineering practices relevant to fintech and banking environments, with an emphasis on transactional integrity, authentication, authorization, idempotency, automated testing, and incremental architectural evolution.

> **Disclaimer:** LedgerFlow is an educational project. It does not process real payments or manage real financial assets. Do not use it with real financial data or credentials.

## Live Demo

- **Frontend:** https://ledgerflow.bracco42.workers.dev/
- **Backend API:** https://ledgerflow-x1x4.onrender.com/
- **Repository:** https://github.com/bracco42/ledgerflow

## Project Status

### Implemented

- Java 25 and Spring Boot 4 REST API.
- PostgreSQL integration with Spring Data JPA and Hibernate.
- Account creation and retrieval.
- Owner-scoped portfolio management API (create, list, read, update and archive).
- Portfolio base-currency validation using ISO 4217 currency codes.
- Portfolios can be linked to an active investor owned by the authenticated user.
- Investment instrument catalog with asset-class, currency, issuer, ISIN and maturity metadata.
- Instrument search and lifecycle management (activate/deactivate).
- Owner-scoped investment transaction history with BUY/SELL operations, 8-decimal precision, fees and trade/settlement dates.
- Idempotent investment transaction creation with portfolio-level locking, short-selling support, and exact-quantity confirmation when a sale opens or increases a short position.
- Transactional Outbox events for investment transaction creation.
- Kafka consumer inbox with event-ID deduplication and Dead Letter Topic retries.
- Event-driven portfolio position projection with FIFO lot-based realized P&L and consolidated cost basis.
- Investment lot accounting with versioned FIFO lot allocations, short-opening lots, short coverage, per-sale strategy snapshots and immutable allocation history.
- Audited corrections of confirmed investment transactions with expected-revision concurrency checks, mandatory reason, actor ID, before/after values, dedicated outbox event, and deterministic downstream projection rebuild.
- Cash ledger with investment settlements, contributions, withdrawals, dividends, interest, amortization, fees, taxes and signed adjustments.
- Append-only cash ledger with compensating reversal entries and daily per-currency closing-balance snapshots.
- Legacy open positions are adopted as opening lots without reconstructing unknown historical trades or contract terms. Transaction corrections are limited to dates on or after the lot-accounting baseline until full pre-baseline lot history can be reconstructed safely.
- Daily cash history is calculated independently per currency; no FX conversion is implied. Opening cash that predates the ledger must be entered as an opening contribution or signed adjustment.
- Instrument price history with source, currency and effective timestamp.
- Event-driven mark-to-market valuation with market value and unrealized P&L.
- Portfolio position API with owner-scoped access.
- Investor/client registry for individuals and institutions, including CPF/CNPJ check-digit validation.
- Owner-scoped investor records with duplicate identity protection and portfolio association.
- CPF/CNPJ values are masked in API responses and omitted from duplicate-error messages. The demo still stores normalized document digits in PostgreSQL; field-level encryption and key management are required before production use.
- Email and password authentication.
- Email verification and password recovery flows.
- Google OAuth 2.0 / OpenID Connect login.
- Session-based authentication and CSRF protection.
- Authenticated API endpoints and user ownership controls.
- Atomic internal account transfers.
- Transaction management with `@Transactional`.
- Pessimistic locking and consistent account-locking order.
- Transfer idempotency using request keys and payload fingerprints.
- Safe replay of previously completed transfer requests.
- Paginated transaction history.
- Financial dashboard with account and transfer metrics.
- Responsive React and TypeScript frontend.
- Integration tests with JUnit and Testcontainers.
- CI/CD automation with GitHub Actions.
- Backend deployment on Render.
- Frontend deployment on Cloudflare Workers.
- PostgreSQL hosting with Neon.

### Portfolio cash ledger API

- `POST /api/portfolios/{portfolioId}/cash-ledger-entries` — append a contribution, withdrawal, dividend, interest, amortization, fee, tax or signed adjustment. Every entry requires a reason and records the authenticated actor.
- `GET /api/portfolios/{portfolioId}/cash-ledger-entries` — read the append-only cash ledger, including investment settlements and compensating reversals.
- `POST /api/portfolios/{portfolioId}/cash-ledger-entries/{entryId}/reversals` — reverse a manual cash entry without changing the original record. Investment settlements must be corrected through the investment transaction workflow.
- `GET /api/portfolios/{portfolioId}/cash-history?currency=BRL` — rebuild and return daily opening balance, inflows, outflows and closing balance for the requested currency.

Cash snapshots are derived and rebuildable. The ledger is the source of truth; the database rejects updates and deletes. The first recorded balance starts at zero, so an existing opening balance must be represented explicitly.

### Implemented (event-driven foundation)

- Apache Kafka producer configuration with idempotent producer settings.
- PostgreSQL Transactional Outbox persisted atomically with completed transfers.
- Scheduled outbox publisher with row-level batch locking using SKIP LOCKED.
- Retry scheduling with bounded exponential backoff and retained failure details.
- Versioned event envelope with event ID, event type, schema version and aggregate metadata.
- Domain event topic: ledgerflow.domain-events and a matching dead-letter topic.
- Kafka consumer with manual offset acknowledgement and bounded retry handling.
- PostgreSQL inbox deduplication using the event ID as a unique key, including payload-collision detection.
- Investment transaction and market price events update portfolio projections in the same database transaction as the inbox claim.
- Stale market-price events are ignored so older snapshots cannot roll valuations backwards.
- Retry handling with a dedicated Dead Letter Topic after repeated failures.
- Integration coverage for atomic outbox persistence, duplicate deliveries, projection rollback and position calculations.

### Planned

- Fixed-income yield curves, accrued interest and mark-to-curve valuation.
- FX conversion for portfolios with multiple instrument currencies.
- Operational monitoring for consumer lag, retry volume and dead-letter events.
- OpenTelemetry instrumentation.
- Distributed tracing and metrics.
- Jaeger, Prometheus, and Grafana.
- OpenAPI / Swagger documentation.
- Load and performance testing.

## Architecture

### Current Architecture

LedgerFlow currently follows a modular monolithic architecture.

```text
                 React + TypeScript
                   Vite / Frontend
                         |
                         | HTTPS / REST
                         |
                         v
                  Spring Boot API
                      Java 25
                         |
              Spring Security / OAuth2
                         |
                         v
                 Application Services
                         |
                  Spring Data JPA
                     Hibernate
                         |
                         v
                     PostgreSQL
                        Neon
```

The backend is responsible for authentication, authorization, account management, transfer processing, and transaction history. The frontend consumes the REST API and presents financial information to authenticated users.

### Transfer Processing Flow

```text
          Authenticated user
                  |
                  v
          Transfer REST API
                  |
                  v
           Transfer Service
                  |
           Validate request
                  |
                  v
       Validate idempotency key
                  |
                  v
       Lock accounts in stable
             UUID order
                  |
                  v
        Check available balance
                  |
                  v
         Debit source account
                  |
                  v
       Credit destination account
                  |
                  v
         Persist transfer record
                  |
                  v
       Commit database transaction
```

The transfer operation runs inside a database transaction. Both account balance updates and transfer persistence share the same transaction, ensuring atomicity.

Pessimistic locking and a consistent account-locking order help protect against concurrent updates and reduce deadlock risk.

Idempotency keys prevent duplicate processing when clients retry requests after network failures or uncertain responses.

The transfer flow also persists an outbox event in the same PostgreSQL transaction. A separate publisher sends the event to Kafka with the transfer ID as the message key. Investment transaction events use the portfolio ID as the message key to preserve per-portfolio ordering for position projections.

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
- Maven

### Event-driven processing

- Apache Kafka and Spring Kafka
- PostgreSQL Transactional Outbox and consumer inbox
- Idempotent consumers and Dead Letter Topic retries
- Portfolio position projection

### Frontend

- React
- TypeScript
- Vite
- Tailwind CSS
- Lucide React

### Database

- PostgreSQL
- Neon

### Authentication and Security

- Email and password authentication
- Google OAuth 2.0 / OpenID Connect
- Session-based authentication
- CSRF protection
- User ownership and authorization
- Email verification
- Password recovery
- Transfer idempotency

### Testing

- JUnit
- Spring Boot Test
- Testcontainers
- PostgreSQL container for integration testing

### Infrastructure and Deployment

- Docker
- Docker Compose
- Render — backend hosting
- Cloudflare Workers — frontend hosting
- Neon — PostgreSQL hosting
- GitHub Actions — CI/CD
- GitHub — source code and version control

### Planned Technologies

- OpenTelemetry
- OpenTelemetry Collector
- Jaeger
- Prometheus
- Grafana

## Implemented Features

### 1. Authentication and Security

LedgerFlow provides authentication for registered users through:

- Email and password.
- Email verification.
- Password recovery.
- Google OAuth 2.0 / OpenID Connect.

The backend uses Spring Security with session-based authentication and CSRF protection.

Protected API endpoints require an authenticated user. Account and transfer operations are associated with the authenticated user's ownership context.

### 2. Account Management

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/accounts` | Create an account |
| GET | `/api/accounts` | Retrieve the authenticated user's accounts |

Account creation supports an initial balance for demonstration and account initialization purposes.

Example request:

```json
{
  "accountNumber": "ACC001",
  "accountHolder": "John Doe",
  "initialBalance": 1000.00
}
```

Implemented features:

- Unique account numbers.
- UUID identifiers.
- Initial balance validation.
- Request validation.
- User ownership.
- Centralized exception handling.

### 3. Internal Account Transfers

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/transfers` | Transfer funds between accounts |

Example request:

```json
{
  "sourceAccountId": "SOURCE-ACCOUNT-UUID",
  "destinationAccountId": "DESTINATION-ACCOUNT-UUID",
  "amount": 150.00
}
```

The endpoint requires an `Idempotency-Key` header.

Example:

```http
Idempotency-Key: 7d8f3b6e-9a2c-4c1f-bf62-123456789abc
```

Implemented business rules:

- Source and destination accounts must exist.
- Both accounts must belong to the authenticated user.
- Source and destination accounts must be different.
- Transfer amounts must be positive.
- Amounts support a maximum of two decimal places.
- Transfers are rejected when the source account has insufficient funds.
- Source and destination account updates are performed atomically.
- Account locking follows a stable UUID order.
- Transfer persistence and balance updates share the same database transaction.

**Idempotency behavior:**

- A new request is processed and recorded with its idempotency key.
- A repeated request with the same key and same payload returns the original result without moving funds again.
- Reusing a key with a different payload is rejected.
- Clients can safely retry requests after uncertain network outcomes using the original key and payload.

Insufficient funds return HTTP 422. Reusing an idempotency key with a different payload is rejected as a conflict.

### 4. Transaction History

| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/transfers` | Retrieve paginated transfer history |

Example:

```http
GET /api/transfers?page=0&size=10&sort=createdAt,desc
```

The endpoint returns transfer records associated with the authenticated user, including pagination metadata.

The frontend provides:

- Transaction history table.
- Transaction date and time.
- Source and destination account details.
- Transfer amounts.
- Transaction identifiers.
- Pagination controls.
- Search by account number, account holder, or transaction ID within the currently loaded page.
- Manual refresh.

### 5. Financial Dashboard

The dashboard displays financial indicators based on data retrieved from the backend.

Implemented components:

- Total balance across registered accounts.
- Total number of registered accounts.
- Total number of recorded transfers.
- Processed transfer volume.
- Transaction volume overview for the last seven days.
- Incoming and outgoing transfer volume indicators.
- Account and transaction data refresh.

The dashboard loads the latest 100 transfers for its transaction-based visualizations. The transaction count is retrieved from the paginated API response.

### 6. Frontend

The responsive React application currently provides:

- Authentication interface.
- Financial dashboard.
- Account listing.
- Account creation.
- Internal account transfers.
- Transaction history.
- Pagination and transaction search.
- Account balance visualization.
- API integration with the Spring Boot backend.
- Responsive navigation and layouts.

## Roadmap

The roadmap prioritizes secure financial operations, reliable transaction processing, asynchronous integration, and observability.

### Phase 1 — Account Management and Transaction Processing

- [x] Spring Boot application.
- [x] Account entity and repository.
- [x] Account creation and retrieval endpoints.
- [x] Input validation.
- [x] Centralized exception handling.
- [x] PostgreSQL integration.
- [x] Docker configuration.
- [x] Backend deployment.
- [x] Frontend deployment.
- [x] Internal account transfer endpoint.
- [x] Debit and credit operations.
- [x] Database transaction management.
- [x] Atomic transfer operations.
- [x] Concurrency control.
- [x] Insufficient funds validation.
- [x] Integration tests.
- [x] Paginated transaction history API.
- [x] Transaction history frontend.
- [x] Responsive financial dashboard.

### Phase 2 — Authentication and Security

- [x] Spring Security integration.
- [x] Email and password authentication.
- [x] Google OAuth 2.0 / OpenID Connect.
- [x] Email verification.
- [x] Password recovery.
- [x] User identity and persistence.
- [x] Account ownership model.
- [x] Authorization rules for account access.
- [x] Protection of account and transfer endpoints.
- [x] CSRF protection.

### Phase 3 — Idempotency and Transaction Reliability

- [x] Idempotency keys for transfer requests.
- [x] Persistent idempotency records.
- [x] Safe response replay for repeated requests.
- [x] Validation of payloads associated with existing keys.
- [x] Idempotency and concurrency tests.

### Phase 4 — Asynchronous Processing

- [ ] Apache Kafka integration.
- [ ] Spring Kafka producers and consumers.
- [ ] Transfer completion events.
- [ ] Transactional Outbox Pattern.
- [ ] Outbox event publisher.
- [ ] Consumer idempotency.
- [ ] Retry policies.
- [ ] Dead Letter Queue.
- [ ] Integration and failure-recovery tests.

### Phase 5 — Observability

- [ ] OpenTelemetry instrumentation.
- [ ] Distributed tracing.
- [ ] Trace context propagation across Kafka messages.
- [ ] Metrics instrumentation.
- [ ] Structured logging.
- [ ] OpenTelemetry Collector.
- [ ] Jaeger integration.
- [ ] Prometheus integration.
- [ ] Grafana dashboards.

### Phase 6 — Quality and Delivery

- [x] Integration testing with Testcontainers.
- [x] CI/CD automation with GitHub Actions.
- [ ] Expanded unit and integration test coverage.
- [ ] API documentation with OpenAPI / Swagger.
- [ ] Load testing.
- [ ] Architecture and deployment documentation.

## Running Locally

### Prerequisites

- Java 25
- Docker
- Docker Compose
- Node.js and npm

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

For Google login, configure the OAuth client credentials:

```bash
export GOOGLE_CLIENT_ID="your_google_client_id"
export GOOGLE_CLIENT_SECRET="your_google_client_secret"
```

Configure the email provider and frontend URL according to the application's environment configuration.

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

Backend default address:

```text
http://localhost:8080
```

### 5. Start the frontend

Open another terminal:

```bash
cd frontend
npm install
npm run dev -- --host 0.0.0.0
```

Frontend default address:

```text
http://localhost:5173
```

The frontend uses `VITE_API_URL` to configure the backend API address.

For local browser testing, make sure the backend CORS configuration allows the local frontend origin.

### 6. Run backend tests

From the repository root:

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

| Component | Platform |
|---|---|
| Frontend | Cloudflare Workers |
| Backend | Render |
| Database | Neon PostgreSQL |
| CI/CD | GitHub Actions |
| Source Code | GitHub |

## Engineering Principles

LedgerFlow is designed around the following software engineering principles:

- Data consistency and integrity.
- Atomic database transactions.
- Concurrency control.
- Idempotent API operations.
- Authentication and authorization.
- Separation of concerns.
- Clear API contracts.
- Centralized exception handling.
- Automated integration testing.
- Reliable transaction processing.
- Incremental architectural evolution.
- Observability as an essential part of distributed systems.

## Author

**Bernard Diniz Bracco**

Software Engineer | Senior Systems Analyst

- [LinkedIn](https://www.linkedin.com/in/bernard-diniz-bracco/)
- [GitHub](https://github.com/bracco42)

---

*LedgerFlow is an ongoing personal project focused on learning, experimentation, and demonstrating software engineering practices in financial systems.*
