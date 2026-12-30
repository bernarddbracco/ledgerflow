# Market data imports

## Existing providers

The CVM NAV scheduler imports observations for registered instruments. The full
CVM fund/class/subclass registration archive is stored in the Market Data service;
it is not bulk-created as Core instruments. The Core catalog receives a fund only
when a user searches the CVM catalogue and explicitly selects an active record with
a valid CNPJ. The Treasury scheduler resolves titles from the Treasury Transparency
dataset and imports their mark-to-market prices.

The legacy Core bulk-catalog scheduler is disabled by default and must remain
disabled. Market Data catalogue synchronization and Core instrument onboarding
are separate operations.

## Automatic Tesouro Direto schedule

The production import is orchestrated by the GitHub Actions workflow
`.github/workflows/market-data-imports.yml`, scheduled for 09:07
America/Sao_Paulo on weekdays. It calls the Market Data service's authenticated
`POST /api/imports/tesouro-direto` endpoint. The repository secrets
`MARKET_DATA_BASE_URL` and `MARKET_DATA_IMPORT_TOKEN` must point to the
intended production service and its matching import token.

The in-process Market Data scheduler is intentionally disabled in the Cloud Run
deployment because the service can scale to zero. Do not enable both scheduling
mechanisms; the external workflow is the single production scheduler.

Catalog scheduling is separately opt-in through
`MARKET_DATA_CVM_CATALOG_ENABLED=true`. The default schedule is Tuesday through
Saturday at 08:30 America/Sao_Paulo, configurable with `CVM_CATALOG_CRON`.
The catalog currently uses the existing shared instrument table. Review the
planned personal/universal instrument migration before enabling it in production.

- [CVM fund datasets](https://dados.cvm.gov.br/dataset/fi-cad)
- [Treasury prices and rates](https://www.tesourodireto.com.br/produtos/dados-sobre-titulos/historico-de-precos-e-taxas)

## B3

The COTAHIST importer accepts an authorized local file and imports unit BRL
cash-market last trades for existing active instruments with matching code and
ISIN. It does not download files or create instruments. A scheduled import is
disabled by default. Enable it only after confirming rights to use the file and
its data in the application.

```properties
app.market-data.b3.file-enabled=true
app.market-data.b3.file-path=/path/to/authorized/COTAHIST.TXT
app.market-data.b3.cron=0 30 19 * * MON-FRI
```

The file must be supplied separately in ISO-8859-1 encoding. The schedule uses
America/Sao_Paulo. Repeated prices may be reported as duplicates. A correction
to an existing daily price requires the application's correction workflow.
The [B3 historical quotes page](https://www.b3.com.br/pt_br/market-data-e-indices/servicos-de-dados/market-data/historico/mercado-a-vista/cotacoes-historicas/)
expressly prohibits automated collection from that page. Obtain an authorized
feed or file distribution before connecting a scheduled importer.

The parser follows the [COTAHIST layout](https://www.b3.com.br/data/files/33/67/B9/50/D84057102C784E47AC094EA8/SeriesHistoricas_Layout.pdf).
Its last-price field represents the last trade and is not a guaranteed closing
auction price. Instrument identity resolution and persistence remain separate steps.


## CVM catalogue search and on-demand onboarding

Market Data exposes an authenticated search endpoint:

- `GET /api/catalog/cvm/funds?q={name-or-cnpj}&limit=30`
- Header: `X-Market-Data-Import-Token`

The Core API proxies this endpoint to the authenticated frontend at
`GET /api/market-data/cvm/funds?q={name-or-cnpj}`. The integration token stays
server-side and is never sent to the browser.

When a user selects a result, the frontend calls
`POST /api/market-data/cvm/funds/onboard` with the selected CNPJ, record type,
and official CVM record identifier. Core rechecks the selection against Market
Data, rejects inactive records and records without a valid 14-digit CNPJ, and
creates or reuses the instrument by CNPJ. A unique database index prevents
duplicate onboarding. The full CVM catalogue remains exclusively in Market Data;
the Core catalogue contains only records selected by users.

The Core migration `20261230-049-cvm-fund-instrument-cnpj` adds the official CNPJ
field to instruments. Apply it through the normal Liquibase deployment process;
do not execute it manually in production.
