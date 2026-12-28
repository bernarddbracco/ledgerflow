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
