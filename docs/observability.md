# LedgerFlow Observability

This guide describes the local observability stack. It is deliberately separate from the production deployment: starting these containers does not change Render, Neon, or Cloudflare.

## Components and responsibilities

- **Spring Boot Actuator + Micrometer:** collect application metrics and create observations.
- **OpenTelemetry:** exports distributed traces using OTLP.
- **Datasource Micrometer:** instruments JDBC query execution. Only query operations are observed; SQL literals are sanitized and bind parameter values are not enabled.
- **Spring Kafka observations:** create producer and listener observations and propagate trace context through Kafka headers.
- **OpenTelemetry Collector:** receives OTLP, batches telemetry, forwards traces to Jaeger, and exposes metrics for Prometheus.
- **Jaeger:** stores local traces in its all-in-one in-memory storage and provides trace search.
- **Prometheus:** scrapes metrics exposed by the Collector and its own `/metrics` endpoint. Self-scraping makes Prometheus remote-write queue and delivery metrics available for local diagnosis and, when remote write is enabled, in Grafana Cloud.
- **Grafana:** provides Prometheus and Jaeger data sources.

## 1. Start the local infrastructure

From the repository root:

```bash
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d
```

The normal Compose file starts PostgreSQL. The observability override adds the Collector, Jaeger, Prometheus, and Grafana.

Local interfaces:

| Tool | Address | Local credentials |
|---|---|---|
| Jaeger | http://localhost:16686 | None |
| Prometheus | http://localhost:9090 | None |
| Grafana | http://localhost:3000 | admin / ledgerflow_local_only |

These ports are bound to loopback. The Grafana password is for local development only. Jaeger's all-in-one storage is in memory; traces are lost when its container is recreated.

## 2. Run the backend with telemetry export enabled

The application exports traces and metrics only when explicitly enabled. This prevents an application deployed without a reachable Collector from trying to export telemetry.

For a backend started directly on the host:

```bash
OTEL_TRACES_EXPORT_ENABLED=true \
OTEL_METRICS_EXPORT_ENABLED=true \
OTEL_EXPORTER_OTLP_TRACES_ENDPOINT=http://localhost:4318/v1/traces \
OTEL_EXPORTER_OTLP_METRICS_ENDPOINT=http://localhost:4318/v1/metrics \
OTEL_SERVICE_NAME=ledgerflow \
TRACING_SAMPLING_PROBABILITY=1.0 \
./mvnw spring-boot:run
```

If the backend itself runs inside Docker Compose, use `http://otel-collector:4318/v1/traces` and `http://otel-collector:4318/v1/metrics` instead of `localhost`.

## 3. Generate and inspect telemetry

1. Sign in and perform ordinary read operations in the application.
2. Create an account or perform a transfer to generate database and HTTP activity.
3. Open Jaeger, select service `ledgerflow`, and inspect a trace.
4. Expand spans to see the HTTP request and database query boundaries.
5. Open Prometheus and query `ledgerflow_outbox_pending`.
6. In Grafana, open the provisioned **LedgerFlow — Operational Overview** dashboard and use the Prometheus and Jaeger data sources to explore metrics and traces.
7. In Prometheus, open **Alerts** to inspect the local Outbox backlog, publication failure, Kafka retry volume, DLT publication failure, Kafka client-side consumer lag, and Collector availability rules.

## Send local Prometheus metrics to Grafana Cloud

The local Prometheus instance can optionally forward the metrics it scrapes to the Grafana Cloud Prometheus endpoint. This is intended for local development and validation; it does not monitor the Render production backend by itself.

Before starting the observability Compose stack, create the local secret file (never commit it):

**Windows PowerShell**
```powershell
New-Item -ItemType Directory -Force .\secrets | Out-Null
Set-Content -Path .\secrets\grafana_cloud_prometheus_token -Value "YOUR_METRICS_WRITE_TOKEN" -NoNewline
```

**Linux/macOS**
```bash
mkdir -p secrets
printf '%s' 'YOUR_METRICS_WRITE_TOKEN' > secrets/grafana_cloud_prometheus_token
chmod 600 secrets/grafana_cloud_prometheus_token
```

Use the Grafana Cloud Prometheus metrics-write token as the file content. The instance username and regional remote-write URL are configured in `observability/prometheus.yml`; the token is mounted into the Prometheus container as a Docker Compose secret at `/run/secrets/grafana_cloud_prometheus_token`. The `secrets/` directory is ignored by Git.

Start or recreate the stack after creating the file:

```bash
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d
```

Check Prometheus at `http://localhost:9090` under **Status → Runtime & Build Information** and **Status → Configuration**, then inspect its logs for remote-write authentication or connectivity errors. In Grafana Cloud, query a metric such as `up` after the first successful scrape and remote-write cycle.

Because Prometheus scrapes itself as the `prometheus` job, you can also inspect its remote-write health in Grafana Cloud with queries such as:

```promql
prometheus_remote_storage_bytes_total
prometheus_remote_storage_samples_failed_total
prometheus_remote_storage_samples_pending
prometheus_remote_storage_queue_highest_sent_timestamp_seconds
```

A growing byte counter and an advancing highest-sent timestamp indicate successful delivery progress. A zero failed counter and a low/zero pending queue are healthy signs, but verify the actual application metric (for example `up{job="otel-collector"}`) as well; Prometheus internal metrics alone do not prove that the intended application telemetry is present.

Do not use this local token as a Render production secret. Production export requires a separately reviewed, reachable OTLP/metrics ingestion design and dedicated credentials. Rotate the token in Grafana Cloud immediately if it is exposed.

## What is instrumented

- Spring MVC HTTP server requests through Spring Boot's built-in observations.
- HTTP request duration histograms are enabled for Prometheus percentile calculations; dashboard panels show request rate, p95 latency, and 5xx responses.
- JDBC query execution through Datasource Micrometer, with query sanitization enabled.
- Kafka producer and listener observations through Spring Kafka.
- Kafka producer/consumer client metrics through Micrometer factory listeners, including the Kafka client's maximum observed fetch lag.
- Kafka delivery retry, successful DLT recovery, and failed DLT publication counters.
- Outbox batch publication spans, with Kafka destination as a bounded attribute.
- Outbox publication success/failure counters and pending count through `ledgerflow.outbox.publish.success`, `ledgerflow.outbox.publish.failure`, and `ledgerflow.outbox.pending`.

The local Grafana dashboard and Prometheus alert rules cover HTTP request rate, latency percentiles and 5xx responses; Prometheus remote-write throughput, failures and queue depth; Outbox backlog/publication; Kafka retry/DLT and client-side consumer fetch lag; and Collector availability. Kafka's `records-lag-max` is a client-side fetch-lag signal, not a complete consumer-group lag calculation; validate it against broker/group monitoring before using it as an SLO. Metric names exported through the Collector may be normalized by the Prometheus exporter; confirm them in Prometheus after the first local run. These alert rules surface firing conditions in Prometheus but do not send notifications; a production Alertmanager receiver and delivery channel must be configured separately.

## Logs

Spring Boot adds trace and span correlation IDs to application log lines when Micrometer Tracing is active. Logs continue to be written to standard output and remain available through the hosting platform's log viewer. They are not forwarded to the Collector in this implementation: exporting raw application logs requires an explicit redaction policy and a separately reviewed Logback appender.

## Security and production boundaries

- Do not add account IDs, investor IDs, CPF/CNPJ, email addresses, transaction IDs, amounts, or raw event payloads as metric labels or span attributes.
- SQL bind parameter values are not enabled; query literal sanitization is enabled.
- Do not expose Jaeger, Prometheus, or Grafana publicly without authentication, TLS, and network restrictions.
- The local Jaeger memory store is for development and validation, not durable production storage.
- Do not enable OTLP export on Render until a reachable, secured Collector endpoint and its authentication settings have been configured.
- Production telemetry requires an explicit sampling rate and retention/cost policy.

## Troubleshooting

- If Jaeger has no traces, verify both OTLP export flags, the endpoint URLs, and the Collector logs.
- If Prometheus has no metrics, check the Collector's Prometheus exporter at `http://localhost:9464/metrics` from the Docker network, then check Prometheus targets.
- If Kafka spans are missing, confirm Kafka is enabled and the producer/listener observation settings are active.
- If DLT failure metrics are missing, confirm `DeadLetterPublishingRecoverer` is configured to fail on unsuccessful send acknowledgements and the retry listener is attached.
- If the Outbox gauge is missing, confirm the application has started with the JPA repository and the Collector metrics pipeline is healthy.
- If Grafana does not show the dashboard, check the provisioning files mounted under `observability/grafana/provisioning` and restart Grafana.


## Send production backend telemetry to Grafana Cloud

The Render backend can export application traces and metrics directly to the Grafana Cloud OTLP gateway. This is a deliberately small initial deployment: it avoids operating a second collector service on the current Render footprint. Grafana recommends a Collector such as Grafana Alloy for production workloads that need buffering, retries, enrichment, or routing; revisit that architecture if LedgerFlow's traffic or reliability requirements grow.

This production path is separate from the local Prometheus remote-write setup above. Do not reuse the local Prometheus metrics-write token. It also does not export application logs.

### 1. Create a dedicated Grafana Cloud access token

1. Open the LedgerFlow Grafana Cloud stack and navigate to **Connections → Add new connection → OpenTelemetry**, or open the stack's OpenTelemetry configuration.
2. Copy the OTLP endpoint URL and the **OTLP Instance ID** shown on the OpenTelemetry card. Do not assume that the Instance ID is the same as the Prometheus remote-write username.
3. Create a dedicated access policy token with only `metrics:write` and `traces:write` scopes. Do not grant log-write scope for this integration.
4. Build the HTTP Basic authorization value from `<OTLP_INSTANCE_ID>:<ACCESS_POLICY_TOKEN>`, Base64-encoded, prefixed by `Basic `. Treat the resulting value as a secret. Never commit it or paste it into source control, chat, or an issue.

Grafana Cloud documents the OTLP endpoint, instance ID, access-policy scopes, and Basic authentication format in its [OTLP ingestion guide](https://grafana.com/docs/grafana-cloud/send-data/otlp/send-data-otlp/).

### 2. Configure Render environment variables

Add these values to the LedgerFlow backend service in Render. Use the exact OTLP endpoint and instance ID from the OpenTelemetry card for this stack; the regional endpoint must not be guessed from the Prometheus remote-write URL.

| Variable | Value |
|---|---|
| `GRAFANA_CLOUD_OTLP_AUTHORIZATION` | Secret value: `Basic <BASE64(instance-id:token)>` |
| `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` | `<OTLP_ENDPOINT>/v1/traces` |
| `OTEL_EXPORTER_OTLP_METRICS_ENDPOINT` | `<OTLP_ENDPOINT>/v1/metrics` |
| `OTEL_TRACES_EXPORT_ENABLED` | `true` |
| `OTEL_METRICS_EXPORT_ENABLED` | `true` |
| `TRACING_SAMPLING_PROBABILITY` | `0.1` initially |
| `OTEL_METRICS_EXPORT_INTERVAL` | `30s` |
| `OTEL_SERVICE_NAME` | `ledgerflow` |

The `<OTLP_ENDPOINT>` value is the base URL supplied by the OpenTelemetry card (normally ending in `/otlp`). Because the application uses signal-specific endpoint properties, append the full `/v1/traces` and `/v1/metrics` paths as shown.

The application configuration reads the authorization header from `GRAFANA_CLOUD_OTLP_AUTHORIZATION` for both exporters. Export remains disabled by default in source; do not enable either flag until the endpoint and secret have been verified. Render environment variables are managed separately from Git and must never be added to `application.yaml` as literal credentials.

### 3. Validate ingestion

After a separately authorized deployment:

1. Generate ordinary authenticated HTTP traffic in LedgerFlow, including a read-only dashboard/account request.
2. Open Grafana Cloud Explore and select the Tempo data source. Search for service name `ledgerflow` and verify a recent HTTP trace.
3. Inspect the trace for HTTP and JDBC spans. Use a transfer only when explicitly approved and only with test accounts; Kafka and Outbox spans can then be checked in the same trace if context propagation is present.
4. Select the Prometheus/Mimir data source and query `http_server_requests_seconds_count` or search for the `ledgerflow_outbox_pending` metric. Metric names can be normalized by the OTLP ingestion pipeline, so use Grafana's metric browser if the exact exported name differs.
5. Check exporter logs for authentication, DNS, TLS, or timeout errors, and review Grafana Cloud usage before increasing sampling.

The initial trace sampling rate is 10% to limit volume. Do not raise it to 100% in production without reviewing the expected trace volume and plan limits. Metrics are exported every 30 seconds. This configuration exports metrics and traces only; raw application logs remain in Render stdout.

### Security and cost guardrails

- Use a dedicated, least-privilege token with only `metrics:write` and `traces:write`.
- Store the Basic authorization value only as a protected Render secret/environment variable.
- Never export account IDs, investor IDs, CPF/CNPJ, email addresses, transaction IDs, amounts, or raw event payloads as metric labels or span attributes.
- Keep SQL literal sanitization enabled and do not enable bind-value capture.
- Start with 10% trace sampling and monitor Grafana Cloud usage/retention before changing it.
- If the token is exposed, revoke it in Grafana Cloud and replace the Render secret.
- Do not configure the local Jaeger endpoint or `localhost:4318` on Render; those addresses are not reachable from the hosted backend.
