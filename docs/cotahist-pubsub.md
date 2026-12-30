# COTAHIST asynchronous imports — Cloud Storage + Pub/Sub

## Architecture

The browser no longer sends the large COTAHIST file through Core or the Market Data API.

1. The authenticated Core API asks Market Data for an upload session.
2. Market Data creates a durable `UPLOADING` import run and returns a short-lived V4 signed PUT URL.
3. The browser uploads the TXT/ZIP directly to a private Cloud Storage bucket.
4. Core asks Market Data to complete the upload. Market Data validates object size, content type, generation and Cloud Storage CRC32C metadata, changes the run to `QUEUED`, and publishes a small versioned Pub/Sub event.
5. A private Cloud Run worker receives the authenticated Pub/Sub push request, verifies the event against the persisted run/object reference, claims the run with a database lease, downloads the exact object generation, and processes it using the existing streaming parser.
6. Progress and terminal state remain in the Market Data database and are polled by the frontend. Completion/failure events continue through the existing Market Data Outbox → Kafka → Core flow.

The Pub/Sub message contains only the run ID and Cloud Storage object metadata. File bytes never go through Pub/Sub. Kafka remains responsible for Market Data → Core domain events; Pub/Sub is only the long-running import dispatcher. The B3 COTAHIST provider can remain disabled for automatic provider synchronization: explicitly authorized file uploads use a separate import type and remain protected by the server-side import token.

## Reliability behavior

- Every run has a unique object path under `cotahist/{runId}/`. The V4 signed PUT URL includes the XML API `x-goog-if-generation-match: 0` precondition, so it can create the object only once and cannot overwrite the generation later referenced by the worker. It also signs the `x-goog-content-length-range` header, enforcing the configured 200 MiB maximum at Cloud Storage rather than only checking after upload.
- The event includes a schema version, object generation and CRC32C. The worker compares these values with the durable import-run row before reading the file.
- Pub/Sub delivery is at-least-once. The worker uses an atomic database claim and a 20-minute processing lease. Progress updates renew the lease.
- A duplicate delivery for a terminal run is acknowledged. A delivery that finds a valid active lease receives HTTP 503 so Pub/Sub retries it later rather than acknowledging work that may still fail.
- Transient storage/database/parser failures release the lease and return a retryable response. Database exceptions are not swallowed as ordinary bad records.
- The source-record unique key in `market_prices` makes replay of a partially processed file idempotent.
- Exhausted Pub/Sub deliveries go to a dead-letter topic/subscription. Its authenticated push endpoint marks the run `FAILED`.
- The existing multipart endpoints remain available for compatibility and local/manual fallback. The frontend uses the signed-upload flow when async imports are enabled.
- Upload sessions still in `UPLOADING` beyond the signed URL lifetime plus a configurable expiry buffer (10 minutes by default) are marked `FAILED` when import history is refreshed; this prevents abandoned sessions from polling forever.

## Required runtime configuration

Market Data API service:

| Variable | Value |
|---|---|
| `MARKET_DATA_COTAHIST_ASYNC_ENABLED` | `true` |
| `MARKET_DATA_COTAHIST_WORKER_ENABLED` | `false` |
| `GCP_PROJECT_ID` | Google Cloud project ID |
| `MARKET_DATA_COTAHIST_BUCKET` | Private bucket name |
| `MARKET_DATA_COTAHIST_TOPIC` | Pub/Sub topic ID |
| `MARKET_DATA_COTAHIST_SIGNER_SERVICE_ACCOUNT` | Dedicated service account used to sign upload URLs |
| `MARKET_DATA_COTAHIST_MAX_FILE_BYTES` | Defaults to 209715200 (200 MiB) |
| `MARKET_DATA_COTAHIST_UPLOAD_URL_TTL_MINUTES` | Defaults to 30 |

Worker Cloud Run service uses the same image and database, with:

- `MARKET_DATA_COTAHIST_ASYNC_ENABLED=true`
- `MARKET_DATA_COTAHIST_WORKER_ENABLED=true`
- the same project and bucket values; the worker does not need the Pub/Sub publisher topic or signed-URL signer identity
- `MARKET_DATA_SCHEDULING_ENABLED=false`
- `MARKET_DATA_KAFKA_ENABLED=false` (the worker writes the Outbox row; the existing Market Data service publishes it)
- Cloud Run request timeout of 3600 seconds and concurrency 1

The worker service must require authentication (`--no-allow-unauthenticated`). The Pub/Sub push subscriptions use OIDC tokens from a dedicated push service account.

## GCP resources and least-privilege IAM

No GCP resources are created by this code change. Provision and review these separately before enabling the feature:

- Private Cloud Storage bucket in `southamerica-east1`, with uniform bucket-level access and public access prevention.
- Pub/Sub topic for import dispatch.
- Dead-letter topic.
- Main push subscription pointing to `/api/internal/pubsub/cotahist`, with OIDC authentication, a 600-second ack deadline, exponential retry, and dead-letter policy (10 delivery attempts).
- Dead-letter push subscription pointing to `/api/internal/pubsub/cotahist/dead-letter`, also using OIDC.
- Private Cloud Run worker service.
- Dedicated service accounts and IAM bindings described below.
- Cloud Storage CORS policy allowing PUT from the production Cloudflare Worker origin and approved local development origins. Do not use a wildcard origin for signed uploads.
- A bucket lifecycle rule to delete source files after an agreed retention period (recommended initial value: 30 days), after confirming audit/retention requirements.

Recommended identities:

| Identity | Minimum access |
|---|---|
| Market Data API runtime SA | `storage.objects.get` on the import bucket; `pubsub.topics.publish` on the import topic; `iam.serviceAccounts.signBlob` on the signer SA |
| Signed-URL signer SA | `storage.objects.create` on the import bucket |
| Worker runtime SA | `storage.objects.get` on the import bucket and access to its Market Data database secrets |
| Pub/Sub push SA | `roles/run.invoker` on the worker service only |
| Pub/Sub service agent | `roles/iam.serviceAccountTokenCreator` on the Pub/Sub push SA so Pub/Sub can mint OIDC tokens |

Enable the Cloud Storage, Pub/Sub and IAM Service Account Credentials APIs. The Market Data API calls the IAM Service Account Credentials `signBlob` API to create V4 URLs; the runtime service account must be allowed to impersonate/sign as the dedicated signer account. Do not create or download long-lived service-account JSON keys.

Example Cloud Storage CORS policy (replace/add only approved origins):

```json
[
  {
    "origin": [
      "https://ledgerflow.bracco42.workers.dev",
      "http://localhost:5173"
    ],
    "method": ["PUT", "HEAD"],
    "responseHeader": ["Content-Type", "x-goog-generation", "x-goog-hash", "x-goog-content-length-range", "x-goog-if-generation-match"],
    "maxAgeSeconds": 3600
  }
]
```

Apply it with `gcloud storage buckets update gs://$BUCKET --cors-file=cors.json`. Keep the bucket private; CORS does not grant bucket access.

Representative IAM bindings (set the variables to the actual service-account emails):

```bash
export API_RUNTIME_SA="<market-data-api-runtime-sa>"
export SIGNER_SA="<signed-url-signer-sa>"
export WORKER_RUNTIME_SA="<cotahist-worker-runtime-sa>"
export PUSH_SA="<pubsub-push-sa>"
export PROJECT_NUMBER="$(gcloud projects describe "$PROJECT_ID" --format='value(projectNumber)')"
export PUBSUB_AGENT="service-${PROJECT_NUMBER}@gcp-sa-pubsub.iam.gserviceaccount.com"

gcloud storage buckets add-iam-policy-binding "gs://$BUCKET" \
  --member="serviceAccount:$API_RUNTIME_SA" --role="roles/storage.objectViewer"
gcloud storage buckets add-iam-policy-binding "gs://$BUCKET" \
  --member="serviceAccount:$SIGNER_SA" --role="roles/storage.objectCreator"
gcloud storage buckets add-iam-policy-binding "gs://$BUCKET" \
  --member="serviceAccount:$WORKER_RUNTIME_SA" --role="roles/storage.objectViewer"

gcloud iam service-accounts add-iam-policy-binding "$SIGNER_SA" \
  --member="serviceAccount:$API_RUNTIME_SA" --role="roles/iam.serviceAccountTokenCreator"
gcloud pubsub topics add-iam-policy-binding "$TOPIC" \
  --member="serviceAccount:$API_RUNTIME_SA" --role="roles/pubsub.publisher"
gcloud run services add-iam-policy-binding "$WORKER_SERVICE" \
  --region="$REGION" --member="serviceAccount:$PUSH_SA" --role="roles/run.invoker"
gcloud iam service-accounts add-iam-policy-binding "$PUSH_SA" \
  --member="serviceAccount:$PUBSUB_AGENT" --role="roles/iam.serviceAccountTokenCreator"
gcloud pubsub topics add-iam-policy-binding "$DLQ_TOPIC" \
  --member="serviceAccount:$PUBSUB_AGENT" --role="roles/pubsub.publisher"
```

Also grant the Pub/Sub service agent `roles/pubsub.subscriber` on the main subscription so dead-letter delivery tracking works. The worker runtime service account needs Secret Manager access only to the database credentials it consumes.

## Example resource setup (run only after review)

Replace the placeholders with approved values. These commands are documentation only; they have not been executed.

```bash
export PROJECT_ID="ledgerflow-platform"
export REGION="southamerica-east1"
export BUCKET="<private-cotahist-bucket>"
export TOPIC="ledgerflow-cotahist-imports"
export DLQ_TOPIC="ledgerflow-cotahist-imports-dlq"
export WORKER_SERVICE="ledgerflow-cotahist-worker"
export WORKER_URL="<private-cloud-run-service-url>"
export PUSH_SA="<pubsub-push-service-account>@${PROJECT_ID}.iam.gserviceaccount.com"

gcloud storage buckets create "gs://${BUCKET}" \
  --project="${PROJECT_ID}" --location="${REGION}" \
  --uniform-bucket-level-access --public-access-prevention

gcloud pubsub topics create "${TOPIC}" --project="${PROJECT_ID}"
gcloud pubsub topics create "${DLQ_TOPIC}" --project="${PROJECT_ID}"

gcloud pubsub subscriptions create ledgerflow-cotahist-imports-push \
  --project="${PROJECT_ID}" --topic="${TOPIC}" \
  --push-endpoint="${WORKER_URL}/api/internal/pubsub/cotahist" \
  --push-auth-service-account="${PUSH_SA}" --push-auth-token-audience="${WORKER_URL}" \
  --ack-deadline=600 --min-retry-delay=10s --max-retry-delay=600s \
  --dead-letter-topic="${DLQ_TOPIC}" --max-delivery-attempts=10

gcloud pubsub subscriptions create ledgerflow-cotahist-imports-dlq-push \
  --project="${PROJECT_ID}" --topic="${DLQ_TOPIC}" \
  --push-endpoint="${WORKER_URL}/api/internal/pubsub/cotahist/dead-letter" \
  --push-auth-service-account="${PUSH_SA}" --push-auth-token-audience="${WORKER_URL}" --ack-deadline=30
```

Before creating the push subscriptions, grant the Pub/Sub service agent token-creator access on the push service account and grant the push service account `roles/run.invoker` on the worker service. Also grant the API runtime and worker runtime only the bucket/topic permissions listed above.

## Grafana / performance diagnosis

The Market Data service already exports HTTP/JVM/JDBC metrics and OpenTelemetry traces. This change adds:

- `ledgerflow.cotahist.upload.duration`: upload-session creation through successful GCS object validation.
- `ledgerflow.cotahist.upload.bytes`: uploaded file size.
- `ledgerflow.cotahist.import.processing`: total parser + persistence duration.
- `ledgerflow.cotahist.record.persistence`: per-record instrument resolution and database persistence duration.
- `ledgerflow.cotahist.records`: inserted/updated/skipped/failed record counters per processing attempt.
- `ledgerflow.cotahist.processing.failures`: failed processing attempts (including attempts that Pub/Sub will retry).

Record outcome counters are attempt-level: an idempotent replay can count previously inserted rows as unchanged/skipped on a later attempt. The difference between total processing time and accumulated per-record persistence time gives an approximation of parser/stream overhead. JDBC spans and database metrics help identify slow SQL, pool waits and Neon latency. Pub/Sub push subscriptions also expose delivery latency, oldest unacknowledged message age and undelivered-message count in Cloud Monitoring; these can be added to Grafana through a Cloud Monitoring data source/integration. Do not add `importRunId` as a metric label because it creates high-cardinality time series; use structured logs/traces for run-specific correlation.

Prometheus-style queries (metric names as exported by Micrometer):

```promql
histogram_quantile(0.95, sum by (le) (rate(ledgerflow_cotahist_upload_duration_seconds_bucket[5m])))
histogram_quantile(0.95, sum by (le) (rate(ledgerflow_cotahist_import_processing_seconds_bucket[5m])))
histogram_quantile(0.95, sum by (le) (rate(ledgerflow_cotahist_record_persistence_seconds_bucket[5m])))
sum by (outcome) (rate(ledgerflow_cotahist_records_total[5m]))
```

If total processing p95 is high but record-persistence p95 is low, investigate parser/stream and GCS download overhead. If record-persistence p95 is high, inspect JDBC spans, SQL plans, Neon latency and connection-pool saturation.

## Enablement and deployment sequence

1. Merge the code only after Core/frontend CI and Market Data PostgreSQL integration tests pass.
2. Provision the bucket, topic, dead-letter topic/subscriptions, service accounts and IAM separately.
3. Configure Cloud Storage CORS and lifecycle policy.
4. Set async-import environment variables on the existing Market Data API Cloud Run service and deploy the reviewed image.
5. Deploy the worker as a separate private Cloud Run service using the manual worker deployment workflow.
6. Create authenticated Pub/Sub push subscriptions after the worker URL and IAM are verified.
7. Run a small authorized TXT file first, then a representative ZIP, and inspect the run history plus Grafana metrics before importing the full historical file.

Do not enable `MARKET_DATA_COTAHIST_ASYNC_ENABLED` until the bucket, signer IAM, topic and service variables are ready. Do not deploy or provision production resources from the code PR.
