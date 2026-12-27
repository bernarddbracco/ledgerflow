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
| CVM | Fund registry, daily fund information and published NAV | Published fund data is not intraday exchange quotation. Respect file layouts and publication dates. |
| B3 | Listed equities, ETFs, FIIs and exchange-traded fixed income | Market-data redistribution and API access may require a commercial agreement and entitlement. |
| Tesouro Direto / Tesouro Transparente | Daily public-bond prices and rates | Preserve reference date, title type, maturity and the meaning of buy/sell prices. |
| ANBIMA | Reference prices and fixed-income curves | Validate data licensing and permitted use before production ingestion. |
| Banco Central | Macroeconomic reference series and FX rates | These are inputs/benchmarks, not a substitute for instrument-specific market prices. |

No provider endpoint, credential, entitlement or refresh cadence should be hard-coded until the official current specification and permitted access method have been verified.

## Pricing policy

1. Store raw provider observations before applying valuation logic.
2. Keep source observations immutable; corrections arrive as new observations or explicit supersession records.
3. Do not silently substitute stale prices. Expose reference time and freshness to consumers.
4. Keep market quotations, administrator NAVs, indicative reference prices and model-derived values distinct.
5. Use instrument-specific valuation policies. Fixed-income mark-to-market requires cash-flow schedules, indexers, calendars, day-count conventions and market curves; multiplying quantity by an arbitrary manually entered price is not a complete valuation model.
6. Manual overrides require a reason and remain identifiable in API responses and domain events.
7. Preserve the source and methodology in every `market.price.updated` event so downstream projections can explain their valuation inputs.

## Next implementation steps

1. Add instrument identifiers and provider mapping (ticker, ISIN, CVM fund code, Tesouro title identifier and provider-specific keys).
2. Implement a file-based Tesouro Direto/Tesouro Transparente adapter after validating the current official data format.
3. Implement CVM fund-data ingestion and its publication/freshness rules.
4. Add B3 adapter only after access rights and API/product contract are confirmed.
5. Build fixed-income valuation policies and curve storage separately from market-data ingestion.
6. Add monitoring for import lag, rejected records, duplicates, stale observations and provider outages.
