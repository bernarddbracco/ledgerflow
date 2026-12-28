# Frontend internationalization inventory

## Target locales

| Locale | Display name | Role |
|---|---|---|
| `en` | English | Initial default locale |
| `pt-BR` | Português (Brasil) | Brazilian Portuguese |
| `fr-FR` | Français | French |

The selected language is a presentation preference. It must not change a portfolio's country, an instrument's currency, an account's currency, market identifiers, or financial calculations.

## Source-of-truth inventory

The following inventory records the localization scope and the areas covered by the current implementation.

| Area | Current source | Strings and content to externalize |
|---|---|---|
| App shell and navigation | `frontend/src/App.tsx` | Product labels, navigation, page titles, breadcrumbs, profile/admin labels, loading states, API connection state, global success/error banners, empty states, buttons, confirmations and accessible labels |
| Authentication | `frontend/src/App.tsx` | Login, registration, email verification, resend verification, forgot/reset password, Google sign-in, field labels, placeholders, validation, password visibility, success/error feedback |
| Dashboard | `frontend/src/App.tsx` | KPI titles/descriptions, balance summaries, account/transaction summaries, chart titles, legends, date ranges, tooltips, no-data/loading/error states |
| Accounts | `frontend/src/App.tsx` | Account creation/editing, institution selector, account types, currency, balance, account status, validation and API errors |
| Transfers | `frontend/src/components/Transfers.tsx` | Source/destination accounts, amount, transfer confirmation, idempotency/replay feedback, insufficient funds, validation, pending/success/failure states |
| Portfolio workspace and tabs | `frontend/src/components/PortfolioWorkspace.tsx` | Tab names, headings, descriptions, action buttons, filters, search, table headers, status labels, empty/loading states and shared dialogs |
| Investors | `frontend/src/components/PortfolioWorkspace.tsx` | Individual/institutional investor forms, document types, contact details, archive/reactivation, validation and audit labels |
| Portfolios | `frontend/src/components/PortfolioWorkspace.tsx` | Portfolio name/description, base currency, country, investor association, lifecycle status, creation/edit/archive flows |
| Instrument catalog | `frontend/src/components/PortfolioWorkspace.tsx` | Asset classes, instrument search, code/name/ISIN/issuer/exchange labels, personal names, status, create/edit/remove actions |
| Bond master and coupon schedule | `frontend/src/components/BondCatalogForm.tsx` | Bond identity, contractual terms, indexers, rate units, issue/accrual/maturity dates, coupon frequency, yield/day-count conventions, amortization, business-day conventions, schedule generation/review, adjusted dates, audit history, validation and errors |
| Reference indices | `frontend/src/components/ReferenceIndices.tsx` | CDI/IPCA/CPI labels and descriptions, observations, dates, source/import status, filters, empty/error/loading states |
| Investment transactions and positions | `frontend/src/components/PortfolioWorkspace.tsx` | Buy/sell flows, asset selection, quantity, price, fees, trade/settlement dates, revisions, short-sale confirmation, positions, realized/unrealized results and validation |
| Cash ledger and settlement | `frontend/src/components/PortfolioWorkspace.tsx` | Cash movements, entry types, debit/credit, settlement status, account association, transaction references and audit details |
| Valuation and analytics | `frontend/src/components/PortfolioWorkspace.tsx` | Market value, cost basis, P&L, returns, valuation dates, portfolio/instrument summaries, charts, periods, metric explanations and no-data states |
| Shared formatting and utilities | `frontend/src/App.tsx`, `frontend/src/components/PortfolioWorkspace.tsx`, other components | Dates, date-times, numbers, percentages, currency, compact numbers, pluralization, relative time, and localized validation text |
| Shared controls and accessibility | All React components | Button text, tooltips, placeholders, `aria-label`, `title`, `alt`, screen-reader-only labels, dialog descriptions, keyboard hints and confirmation text |

## Translation rules

1. Use stable translation keys; do not use English display text as the key.
2. Keep API payloads, database values, enum constants, event names, identifiers, and URLs language-neutral. Translate only their display labels.
3. Use explicit display maps for enums such as asset class, transaction side, account type, investor type, bond indexer, day-count convention, amortization type, coupon frequency, business-day convention, and status.
4. Preserve financial meaning across locales. Translate labels and explanations, never change the underlying amount, rate, date, convention, or calculation.
5. Use `Intl.NumberFormat`, `Intl.DateTimeFormat`, and `Intl.RelativeTimeFormat` with the active locale. Pass the actual currency code to currency formatting; never infer currency from language.
6. Use plural-aware messages and interpolation for counts, dates, amounts, instrument names, and API-provided parameters.
7. Avoid translating free-form server messages on the client. Prefer stable backend error codes plus parameters, then map those codes to localized messages. Until that contract exists, retain a safe generic localized fallback and log the technical detail separately.
8. Keep provider/source names, legal entity names, ticker symbols, ISINs, identifiers, and user-entered content unchanged unless a product-specific display name is explicitly maintained.
9. Support long French and Portuguese labels with wrapping and responsive layouts; do not rely on fixed-width labels or concatenated sentence fragments.
10. Every new user-visible string must be added to all three locale catalogs in the same change.

## Proposed implementation structure

```text
frontend/src/i18n/
  index.ts
  locales/
    en.json
    pt-BR.json
    fr-FR.json
```

Recommended libraries: `i18next` and `react-i18next`. Initialize the locale before rendering the app, provide a language selector in the application shell, and persist the selected preference in browser storage initially. A future account preference can synchronize it across devices.

Organize keys by feature namespace rather than by component line number, for example `common.save`, `navigation.portfolios`, `auth.signIn.title`, `bonds.fields.issueDate`, `bonds.schedule.generate`, and `errors.network.unreachable`.

## Backend and API work required

- Add stable machine-readable error identifiers to API error responses, preserving HTTP status and field-level validation details.
- Define a catalog for validation and domain errors used by authentication, accounts, transfers, portfolios, investors, instruments, bonds, transactions, market data, and cash ledger.
- Keep server logs and traces technical and language-neutral.
- Do not localize enum values or request/response field names.
- For validation, return field identifiers and error codes so the frontend can render localized field messages.

## Quality and completion checklist

- All visible copy, including empty states, table headings, chart labels, modals, notifications, tooltips and accessibility text, is externalized.
- English, Brazilian Portuguese and French catalogs have identical key coverage.
- No missing-key fallback is triggered during a full walkthrough of every module.
- Date, number, percentage and currency formatting is verified for all three locales.
- Test long French strings, plural forms, accented characters, keyboard navigation, responsive layouts and screen readers.
- Test auth flows and all create/edit/delete/confirm flows in each locale.
- Verify that switching language does not alter portfolio country, base currency, account currency, instrument currency, API payloads or financial calculations.

## Implementation status

- English is the default. The language selector on the sign-in screen and in the application header supports English, Brazilian Portuguese and French.
- The preference is stored in the browser and updates the document language. Locale-aware number, currency and date formatting uses the selected locale.
- The internal React locale store uses English phrases as keys and matching Portuguese and French dictionaries. Identifiers, user content, currencies and financial calculations remain unchanged.
- Navigation, authentication, dashboard, accounts, transfers, portfolio forms, bond schedules, cash movements and index observations have localized labels and local feedback.
- Run `npm test` and `npm run build` from `frontend`. CI checks catalog parity, interpolation, literal translation keys, locale persistence and representative component rendering.

## Remaining work

- API responses can still contain free-form server messages. Introduce stable error codes and parameters before translating all server-side errors.
- Perform an interactive walkthrough of each module in all three languages, including long labels, keyboard navigation and responsive layouts.
- Expand browser-level tests to cover complete create, edit and confirmation flows and locale changes during active forms.
