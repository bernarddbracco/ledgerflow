# LedgerFlow Market Data Service

Independent service responsible for ingesting, normalizing, storing and publishing official market prices and economic observations.

## Current status

This directory contains the service foundation only:
- independent Spring Boot application and Maven build;
- separate PostgreSQL datasource and Liquibase schema;
- initial provider, instrument identity, price observation and import-run persistence model;
- health/readiness endpoints and OpenTelemetry configuration;
- Kafka client configuration by environment.

Provider adapters, authenticated import APIs, Outbox/Inbox processing and Core projections are being implemented in subsequent increments. The presence of a provider in the architecture or database model is not evidence that its live integration is active.

## Boundaries

The service owns:
- provider connections and credentials;
- external instrument identifiers and mappings;
- official market prices and economic indicator observations;
- import executions, provenance, corrections and audit history.

LedgerFlow Core continues to own:
- users, investors, portfolios, transactions and positions;
- portfolio-specific instrument context and valuation;
- local projections of market observations required for valuation.

The services must not share tables or use a shared database schema. Core must not make synchronous provider calls. Market Data publishes versioned events; Core consumes them idempotently and maintains its own local projection.

## Local development

Requirements: Java 25, Maven 3.9+, PostgreSQL 16+ and (for event integration) Kafka.

Run from this directory:

```bash
mvn spring-boot:run
```

Default local datasource:
- JDBC URL: `jdbc:postgresql://localhost:5432/ledgerflow_market_data`
- username: `ledgerflow_market_data`
- password: `ledgerflow_market_data_dev`

Override with `MARKET_DATA_DB_URL`, `MARKET_DATA_DB_USERNAME` and `MARKET_DATA_DB_PASSWORD`.

Health: `GET /actuator/health`. Liveness and readiness probes are exposed by Actuator.

## Runtime configuration

| Variable | Purpose |
|---|---|
| `PORT` | HTTP port (default 8080) |
| `MARKET_DATA_DB_URL` | Dedicated Market Data PostgreSQL JDBC URL |
| `MARKET_DATA_DB_USERNAME` | Dedicated database username |
| `MARKET_DATA_DB_PASSWORD` | Dedicated database password |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka bootstrap servers |
| `KAFKA_SECURITY_PROTOCOL` | Kafka security protocol (local default PLAINTEXT) |
| `KAFKA_SASL_MECHANISM` | Kafka SASL mechanism |
| `KAFKA_SASL_JAAS_CONFIG` | Kafka SASL configuration; secret, never commit |
| `KAFKA_MARKET_DATA_TOPIC` | Topic for market-data domain events |
| `OTEL_SERVICE_NAME` | Telemetry service name |
| `OTEL_TRACES_EXPORT_ENABLED` | Enable OTLP trace export |
| `OTEL_METRICS_EXPORT_ENABLED` | Enable OTLP metrics export |
| `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` | OTLP traces endpoint |
| `OTEL_EXPORTER_OTLP_METRICS_ENDPOINT` | OTLP metrics endpoint |
| `GRAFANA_CLOUD_OTLP_AUTHORIZATION` | Grafana Cloud OTLP authorization secret |

Provider-specific credentials must be added only when the official provider access model requires them. Never put secrets in source control.

## Deployment

Deploy this directory as an independent Render Web Service using its Dockerfile. Configure a dedicated PostgreSQL database and inject its connection values as environment variables. Do not point it at the LedgerFlow Core database.

No Render service or database is created by this repository change.
