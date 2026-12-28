# Market Data Integration Service extraction

## Decision

Market Data is extracted as an independently deployable Spring Boot service with its own PostgreSQL database. It is the source of truth for provider integrations, canonical market-data instrument identity, official price observations, economic indicator observations and import audit history.

The LedgerFlow Core remains the source of truth for users, investors, portfolios, investment transactions, positions and portfolio valuation. Core stores local projections of the market data it consumes. It must not synchronously query provider APIs or share the Market Data database.

## Repository layout

The first extraction increment lives in `market-data-service/` with an independent Maven build and Dockerfile. It uses the repository's current Java 25 / Spring Boot 4.2.1 baseline and reuses the existing OpenTelemetry conventions.

## Initial persistence model

- `market_data_providers`: provider metadata and activation state.
- `market_data_instruments`: canonical instrument identity independent of Core portfolio records.
- `market_data_instrument_identifiers`: provider-specific identifiers mapped to canonical instruments.
- `market_prices`: official observations with source record identity, currency, price type, methodology, effective time, observed time and recorded time.
- `market_data_import_runs`: auditable import execution summaries and partial-failure outcomes.

Provider record identity is unique by provider and `source_record_key`. Adapters must derive this key deterministically so retries do not duplicate observations. Corrections must update/reconcile the observation for the same provider record rather than silently creating a second current value.

## Event contract

The service will publish versioned events through its own transactional Outbox. The first Core projection event remains compatible with the existing Core consumer:

- `market.price.updated`, schema version 1, with `eventId`, `eventType`, `schemaVersion`, `aggregateType`, `aggregateId`, `occurredAt`, and `data`.
- The price payload carries `instrumentId`, `instrumentCode`, `price`, `currency`, `source`, `origin`, `priceType`, `providerReference`, `methodology`, `effectiveAt`, `observedAt`, and `recordedAt`.

Before enabling publication, the Core projection must resolve Market Data canonical instrument identifiers to existing Core instrument IDs. Provider-owned UUIDs must not be assumed to equal Core UUIDs. An explicit identity mapping or a stable shared canonical key is required.

Indicator observations will use a separate versioned event contract and a Core projection keyed by canonical indicator code and observation date.

## Provider sequencing

1. CVM public fund registry and daily NAV.
2. Tesouro Transparente public prices and rates.
3. Banco Central SGS/OData macroeconomic series.
4. B3 only for files/feeds with verified usage rights.
5. ANBIMA only after approved product access and credentials.
6. BLS CPI through its official public API; API key is configurable, not hard-coded.

Existing CVM, Tesouro and B3 parsers/importers in the Core repository are reference implementations to be reviewed and adapted. They cannot be copied unchanged because they currently persist directly into Core tables and use Core instrument IDs.

## Reliability requirements

- Independent provider execution: one provider failure must not block another.
- Incremental, idempotent, restartable imports with bounded timeouts and retry policies.
- Preserve `effective_at`, `observed_at` and `recorded_at`.
- Persist import-run summaries and per-record outcomes; do not mark partial success as full success.
- Support retroactive provider corrections without erasing audit provenance.
- Keep raw provider payloads out of logs; secrets and credentials are environment/secret-managed.
- Do not activate scheduled imports until source-specific cadence, license and deployment configuration are verified.

## Deployment boundary

Render will host a separate Web Service built from `market-data-service/Dockerfile`. It will receive a dedicated PostgreSQL connection, Kafka credentials and telemetry settings. This repository change does not create Render resources, databases, secrets or provider accounts.
