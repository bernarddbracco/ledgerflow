# Market data imports

## Existing providers

The CVM NAV scheduler imports fund NAVs for registered instruments whose codes
match the CVM class CNPJ and, when present, subclass identifier. A separate catalog
scheduler creates missing active classes and subclasses from the public CVM
registration archive. Existing instrument metadata is left unchanged. Legacy
fund-only records are outside this initial catalog importer. The Treasury scheduler resolves titles from the
Treasury Transparency dataset and imports their mark-to-market prices.

Both schedulers are conditional on their respective `app.market-data.cvm.enabled`
and `app.market-data.treasury-direct.enabled` properties. Confirm deployment
configuration and provider availability before enabling them.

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
