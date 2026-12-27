# Market data imports

## Existing providers

The CVM scheduler imports fund NAVs for already registered instruments whose codes
match the CVM class CNPJ and, when present, subclass identifier. It does not create
the fund catalog automatically. The Treasury scheduler resolves titles from the
Treasury Transparency dataset and imports their mark-to-market prices.

Both schedulers are conditional on their respective `app.market-data.cvm.enabled`
and `app.market-data.treasury-direct.enabled` properties. Confirm deployment
configuration and provider availability before enabling them.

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
