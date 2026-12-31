# LedgerFlow

**Open-source financial platform for investment portfolio management, accounting, market data and financial operations.**

LedgerFlow is an independent engineering project focused on organizing investment portfolios, recording financial operations, maintaining auditable positions and cash balances, integrating official market data, and providing analytical assistance.

Built with Java 25, Spring Boot 4, Spring AI, React, TypeScript, PostgreSQL, Apache Kafka and Python/FastAPI, the project emphasizes financial correctness, accounting integrity, auditability, security, event-driven processing and explicit domain boundaries.

The current implementation provides owner-scoped investor and portfolio workflows. Broader institutional capabilities—such as organization administration, delegated access and role-based operational workflows—remain part of the product roadmap and are not represented as completed features.

> **Disclaimer:** LedgerFlow is an educational and open-source test application. It does not execute real financial transactions, custody assets or provide investment advice. Financial, tax and redemption calculations are experimental and must not be used to make real investment or tax decisions. Do not submit real personal, banking or financial data.

## Live Demo

- **Frontend:** https://ledgerflow.bernarddbracco.workers.dev/
- **Core API:** https://ledgerflow-x1x4.onrender.com/
- **Repository:** https://github.com/bernarddbracco/ledgerflow

## Project status

LedgerFlow currently consists of three independently deployable services:

1. **LedgerFlow Core** — Java 25 / Spring Boot application responsible for authentication, users, investors, portfolios, instruments, transactions, accounting, valuation, fund administration, tax workflows and the financial assistant.
2. **Market Data** — independent Java 25 / Spring Boot microservice with its own PostgreSQL database. It integrates external data providers, maintains official catalogues and observations, and publishes market-data events consumed by Core through Kafka.
3. **Smart Import** — Python / FastAPI document-extraction service using Google Gemini, deployed privately on Google Cloud Run. Core provides an authenticated proxy and owner-scoped extraction drafts. The initial upload, preview and history integration is implemented; the complete workflow that converts extracted candidates into reviewed financial records remains unfinished.

Core and Market Data have separate data ownership. Market Data → Kafka → Core projection delivery has been exercised successfully.

## CI/CD and release pipeline

GitHub Actions is the release orchestrator for LedgerFlow Core and the frontend. Market Data and Smart Import have service-specific workflows so that each independently deployable service is tested and released according to its own lifecycle.

### Core API and frontend — `.github/workflows/ci.yml`

**Triggers**
- Pushes to every branch, including feature branches and `dev`.
- Pull requests targeting any branch; CI is not restricted to a manually maintained list of base branches.
- Manual `workflow_dispatch`.
- Changes limited to `market-data-service/**` are excluded from this Core/frontend workflow and are handled by the dedicated Market Data workflows.

**Continuous integration**
- Backend job: Git checkout, Java 25 setup and Maven test suite.
- Frontend job: Git checkout, Node.js 24 setup, `npm ci`, `npm test` and `npm run build`.
- Backend and frontend checks run independently; deployment jobs wait for both to pass.
- The repository uses Git's SHA-256 object format. The workflow configures SHA-256 before `actions/checkout`, checks out the event ref, fetches the exact workflow commit and verifies that `HEAD` equals `github.sha`. This prevents a deployment from silently building a different commit.

**Coordinated deployment**
- Backend deployment targets the Render `ledgerflow` Core API service.
- The backend deploy job runs only on `main` pushes or manual runs on `main`, and only when repository variable `CI_CD_DEPLOY_ENABLED` is `true`.
- The job calls the Render API with the exact commit SHA validated by CI, waits for the deploy status to become `live`, and checks `/actuator/health/liveness`.
- Render Auto-Deploy is disabled; the GitHub Actions pipeline is the controlled deployment path for the Core API.
- Frontend deployment targets Cloudflare Workers and runs only after the backend deployment job succeeds. It checks out the same CI-validated commit, builds the frontend and runs `wrangler deploy`.
- Production deployment is strictly sequential: CI must pass for both components, Render must report the backend deploy as `live`, and the Core API liveness check must pass before Cloudflare publishes the frontend.
- Both production deployment jobs use the same `CI_CD_DEPLOY_ENABLED=true` gate. When the flag is disabled, neither production service is deployed.
- The final validation job runs only when both deployments succeed and checks the Core API and frontend URLs. A failure in the backend stage prevents the frontend deployment; a failure in either stage leaves the workflow unsuccessful and the release unvalidated. This is a coordinated logical release, not an atomic switch of traffic across Render and Cloudflare.
- Commits pushed to feature branches and pull requests targeting any branch run backend tests and frontend tests/build. They never deploy production.
- Production deployment is restricted by explicit job conditions to pushes or manual runs on `main`; pull requests and all non-main branches are verification-only.
- Workflow concurrency uses `cancel-in-progress: false` for every branch, so a newer run does not interrupt an active validation or deployment.

**Repository configuration**
- Secret: `RENDER_API_KEY`.
- Variable: `RENDER_SERVICE_ID`.
- Variable: `CI_CD_DEPLOY_ENABLED=true` to enable the coordinated Render backend deployment (currently enabled in the repository configuration).
- Secrets: `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID`.
- Render Auto-Deploy must remain disabled while GitHub Actions controls backend releases.

### Market Data — service CI, Cloud Run deployment and scheduled imports

- `.github/workflows/market-data-ci.yml` runs for relevant changes under `market-data-service/**`, on pull requests and pushes to `main`, and by manual dispatch.
- The workflow runs Java 25 / Maven verification, PostgreSQL integration tests, configured live public-provider smoke tests and a Docker image build.
- `.github/workflows/market-data-cloud-run.yml` listens for a successful Market Data CI run on `main`, checks out the exact CI-validated commit, builds and publishes the container image, and deploys the staging service to Google Cloud Run in `southamerica-east1`.
- Cloud Run deployment authenticates through GitHub Actions Workload Identity Federation; no long-lived Google service-account key is stored in the repository.
- The staging service uses Neon PostgreSQL, Kafka and Grafana Cloud OTLP configuration. Scheduled imports are disabled inside the Cloud Run instance and are orchestrated separately.
- `.github/workflows/market-data-imports.yml` provides scheduled and manual imports for Tesouro Direto, CVM, Banco Central SGS and BLS CPI-U. B3 COTAHIST remains an authorized-file import through the Market Data UI/API, not part of the scheduled polling workflow.

### Smart Import — service CI and private Cloud Run deployment

- `.github/workflows/smart-import-ci.yml` runs Python 3.12 compilation, pytest and Docker image build for relevant service changes and pull requests.
- `.github/workflows/smart-import-cloud-run.yml` is manually triggered with `workflow_dispatch` and deploys the Python extraction service to Cloud Run with unauthenticated access disabled.
- Deployment uses Workload Identity Federation and Secret Manager for Gemini and service credentials.
- The manual deployment workflow was reported as completed successfully. The Cloud Run service's current Ready/private configuration and a deployed end-to-end Core → Smart Import → Core verification remain explicit operational checks; a successful workflow run alone is not treated as proof of the complete integration.

### Release versioning, rollback and operational status

- Distinguish the latest commit integrated into `main` from the latest version successfully published.
- The release version is calculated from the latest immutable Git release tag; the first successful production release starts at `1.00`.
- The sequential format is `1.00`, `1.01`, …, `1.99`, then `2.00`. A major release can be selected for a significant product or compatibility milestone without publishing every intermediate minor version.
- The Settings screen displays the deployed application version, environment and short Git commit.
- The current single Render/Cloudflare deployment uses the Neon development database and is identified as homologation; a true production environment requires its own Render service, Neon branch/database and frontend deployment configuration.
- Feature branches and pull requests display a development marker and never create production release tags.
- The coordinated main deployment calculates the next version, deploys the backend and frontend, and creates the matching annotated Git tag only after post-deployment health checks succeed.
- Failed CI checks, deployments or post-deployment validation do not consume a published version number.
- The same release tag identifies the exact commit deployed to both Core and frontend. Backend and frontend releases are therefore traceable to one coordinated source revision.
- Automatic rollback is not implemented. Recovery still requires an explicit redeployment of a known-good commit and operational verification.

## Implemented capabilities

### Authentication, authorization and security

- Email/password authentication.
- Email verification and password recovery.
- Google OAuth 2.0 / OpenID Connect.
- Session-based authentication and CSRF protection.
- Authenticated API endpoints and owner-scoped data access.
- Ownership validation for investors, portfolios, instruments, accounts and financial operations.
- Shared-instrument edit protection when another user's portfolio history depends on the instrument.
- Masked CPF/CNPJ values in API responses and duplicate-error messages that avoid exposing document digits.
- Explicit consent before AI requests are sent to Google Gemini.
- AI privacy warnings explaining that prompts and selected portfolio context are sent to Google Gemini.
- Support endpoints require authentication; the support assistant does not receive portfolio context and email delivery requires a separate explicit send action.

**Known security limitation:** normalized CPF/CNPJ digits are currently stored in PostgreSQL without application-level field encryption. Application-level encryption and managed key lifecycle are roadmap items. Do not use real personal or financial data.

### Investors, portfolios and instruments

- Owner-scoped investor registry with CPF/CNPJ check-digit validation.
- Duplicate identity protection.
- Owner-scoped portfolio creation, listing, retrieval, update and archive.
- Portfolio base-currency validation using ISO 4217 codes.
- Instrument catalogue, search and lifecycle management.
- Instrument metadata including asset class, currency, issuer, ISIN, maturity and provider identifiers.
- Separate official instrument names and user-specific personal names/aliases.
- Ownership-aware instrument editing.
- Manual registration of funds, ETFs, real-estate funds and other instruments, including optional CNPJ.
- Dedicated fund administration workspace.
- CVM fund, class and subclass discovery by name or CNPJ, with on-demand onboarding: the complete official catalogue remains in Market Data and Core creates only the record explicitly selected by the user.
- Official CVM registration identifiers (ID_Registro_Fundo, ID_Registro_Classe, ID_Subclasse) preserved independently from CNPJ, which is searchable fiscal metadata and is not assumed to be unique.
- Issuer catalogue and issuer assignment for instruments.
- Automatic Core onboarding of the titles present in the latest official Tesouro Direto offer dataset, including titles without a daily price observation.
- Bond master data for indexer, index participation, fixed annual spread, maturity and coupon characteristics.
- Commodity instruments included in the relevant instrument and transaction selectors.

### Investment operations and portfolio accounting

- Owner-scoped BUY/SELL transaction history.
- Trade date, settlement date, fees and quantity precision up to eight decimal places.
- Mandatory owner-owned settlement account for new BUY/SELL operations; account currency must match the instrument currency.
- Idempotent investment transaction creation with portfolio-level locking.
- Short-selling support with explicit quantity confirmation.
- FIFO lot accounting, realized profit/loss and consolidated cost basis.
- Short-opening lots, short coverage and per-sale strategy snapshots.
- Immutable, versioned FIFO allocation history.
- Audited corrections of confirmed investment transactions, including revision checks, mandatory reason, actor ID, before/after values and deterministic downstream projection rebuild.
- Audited soft cancellation: cancelled transactions remain in history and are never physically deleted.
- Dependency detection for backdated operations and corrections. When later confirmed operations depend on the affected history, the application presents the affected operations and requires explicit authorization and a reason before cancelling them in reverse chronological order.
- Atomic correction/cancellation workflows with cash-ledger reversals, audit records and outbox events.
- Portfolio position projections and owner-scoped position APIs.

### Cash management and accounting

- Cash ledger for investment settlements, contributions, withdrawals, dividends, interest, amortization, fees, taxes and signed adjustments.
- BUY/SELL cash effects automatically linked to the transaction settlement account.
- Manual cash movements require at least one owner-owned source or destination account; linked account currencies must match the ledger currency.
- Source and destination account links preserved in reversals and audited corrections.
- Append-only cash ledger with compensating reversal entries.
- Daily per-currency closing-balance snapshots.
- Cash history calculated independently per currency; no foreign-exchange conversion is implied.

### Income, coupon and corporate-action events — current boundary

- The cash ledger already supports generic income and principal movement categories such as dividends, interest, amortization, taxes and signed adjustments.
- Bond master data and coupon schedule generation are implemented, including coupon calendars and business-day date adjustment.
- These primitives do **not** yet mean that the complete event lifecycle is available. A unified event registry, entitlement calculation, allocation across all eligible portfolios, lot-basis treatment, tax handling and idempotent settlement are tracked separately in the roadmap below.
- Listed-asset corporate actions and the full fund/bond income-payment workflows are not yet part of the merged `main` implementation.

**Work in progress — not merged into `main`:**
- `feat/listed-asset-corporate-actions` contains the isolated workstream for the unified listed-asset event registry.
- Draft PR #127 (`feat/fund-income-amortization-and-market-proceeds`) covers owner-level external capital flows and portfolio transfers. Its fund-interest/amortization and listed-asset income workflows remain outside the completed scope of that draft.
- Draft PR #130 (`feat/bond-interest-amortization-maturity`) builds on the PR #127 feature branch and covers bond coupon, principal amortization and maturity payment events. It targets the feature branch, not `main`.


### Fixed-income taxation and fund taxation

- Versioned, immutable fund tax rules with effective dates and per-fund applicability.
- Configurable tax regime, IR rate behavior, come-cotas applicability and IOF applicability.
- Regressive IR calculation for fixed income using the standard holding-period bands: 22.5%, 20%, 17.5% and 15%.
- Daily regressive IOF table for redemptions within the first 30 days, including same-day and 30-day boundary behavior.
- Fixed-income sale tax calculation based on acquisition date, allocated cost, fees and the portfolio's lot-selection policy.
- Fixed-income tax regimes for standard taxation, IR exemption with IOF still applicable, and exemption from both IR and IOF.
- Fund redemption preview calculated by lot, applying IOF to the taxable gain before calculating IR.
- Come-cotas credit offsets IR, not IOF.
- Independent manual entry of actual IR and IOF values for funds and fixed income when a broker/bank statement differs from the calculated amount.
- Calculated values and user-entered actual values remain separate; manual values do not silently overwrite the calculation.
- Manual tax entries preserve reason/evidence, actor and append-only version history.
- Users can remove a manual override and return to the automatic calculation.
- Operation history exposes current tax values, tax-version history and per-lot calculation details.
- Tax recalculation during operation corrections uses reconstructed lot allocations.
- Tax-only corrections do not change positions or cash and do not cancel later operations.
- Financial corrections that affect dependent operations identify those operations and require explicit authorization before a reverse-chronological cancellation cascade.
- Come-cotas applicability, rate and applicable calendar months are stored in versioned fund tax rules with effective start/end dates; standard calendar dates and regime-specific scheduling still require formal validation. Special events are registered separately with event date, description, justification/evidence and explicit fund selection.
- Special-event participation is user-scoped: only funds explicitly selected by the user who configured the event participate. The searchable multi-select supports fund name, code and CNPJ; selections are staged and saved together.
- Redemption previews support FIFO, LIFO, lowest-estimated-tax and manual lot allocation strategies, including partial redemptions and per-lot allocation details.
- The first redemption before the first applicable come-cotas event uses the acquisition cost basis; after a come-cotas event, subsequent calculations use the updated accounting/fiscal basis.
- Per-lot tax snapshots store quantity, unit price, gross market value, acquisition cost basis, taxable-gain basis, applicable rates and come-cotas tax advance; append-only tax adjustments preserve subsequent cost-basis/tax-base corrections.
- Regressive regimes do not ask users to enter a fixed IR rate; fixed rates are entered only for fixed/custom regimes.

> **Tax disclaimer:** these implementations are experimental software behavior, not tax advice. Validate all tax rules and calculations against applicable legislation and professional guidance before any real-world use.

### CVM fund catalogue and operational rules

- Market Data implements the official CVM fund/class/subclass catalogue importer, including active and inactive registrations and source payloads; official registration IDs are the canonical identity.
- The catalogue importer was changed to stream the ZIP archive and process CSV rows in batches of 500 after a previous Cloud Run memory-limit failure. The code fix is merged, but a successful full catalogue re-import after that fix has not yet been confirmed; do not assume the deployed catalogue is fully populated.
- Official CVM registration IDs used as canonical identities; CNPJ is not treated as a unique registration key.
- Historical CVM Informe Diário observations, including available NAV, net assets, subscriptions, redemptions and shareholder-count fields.
- Incremental refresh of recent history and scheduled catalogue/history/document metadata refreshes.
- Official CVM document-resource catalogue for Lâmina, Perfil Mensal, Eventuais, Balancete, Entrega, Extrato and CDA resources.
- Deterministic PDF text extraction and Java-based rule extraction from available Lâmina documents; no AI-generated rule inference.
- Extracted rules retain source document URL/hash, page, evidence, confidence and review state.
- Core fund rules are versioned with validity dates, day basis, evidence and review metadata.
- Imported rules remain pending review; missing validity dates or ambiguous day bases are not invented.
- Operational rule projection separates conversion, settlement and grace-period durations and their business/calendar-day basis.
- Application/redemption cutoff times are extracted only when explicitly stated.
- Core can search the Market Data CVM catalogue and onboard a selected active record on demand.
- A selected fund's extracted Lâmina rules can be imported idempotently into Core for review and confirmation.
- Fund administrators, managers and custodians can be maintained and assigned to funds.
- CVM fund catalogue import and the current provider import workflows expose persistent progress, including a visible “X linhas registradas” counter that updates while running and remains available after completion or failure.
- Batch progress was added for CVM catalogue, daily NAV, historical NAV, document catalogue and Lâmina extraction, as well as B3 COTAHIST, BCB SGS, BLS CPI and Tesouro Direto. A cross-provider regression pass is still required to confirm every adapter reports consistent counters on success and failure.
- Import executions retain heartbeats and stale-running protection.

**Data coverage limitation:** not every fund has a Lâmina document, and not every document contains every operational term. Other CVM document datasets are catalogued, but format-specific extraction is not complete for every document type. The quarantine interface still needs human-readable fund/class/subclass name enrichment wherever only a technical subclass identifier is currently available.

### Market Data microservice and imports

- Independent Spring Boot 4 / Java 25 application with its own PostgreSQL database and Liquibase-managed schema.
- Provider adapters for Tesouro Direto, CVM, Banco Central do Brasil SGS, U.S. Bureau of Labor Statistics CPI-U and B3 COTAHIST.
- BCB SGS support for CDI annualized and IPCA monthly observations.
- Authenticated manual import endpoints protected by a dedicated import token.
- Dedicated CVM catalogue, historical NAV, daily NAV, document catalogue and Lâmina extraction import flows.
- B3 COTAHIST authorized-file import through multipart TXT or ZIP upload.
- ISIN-aware instrument matching, provider provenance, audit history and idempotent price imports.
- Persistent import execution history, batch-level progress, record counters, failure summaries and heartbeat monitoring.
- Import progress is available for CVM, COTAHIST, BCB SGS, BLS CPI and Tesouro Direto workflows.
- Market Data transactional Outbox for reliable publication of market-data events to Kafka.
- Provider observations and event payloads retain identifier type, provider identifier, provider reference and methodology where applicable.
- Market Data price observations are projected into Core instrument-price history, including instruments without current portfolio positions.
- Same-day provider revisions supersede prior active observations with an audit entry; active manual prices and other providers' observations are not silently overwritten.
- Unmatched price events are quarantined rather than falsely acknowledged as processed.
- Quarantine distinguishes instruments awaiting onboarding from identifier mismatches requiring review.
- Authenticated operations UI displays pending events, provider identifiers, reason, status, timestamps and delivery count.
- Safe replay is available after instrument mapping; identifier mismatches require explicit review confirmation.
- Tesouro Direto imports can replay unchanged latest quotes to recover earlier failed deliveries.
- A Tesouro Direto import previously persisted 58 of 58 prices with zero failures; Market Data Outbox → Kafka → Core projection delivery has been tested successfully.
- Market Data is deployed to the Google Cloud Run staging service with a dedicated Neon database and Liquibase migrations.

**COTAHIST limitation:** the authorized-file import path is implemented, but the current Cloud Run staging workflow sets `MARKET_DATA_B3_COTAHIST_FILE_ENABLED=false`; runtime enablement must be reviewed before describing the upload as available in that deployed service. A fully detached, durable large-file processing worker with object storage and queue-based execution remains a separate roadmap item.

### Event-driven architecture and transaction processing

- Apache Kafka producer and consumer integration.
- PostgreSQL Transactional Outbox and Consumer Inbox with event-ID deduplication and payload-collision detection.
- Versioned event envelopes and idempotent event processing.
- Retry scheduling and Dead Letter Topic handling.
- Scheduled Outbox publisher using short database transactions, row claims and SKIP LOCKED; network publication occurs outside the claim transaction.
- Claim leases and recovery of abandoned claims.
- Investment transaction and market-price events update portfolio projections transactionally.
- Core consumes Market Data events and stores local projections required for its own business operations.
- Account creation and retrieval; atomic internal transfers.
- Transaction management with @Transactional, pessimistic locking and consistent account-locking order.
- Transfer idempotency using request keys and payload fingerprints.
- Paginated transaction history.

### Financial assistant and Spring AI

- Functional financial assistant integrated into LedgerFlow Core.
- Spring AI with Google Gemini, using ChatClient to orchestrate model interactions.
- Spring Boot auto-configuration supplies the Spring AI model/client integration based on the configured provider starter and credentials.
- Tool calling lets the model request supported application capabilities through backend tools.
- User-scoped context and portfolio information, keeping each user's data context isolated.
- Portfolio context built from Core projections, including market value by currency, asset-class and issuer concentration, and fixed-income indexer exposure based on residual cost basis.
- CDI and IPCA observations consumed from Core's Kafka-fed Market Data projection; deterministic calculations remain in Java.
- The model interprets requests and explains results; authoritative financial data access, authorization and business rules remain in backend services.
- Localized interface and response-language selection for English, Brazilian Portuguese and French.
- Explicit consent and a prominent privacy warning before sending prompts and selected portfolio context to Gemini.

**AI privacy:** prompts and selected portfolio context are sent to Google Gemini. Do not submit credentials, personal identifiers, real statements, banking information or sensitive documents. Use synthetic or anonymized data only.

### Support assistant and email escalation

- Dedicated Support section with an AI assistant for LedgerFlow product questions.
- Users can classify unresolved questions, bug reports and feature suggestions.
- AI-assisted generation of an editable email subject and body from the support conversation.
- Draft generation does not send an email; the user must explicitly choose the send action.
- Email delivery through the configured Brevo integration.
- Authenticated user's email is used as Reply-To; the recipient is configured server-side and cannot be arbitrarily selected by the browser.
- Explicit backend consent before support questions or email-draft requests are sent to Gemini.
- No portfolio context is sent to the support assistant.
- Support API endpoints: POST /api/support/chat, POST /api/support/draft-email and POST /api/support/email.

### Smart Import — extraction drafts (initial integration)

- Private Python / FastAPI extraction service deployed on Google Cloud Run, using Google Gemini.
- Accepts PDF, JPEG, PNG, WebP, CSV and XLSX documents up to 15 MiB.
- Browser sends the document only to authenticated Core API; Core verifies portfolio ownership before invoking the private Cloud Run service.
- Core uses Render-managed OIDC / Google Workload Identity Federation through Application Default Credentials, then obtains a short-lived Cloud Run ID token. A separate shared service token is sent server-to-server; neither credential is exposed to the browser.
- Core verifies the SHA-256 reported by the extraction service against the uploaded bytes.
- Core stores extraction metadata, candidate counts and JSON extraction payload in the owner-scoped smart_import_jobs table.
- The original uploaded file is not retained by Core.
- Users can preview extraction candidates and revisit recent owner/portfolio drafts.
- Extraction drafts are not financial records and do not create positions, investment transactions or cash-ledger entries.
- MIME allowlisting is not malware scanning or deep file-content validation.
- No automatic retention/deletion policy currently exists for extracted JSON drafts.

**Smart Import status:** the initial Core integration, authenticated upload, private service invocation, SHA-256 verification, owner-scoped draft persistence, preview and history are implemented in `main`. The manual Cloud Run deployment workflow was reported successful, but current service readiness/private ingress and deployed end-to-end verification remain to be confirmed. The complete portfolio-import workflow is not complete. Do not submit real financial documents; use synthetic/anonymized fixtures only.

### Observability, testing and delivery

- OpenTelemetry instrumentation for traces and metrics.
- Jaeger for local distributed-trace investigation.
- Prometheus metrics and alert rules.
- Grafana dashboards and Grafana Cloud hosted telemetry.
- HTTP, JDBC and Kafka observations, trace-context propagation and trace/span correlation in application logs.
- Production traces verified end to end in Grafana Cloud.
- JUnit unit and integration tests.
- Testcontainers with PostgreSQL integration tests.
- GitHub Actions CI for backend verification, frontend tests/build and service-specific workflows.
- Docker-based builds and deployments to Render, Google Cloud Run, Neon and Cloudflare Workers.
- Responsive React and TypeScript frontend with localized English, Brazilian Portuguese and French interfaces.
- Financial dashboard, investor and portfolio workflows, account management, transfers, investment operations, fund administration, market-data import center and support.

## Architecture

LedgerFlow uses independently deployable services with separate data ownership and asynchronous Kafka communication.

~~~text
React + TypeScript Frontend
          |
       HTTPS / REST
          |
    LedgerFlow Core ---------------------> Private Smart Import
    Java 25 / Spring Boot                  Python / FastAPI
    - Auth and portfolios                  Cloud Run + Gemini
    - Transactions/accounting              Extraction drafts
    - Funds and tax workflows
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
~~~

### Core owns

- Users, authentication, investors, portfolios, instruments, transactions, cash ledger, positions, valuation, fund administration, tax rules and financial-assistant orchestration.
- Canonical instrument records and portfolio-specific context.
- Local projections of official market prices and economic indicators required for valuation.
- User-scoped extraction drafts created through the Smart Import integration.

### Market Data owns

- External provider integrations and provider-specific access.
- Official CVM catalogue records and provider identifiers.
- External instrument mappings.
- Official market-price and economic-indicator observations.
- Import executions, source provenance, corrections and import audit history.
- Extracted CVM document metadata and candidate operational rules, retaining their source evidence.

### Smart Import owns

- Document extraction and candidate-data generation only.
- Core integration invokes the private service, verifies uploaded-file SHA-256 and stores owner-scoped extraction drafts; original files are not retained by Core.
- Extraction drafts are not financial records. Core remains responsible for deterministic validation, reconciliation, explicit user confirmation and final transactional persistence.

### Data ownership rules

- Each service owns its database; services do not share tables or schemas.
- Core does not call external market-data providers synchronously.
- Market Data publishes versioned domain events through its transactional Outbox.
- Core consumes events idempotently and stores local copies needed for its own business operations.
- AI-generated output does not replace deterministic financial calculations or backend authorization.
- Official catalogues remain in Market Data when they represent external provider datasets; Core onboards only the records required by the user's explicit workflows.

## Detailed roadmap

The roadmap distinguishes completed capabilities from work that is still required. A completed feature should not remain listed as future work; unfinished hardening and broader product capabilities remain explicit below.

### 1. Smart Import — complete the financial import workflow

- [ ] Deterministic normalization of extracted candidates into canonical instruments, transactions, positions and cash movements.
- [ ] Instrument matching against Core and Market Data catalogues, with confidence and provenance.
- [ ] Duplicate detection across previously imported statements and existing portfolio history.
- [ ] Reconciliation of opening/closing balances, positions, quantities, cash and transaction totals.
- [ ] Editable review/correction interface with field-level source evidence and warnings.
- [ ] Explicit user confirmation before creating any financial record.
- [ ] Transactional and idempotent persistence of confirmed imports.
- [ ] Import preview of the resulting position, transaction and cash-ledger changes before confirmation.
- [ ] Support for institution-specific statement layouts and incremental synchronization.
- [ ] Retention/deletion policy for extraction drafts and extracted JSON payloads.
- [ ] Malware scanning and deep file-content validation.
- [ ] Usage metering, quotas, request correlation and cost controls.
- [ ] End-to-end synthetic fixtures for supported document types and institutions.
- [ ] Re-evaluate Gemini plan, data-processing terms and privacy controls before any real financial-document use.

### 2. Portfolio analytics and reporting

- [ ] Historical portfolio performance and time-weighted / money-weighted return calculations.
- [ ] Benchmark comparison and attribution.
- [ ] Volatility, drawdown, risk-adjusted metrics and exposure analysis.
- [ ] Scenario analysis and stress testing.
- [ ] Historical asset allocation and concentration trends.
- [ ] Consolidated multi-currency reporting with explicit FX source, timestamp and conversion methodology.
- [ ] Custom reports, export formats and scheduled reporting.

### 3. Financial accounting, income events and investment lifecycle

- [ ] Complete a unified **Corporate Actions** workflow for listed assets, shared across every portfolio belonging to the same user that holds the affected asset.
- [ ] Support dividends, JCP, share or cash bonuses, subscription rights/offers, stock splits, reverse splits and capital reductions.
- [ ] Store event identification/nickname, reference/announcement information, ex-date, payment/receipt date, principal and quantity multiplier; calculate each portfolio's entitlement from its eligible position and preserve the event's tax treatment.
- [ ] Allocate event effects independently to each eligible portfolio, updating cash, quantities, positions and lot cost basis according to event type.
- [ ] Preserve immutable event history, idempotency, source/evidence, per-portfolio calculations and auditable corrections/reprocessing.
- [ ] Complete fund interest and amortization events, including proceeds and stock bonus handling, with portfolio allocation and cash/position accounting.
- [ ] Complete bond coupon, principal amortization and maturity events. Keep interest PU separate from principal-amortization PU; tax only interest, reduce lot basis by principal amortization, and close the remaining position at maturity.
- [ ] For bond maturity, separate principal from taxable interest in total proceeds. For reinvested coupons, increase lot basis without posting gross cash; preserve withholding as a cash outflow.
- [ ] Complete the external capital-flow and portfolio-transfer workflow: owner-level “Dinheiro Novo” and “Saída Definitiva”, bank transfers with source/destination portfolio context, and direct portfolio-to-portfolio transfers with paired, idempotent cash-ledger entries.
- [ ] Expand reconciliation between investment operations, cash ledger and external broker/custodian statements.
- [ ] Extend accounting and audit reports for corrections, cancellations, reversals and lot reconstruction.
- [ ] Add formal accounting invariants and property-based tests for positions, cash and realized P&L.
- [ ] Expand securities-lending lifecycle, collateral valuation and settlement reconciliation.
- [ ] Complete and test the come-cotas calendar by tax regime, including standardized dates and effective-date transitions.
- [ ] Ensure redemption after a come-cotas event uses the updated accounting/fiscal basis, while redemption before the first event uses acquisition cost; test partial redemptions, snapshots and residual tax differences per lot.
- [ ] Validate all tax regimes, edge cases and effective-date transitions against authoritative legal/tax sources before any real-world use.
- [ ] Add regression fixtures for tax-rule changes and historical recalculation.
- [ ] Expand tax reporting and exportable calculation evidence without replacing professional tax review.

### 4. Market Data coverage and operations

- [ ] Re-run and verify the full CVM fund/class/subclass catalogue import after the streaming ZIP/CSV batching fix; reconcile imported counts and parent-child relationships.
- [ ] Add format-specific parsers for the remaining indexed CVM document datasets (Perfil Mensal, Eventuais, Balancete, Entrega, Extrato and CDA).
- [ ] Enrich quarantine records with human-readable fund, class and subclass names while retaining official registration identifiers for traceability.
- [ ] Run cross-provider regression tests proving that every import adapter reports consistent registered-row counts during execution and after success/failure.
- [ ] Improve provider coverage, source-health monitoring and stale-price detection.
- [ ] Add formal data-quality checks for missing, duplicate, outlier and conflicting observations.
- [ ] Expand quarantine operations with bulk review workflows and operational audit reporting.
- [ ] Implement durable detached processing for large COTAHIST uploads using object storage and a queue/worker, with retry, lease and dead-letter handling.
- [ ] Add replay/reconciliation runbooks for failed Market Data → Kafka → Core deliveries.
- [ ] Add retention and archival policies for raw provider files, import history and source payloads.
- [ ] Expand provider contract tests and reproducible historical fixtures.

### 5. AI assistant and support

- [ ] Expand analytical workflows while keeping all authoritative calculations deterministic and traceable.
- [ ] Add source references and calculation provenance to assistant explanations.
- [ ] Improve tool-level authorization, timeouts, rate limits and observability.
- [ ] Add evaluation datasets for financial question answering, tool selection and refusal behavior.
- [ ] Add configurable model/provider abstraction and documented fallback behavior.
- [ ] Review provider data-processing terms, privacy controls and user consent before expanding real-data use.
- [ ] Add support-email delivery monitoring, retry policy and operational audit trail.

### 6. Security, privacy and institutional capabilities

- [ ] Application-level encryption for selected sensitive fields, including CPF/CNPJ, with managed key lifecycle and rotation.
- [ ] Define retention, deletion, export and data-subject request workflows.
- [ ] Strengthen secret rotation, dependency scanning, threat modeling and security testing.
- [ ] Add organization/workspace administration.
- [ ] Add delegated access, role-based permissions and operational approval workflows.
- [ ] Add organization-level audit trails and separation of duties.
- [ ] Define backup, restore and disaster-recovery procedures and regularly test them.
- [ ] Review rate limiting, abuse prevention and session/device management.

### 7. Reliability, performance and delivery

- [ ] Complete deployed readiness, private-ingress and end-to-end verification for Smart Import.
- [ ] Add a tested rollback procedure tied to the last successfully published version.
- [ ] Load and stress testing for Core APIs, Kafka consumers and Market Data imports.
- [ ] Performance baselines and capacity planning for PostgreSQL and service runtimes.
- [ ] Expand alerting, Alertmanager notification delivery and incident runbooks.
- [ ] Add service-level objectives for API availability, event lag and import completion.
- [ ] Add end-to-end tests across Core, Market Data, Kafka and frontend.
- [ ] Strengthen CI with security scans, migration checks and deployment gates.
- [ ] Document environment provisioning, rollback, recovery and release procedures.

## Engineering principles

- Financial correctness over model-generated assumptions.
- Explicit ownership boundaries and authorization.
- Idempotent processing and auditable changes.
- Deterministic business rules and calculations.
- Immutable history for financial corrections and tax overrides.
- Source evidence and provenance for external data and extracted rules.
- Observable, testable and independently deployable services.
- Never represent an experimental calculation or an unverified integration as production-ready.
