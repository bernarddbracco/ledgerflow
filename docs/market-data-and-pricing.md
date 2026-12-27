# Market data and pricing architecture

## Current implementation status

The instrument catalog and historical price store are implemented. The current public price-write endpoint is a **manual-entry endpoint**; it does not call CVM, B3, Tesouro Direto or ANBIMA. The portfolio projection consumes price-update events, but this is not yet a provider-backed pricing engine.

This distinction is intentional: the platform must never present a manually entered value as an official market quotation.

## Price observation contract

Each price observation carries:

- `instrumentId`: internal instrument identifier.
- `price` and `currency`: decimal value and ISO 4217 currency.
- `source`: source label (the manual API accepts only `MANUAL`).
- `origin`: `MANUAL`, `OFFICIAL_PROVIDER`, `LICENSED_PROVIDER` or `CALCULATED`.
- `priceType`: `CLOSE`, `NAV`, `INDICATIVE`, `BID`, `ASK`, `MODEL` or `MANUAL`.
- `effectiveAt`: market/reference timestamp the price represents.
- `observedAt`: timestamp reported by the provider or capture process.
- `recordedAt`: timestamp persisted by LedgerFlow.
- `providerReference`: external identifier for the provider record, when applicable.
- `methodology`: calculation or valuation methodology, when applicable.
- `manualReason`: mandatory audit explanation for manual entries.

Older price rows remain readable. Their missing provenance fields are interpreted as legacy manual observations; schema additions are nullable to avoid breaking an existing database during rollout.

## Manual price endpoint

`POST /api/instruments/{instrumentId}/prices` is reserved for manual entry. The request must identify `source: MANUAL` and include a non-empty `manualReason` (up to 500 characters). A manual observation is never represented as an official-provider price.

Example:

```json
{
  "price": 25.125,
  "currency": "BRL",
  "source": "MANUAL",
  "effectiveAt": "2026-12-26T20:00:00Z",
  "priceType": "CLOSE",
  "manualReason": "Value transcribed from the investor's broker statement"
}
```

## Provider integration boundaries

Provider-specific HTTP, file-download, authentication, rate-limit and parsing logic belongs in independent adapters. Adapters must normalize external records into the internal observation contract and call the trusted ingestion service. Provider credentials must be stored in environment/secret management, never in source code.

Planned provider responsibilities:

| Provider | Initial use cases | Important constraint |
|---|---|---|
| CVM | Fund registry, daily fund information and published NAV | Monthly ZIPs; current and previous month are republished daily, older months weekly. Supports legacy and CVM 175 class/subclass identifiers. |
| B3 | Listed equities, ETFs, FIIs and exchange-traded fixed income | UMDF supports real-time or 15-minute delayed distribution; contract and entitlement depend on use and market segment. UP2DATA is a contracted EOD/reference-data product. |
| Tesouro Direto / Tesouro Transparente | Daily public-bond prices and rates | The initial adapter reads the official CKAN dataset and imports PU Base Manha (D0) as the mark-to-market observation. Preserve title family, maturity and reference date. |
| ANBIMA | Reference prices and fixed-income curves | Validate data licensing and permitted use before production ingestion. |
| Banco Central | Macroeconomic reference series and FX rates | These are inputs/benchmarks, not a substitute for instrument-specific market prices. |

No provider endpoint, credential, entitlement or refresh cadence should be hard-coded until the official current specification and permitted access method have been verified.

## CVM fund-data source

The first CVM integration target is the public *Informe Diário* dataset, not an undocumented private endpoint. The official catalog exposes monthly ZIP resources through CKAN. Each report contains the fund/class identifier, competence date, quota value (`VL_QUOTA`), net asset value, subscriptions, redemptions and investor count.

The current and previous month are republished daily (Monday through Saturday, around 08:00 Brasília time) to include resubmissions; older months in the rolling twelve-month window are refreshed weekly. Historical archives are also available but are not subject to the same update policy. The dataset is licensed under ODbL, so any derived database/distribution must preserve the applicable attribution and share-alike obligations.

The importer supports both the legacy `CNPJ_FUNDO` layout and the post-Resolução CVM 175 `CNPJ_FUNDO_CLASSE` plus `ID_SUBCLASSE` layout. The reported quota is an administrator-reported NAV, not an exchange-traded quote. The adapter therefore uses `priceType=NAV` and preserves the competence date.

The initial adapter is opt-in through `app.market-data.cvm.enabled` (`MARKET_DATA_CVM_ENABLED`, default `false`). It discovers the two most recent monthly ZIP resources through CKAN metadata and imports only funds already registered in the instrument catalog. Their codes must be `CVM-{normalized CNPJ}` for legacy/fund-class records or `CVM-{normalized CNPJ}-{ID_SUBCLASSE}` for subclass records. This avoids creating tens of thousands of unrelated instruments automatically; fund-name enrichment from the CVM registry is a separate follow-up.

Each resource's `last_modified` timestamp versions the source identifier (for example `CVM_20261221080057`). The importer checks whether the same NAV for the same fund/date already exists under any CVM source version. Unchanged rows are skipped; a changed NAV in a republished monthly file is stored as a new observation, preserving the prior value and allowing downstream position projections to accept the newer event for the same competence date.

## B3 market-data access

B3's Market Data service distributes data through UMDF, with real-time and delayed (15-minute) options and different market segments/depth levels. Access and redistribution are governed by B3's consumption/commercial policies and the relevant agreement; this is not a public unauthenticated API that LedgerFlow can simply call. UP2DATA is a separate contracted end-of-day/reference-data product with configurable delivery formats and access methods.

Before implementing a B3 adapter, LedgerFlow must have a legitimate entitlement for the intended use (internal use versus customer display/redistribution), the exact product/segment, delivery format, and historical-data rights. Until then, the B3 provider remains an integration port/design target only; no scraping or unofficial quote source will be represented as B3 data.

## Tesouro Direto adapter

The first provider adapter is implemented behind the opt-in property `app.market-data.treasury-direct.enabled` (environment variable `MARKET_DATA_TREASURY_DIRECT_ENABLED`, default `false`). It discovers the CSV resource through the official CKAN `package_show` metadata endpoint instead of hard-coding a temporary resource URL.

The parser validates all eight documented columns, supports semicolon-delimited quoted fields, UTF-8 BOM, Brazilian decimal notation and `DD/MM/YYYY` dates. It selects only the most recent `Data Base` in the downloaded file. Instrument codes are generated deterministically from title family and maturity (for example, `TD-IPCA-20350515`), so subsequent daily imports resolve to the same instrument.

For each supported title/maturity, the adapter imports `PU Base Manha` as `MARK_TO_MARKET`, with origin `OFFICIAL_PROVIDER`, source `TESOURO_DIRETO`, reference date and observation timestamp. This is the D0 reference PU described by the Treasury's metadata as the value used to mark existing Tesouro Direto holdings. The purchase and redemption PUs and their rates are parsed but are not yet stored as separate quote types. Duplicate observations are idempotently skipped. Unsupported title families and non-positive/missing base prices are skipped and counted.

The scheduled import runs at 09:00 America/Sao_Paulo on weekdays when enabled. Failures are logged and do not delete or overwrite existing history. The scheduler is deliberately disabled by default until the operator enables it in the target environment.

## Pricing policy

1. Store raw provider observations before applying valuation logic.
2. Keep source observations immutable; corrections arrive as new observations or explicit supersession records.
3. Do not silently substitute stale prices. Expose reference time and freshness to consumers.
4. Keep market quotations, administrator NAVs, indicative reference prices and model-derived values distinct.
5. Use instrument-specific valuation policies. Fixed-income mark-to-market requires cash-flow schedules, indexers, calendars, day-count conventions and market curves; multiplying quantity by an arbitrary manually entered price is not a complete valuation model.
6. Manual overrides require a reason and remain identifiable in API responses and domain events.
7. Preserve the source and methodology in every `market.price.updated` event so downstream projections can explain their valuation inputs.

## Next implementation steps

1. Store Tesouro Direto purchase/redemption prices and yield observations as separate quote types when their downstream use is defined.
2. Add instrument identifiers and provider mapping (ticker, ISIN, CVM fund code and provider-specific keys) rather than relying only on generated display codes.
3. Implement CVM fund-data ingestion and its publication/republication/freshness rules.
4. Add a B3 adapter only after access rights and the API/product contract are confirmed.
5. Build fixed-income valuation policies and curve storage separately from market-data ingestion.
6. Add monitoring for import lag, rejected records, duplicates, stale observations and provider outages.
