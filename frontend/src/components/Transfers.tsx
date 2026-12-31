
import { useEffect, useState, type FormEvent } from 'react'
import { limitDecimalPlaces } from '../numberInput'
import {
  ArrowDownUp,
  AlertCircle,
  CheckCircle2
} from 'lucide-react'
import { apiFetch } from '../api'
import { useI18n } from '../i18n'

interface Account {
  id: string
  accountNumber: string
  accountHolder: string
  balance: number
  currency: string
  institutionName: string
  createdAt: string
}

interface Portfolio { id: string; name: string; baseCurrency: string; status: 'ACTIVE' | 'ARCHIVED' }

interface TransfersProps {
  accounts: Account[]
  apiBaseUrl: string
  onTransferSuccess: () => Promise<void>
}

export default function Transfers({
  accounts,
  apiBaseUrl,
  onTransferSuccess,
}: TransfersProps) {
  const { t } = useI18n()
  const [portfolios, setPortfolios] = useState<Portfolio[]>([])
  const pendingTransferStorageKey = 'ledgerflow.pending-transfer.v1'
  const [pendingRequest, setPendingRequest] = useState<{ key: string; payload: string } | null>(() => {
    try {
      const stored = sessionStorage.getItem(pendingTransferStorageKey)
      if (!stored) return null

      const parsed = JSON.parse(stored) as { key?: string; payload?: string }
      if (!parsed.key || !parsed.payload) return null

      const payload = JSON.parse(parsed.payload) as {
        sourceAccountId?: string
        destinationAccountId?: string
        amount?: number
        sourcePortfolioId?: string
        destinationPortfolioId?: string
      }
      if (
        typeof payload.sourceAccountId !== 'string' ||
        typeof payload.destinationAccountId !== 'string' ||
        typeof payload.amount !== 'number' ||
        typeof payload.sourcePortfolioId !== 'string' ||
        typeof payload.destinationPortfolioId !== 'string'
      ) return null

      return { key: parsed.key, payload: parsed.payload }
    } catch {
      try {
        sessionStorage.removeItem(pendingTransferStorageKey)
      } catch {
        // Ignore storage cleanup errors.
      }
      return null
    }
  })
  const [isRecoveredRequest, setIsRecoveredRequest] = useState(Boolean(pendingRequest))
  const [sourcePortfolioId, setSourcePortfolioId] = useState(() => pendingRequest
    ? (JSON.parse(pendingRequest.payload) as { sourcePortfolioId: string }).sourcePortfolioId : '')
  const [destinationPortfolioId, setDestinationPortfolioId] = useState(() => pendingRequest
    ? (JSON.parse(pendingRequest.payload) as { destinationPortfolioId: string }).destinationPortfolioId : '')
  useEffect(() => {
    let active = true
    apiFetch(`${apiBaseUrl}/api/portfolios`).then(async response => {
      if (!response.ok) throw new Error(t('Unable to load portfolios for transfer.'))
      const data = await response.json() as Portfolio[]
      if (active) setPortfolios(data.filter(portfolio => portfolio.status === 'ACTIVE'))
    }).catch(err => { if (active) setError(err instanceof Error ? t(err.message) : t('Unable to load portfolios for transfer.')) })
    return () => { active = false }
  }, [apiBaseUrl])

  const [sourceAccountId, setSourceAccountId] = useState(() => {
    if (!pendingRequest) return ''
    return (JSON.parse(pendingRequest.payload) as { sourceAccountId: string }).sourceAccountId
  })
  const [destinationAccountId, setDestinationAccountId] = useState(() => {
    if (!pendingRequest) return ''
    return (JSON.parse(pendingRequest.payload) as { destinationAccountId: string }).destinationAccountId
  })
  const [amount, setAmount] = useState(() => {
    if (!pendingRequest) return ''
    return String((JSON.parse(pendingRequest.payload) as { amount: number }).amount)
  })
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const [portfolioTransferSourceId, setPortfolioTransferSourceId] = useState('')
  const [portfolioTransferDestinationId, setPortfolioTransferDestinationId] = useState('')
  const [portfolioTransferDate, setPortfolioTransferDate] = useState(() => new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(new Date()))
  const [portfolioTransferCurrency, setPortfolioTransferCurrency] = useState('BRL')
  const [portfolioTransferAmount, setPortfolioTransferAmount] = useState('')
  const [portfolioTransferDescription, setPortfolioTransferDescription] = useState('')
  const [portfolioTransferReason, setPortfolioTransferReason] = useState('')
  const [portfolioTransferKey, setPortfolioTransferKey] = useState('')
  const [portfolioTransferError, setPortfolioTransferError] = useState('')
  const [portfolioTransferSuccess, setPortfolioTransferSuccess] = useState('')

  const sourcePortfolio = portfolios.find(portfolio => portfolio.id === sourcePortfolioId)
  const destinationPortfolio = portfolios.find(portfolio => portfolio.id === destinationPortfolioId)

  const sourceAccount = accounts.find(
    account => account.id === sourceAccountId,
  )

  const destinationAccount = accounts.find(
    account => account.id === destinationAccountId,
  )

  async function handlePortfolioTransfer(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPortfolioTransferError('')
    setPortfolioTransferSuccess('')
    const source = portfolios.find(item => item.id === portfolioTransferSourceId)
    const destination = portfolios.find(item => item.id === portfolioTransferDestinationId)
    if (!source || !destination || source.id === destination.id) {
      setPortfolioTransferError(t('Select two different portfolios.'))
      return
    }
    if (source.baseCurrency !== destination.baseCurrency) {
      setPortfolioTransferError(t('Transfers between portfolios with different base currencies are not supported.'))
      return
    }
    if (!/^\\d+(\\.\\d{1,2})?$/.test(portfolioTransferAmount) || Number(portfolioTransferAmount) <= 0) {
      setPortfolioTransferError(t('Enter a valid transfer amount with up to two decimal places.'))
      return
    }
    const key = portfolioTransferKey || crypto.randomUUID()
    setPortfolioTransferKey(key)
    setLoading(true)
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/portfolio-transfers`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key },
        body: JSON.stringify({
          sourcePortfolioId: source.id,
          destinationPortfolioId: destination.id,
          effectiveDate: portfolioTransferDate,
          currency: portfolioTransferCurrency,
          amount: Number(portfolioTransferAmount),
          description: portfolioTransferDescription,
          reason: portfolioTransferReason,
        }),
      })
      if (!response.ok) {
        if (response.status >= 400 && response.status < 500) setPortfolioTransferKey('')
        let message = `Unable to complete portfolio transfer: HTTP ${response.status}`
        try { const body = await response.json() as { message?: string }; if (body.message) message = body.message } catch { /* Keep HTTP message. */ }
        throw new Error(message)
      }
      setPortfolioTransferSuccess(t(response.status === 200 ? 'This portfolio transfer had already been completed.' : 'Portfolio transfer completed. Both cash ledgers were updated.'))
      setPortfolioTransferAmount('')
      setPortfolioTransferDescription('')
      setPortfolioTransferReason('')
      setPortfolioTransferKey('')
    } catch (err) {
      setPortfolioTransferError(err instanceof Error ? t(err.message) : t('Unable to complete portfolio transfer.'))
    } finally {
      setLoading(false)
    }
  }

  async function handleTransfer(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()

    setError('')
    setSuccess('')

    if (!sourcePortfolioId || !destinationPortfolioId) {
      setError(t("Please select both source and destination portfolios so the cash ledger can reflect the transfer."))
      return
    }

    if (!sourceAccountId || !destinationAccountId) {
      setError(t("Please select both accounts."))
      return
    }

    if (sourceAccount && destinationAccount && sourceAccount.currency !== destinationAccount.currency) {
      setError(t("Transfers between different currencies are not supported."))
      return
    }

    if (sourceAccountId === destinationAccountId) {
      setError(t('Source and destination accounts must be different.'))
      return
    }

    if (!/^\d+(\.\d{1,2})?$/.test(amount)) {
      setError(t("Enter a valid amount with up to two decimal places."))
      return
    }

    const transferAmount = Number(amount)

    if (!Number.isFinite(transferAmount) || transferAmount <= 0) {
      setError(t("Transfer amount must be greater than zero."))
      return
    }

    if (!sourceAccount || (!pendingRequest && transferAmount > sourceAccount.balance)) {
      setError(t("Insufficient funds."))
      return
    }

    const payload = { sourceAccountId, destinationAccountId, sourcePortfolioId, destinationPortfolioId, amount: transferAmount }
    const serializedPayload = JSON.stringify(payload)

    // An uncertain operation must be retried with its original payload and key.
    if (pendingRequest && pendingRequest.payload !== serializedPayload) {
      setError(t("A previous transfer may still be processing. Retry the restored transfer before starting another one."))
      return
    }

    const request = pendingRequest ?? {
      key: crypto.randomUUID(),
      payload: serializedPayload,
    }
    setPendingRequest(request)
    setIsRecoveredRequest(false)
    setLoading(true)

    try {
      // Persist before sending so a refresh or network timeout cannot lose the key.
      sessionStorage.setItem(pendingTransferStorageKey, JSON.stringify(request))
    } catch {
      // The in-memory request still protects retries until this component is closed.
    }

    try {
      const response = await apiFetch(`${apiBaseUrl}/api/transfers`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': request.key,
        },
        body: serializedPayload,
      })

      if (!response.ok) {
        let message = `Unable to complete transfer: HTTP ${response.status}`

        try {
          const errorBody = await response.json()
          if (errorBody.message) {
            message = errorBody.message
          }
        } catch {
          // Keep the HTTP status message.
        }

        // A 4xx response means the API rejected the request without completing it.
        // Keep the key for 5xx responses because the commit outcome may be uncertain.
        if (response.status >= 400 && response.status < 500) {
          setPendingRequest(null)
          try {
            sessionStorage.removeItem(pendingTransferStorageKey)
          } catch {
            // Ignore storage cleanup errors.
          }
        }

        throw new Error(message)
      }

      setPendingRequest(null)
      setIsRecoveredRequest(false)
      try {
        sessionStorage.removeItem(pendingTransferStorageKey)
      } catch {
        // The transfer is already confirmed; storage cleanup must not report it as failed.
      }
      setSuccess(
        response.status === 200
          ? 'This transfer had already been completed. No additional funds were moved.'
          : 'Transfer completed successfully!',
      )
      setSourceAccountId('')
      setDestinationAccountId('')
      setAmount('')
      setSourcePortfolioId('')
      setDestinationPortfolioId('')

      try {
        await onTransferSuccess()
      } catch {
        setSuccess(
          t('Transfer completed, but account balances could not be refreshed. Reload the page.'),
        )
      }
    } catch (err) {
      setIsRecoveredRequest(true)
      setError(
        err instanceof Error ? t(err.message)
          : 'An unexpected error occurred.',
      )
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-2xl font-bold text-slate-900">{t("Transfers")}</h2>
        <p className="mt-1 text-sm text-slate-500">{t("Move funds securely between LedgerFlow accounts.")}</p>
      </div>

      <div className="grid grid-cols-1 gap-6 xl:grid-cols-3">
        <section className="rounded-2xl border border-slate-200 bg-white p-6 xl:col-span-2">
          <div className="mb-6 flex items-center gap-3">
            <div className="rounded-xl bg-blue-50 p-3 text-blue-600">
              <ArrowDownUp size={24} />
            </div>
            <div>
              <h3 className="text-lg font-bold">{t("New Transfer")}</h3>
              <p className="text-sm text-slate-500">{t("Select the accounts and enter the amount.")}</p>
            </div>
          </div>

          <form onSubmit={handleTransfer} className="space-y-5">
            <div className="grid gap-4 sm:grid-cols-2">
              <div><label htmlFor="sourcePortfolio" className="mb-2 block text-sm font-semibold text-slate-700">{t("From portfolio")}</label><select id="sourcePortfolio" value={sourcePortfolioId} onChange={event => setSourcePortfolioId(event.target.value)} disabled={Boolean(pendingRequest) || loading} required className="w-full rounded-xl border border-slate-300 bg-white px-4 py-3 text-sm"><option value="">{t("Select source portfolio")}</option>{portfolios.map(portfolio => <option key={portfolio.id} value={portfolio.id}>{portfolio.name} · {portfolio.baseCurrency}</option>)}</select></div>
              <div><label htmlFor="destinationPortfolio" className="mb-2 block text-sm font-semibold text-slate-700">{t("To portfolio")}</label><select id="destinationPortfolio" value={destinationPortfolioId} onChange={event => setDestinationPortfolioId(event.target.value)} disabled={Boolean(pendingRequest) || loading} required className="w-full rounded-xl border border-slate-300 bg-white px-4 py-3 text-sm"><option value="">{t("Select destination portfolio")}</option>{portfolios.map(portfolio => <option key={portfolio.id} value={portfolio.id}>{portfolio.name} · {portfolio.baseCurrency}</option>)}</select></div>
            </div>
            <p className="text-xs text-slate-500">{t("Both portfolio cash ledgers will receive linked debit and credit movements. Transfers are not income or expenses.")}</p>
            <div>
              <label
                htmlFor="sourceAccount"
                className="mb-2 block text-sm font-semibold text-slate-700"
              >{t("From account")}</label>
              <select
                id="sourceAccount"
                value={sourceAccountId}
                onChange={event => setSourceAccountId(event.target.value)}
                disabled={Boolean(pendingRequest) || loading}
                required
                className="w-full rounded-xl border border-slate-300 bg-white px-4 py-3 text-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
              >
                <option value="">{t("Select source account")}</option>
                {accounts.map(account => (
                  <option key={account.id} value={account.id}>
                    {account.accountHolder} — {account.accountNumber} · {account.currency}
                  </option>
                ))}
              </select>

              {sourceAccount && (
                <p className="mt-2 text-xs text-slate-500">{t("Available balance:")} {sourceAccount.balance.toFixed(2)} {sourceAccount.currency}
                </p>
              )}
            </div>

            <div className="flex justify-center">
              <div className="rounded-full bg-slate-100 p-2 text-slate-500">
                <ArrowDownUp size={18} />
              </div>
            </div>

            <div>
              <label
                htmlFor="destinationAccount"
                className="mb-2 block text-sm font-semibold text-slate-700"
              >{t("To account")}</label>
              <select
                id="destinationAccount"
                value={destinationAccountId}
                onChange={event =>
                  setDestinationAccountId(event.target.value)
                }
                disabled={Boolean(pendingRequest) || loading}
                required
                className="w-full rounded-xl border border-slate-300 bg-white px-4 py-3 text-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
              >
                <option value="">{t("Select destination account")}</option>
                {accounts
                  .filter(account => account.id !== sourceAccountId && (!sourceAccount || account.currency === sourceAccount.currency))
                  .map(account => (
                    <option key={account.id} value={account.id}>
                      {account.accountHolder} — {account.accountNumber}
                    </option>
                  ))}
              </select>
            </div>

            <div>
              <label
                htmlFor="transferAmount"
                className="mb-2 block text-sm font-semibold text-slate-700"
              >{t("Transfer amount")}</label>
              <input
                id="transferAmount"
                type="number"
                min="0.01"
                step="0.01"
                value={amount}
                onChange={event => setAmount(limitDecimalPlaces(event.target.value))}
                disabled={Boolean(pendingRequest) || loading}
                required
                placeholder="0.00"
                className="w-full rounded-xl border border-slate-300 px-4 py-3 text-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
              />
            </div>

            {error && (
              <div className="flex items-start gap-2 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
                <AlertCircle size={19} className="mt-0.5 shrink-0" />
                <span>{t(error)}</span>
              </div>
            )}

            {pendingRequest && isRecoveredRequest && (
              <div className="flex items-start gap-2 rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-800">
                <AlertCircle size={19} className="mt-0.5 shrink-0" />
                <span>{t("A previous transfer has an uncertain result. Its original details and idempotency key have been restored. Retry this same transfer to safely confirm the result; the form is locked to prevent a different transfer.")}</span>
              </div>
            )}

            {success && (
              <div className="flex items-start gap-2 rounded-xl border border-green-200 bg-green-50 p-4 text-sm text-green-700">
                <CheckCircle2 size={19} className="mt-0.5 shrink-0" />
                <span>{t(success)}</span>
              </div>
            )}

            <button
              type="submit"
              disabled={loading || accounts.length < 2 || portfolios.length === 0}
              className="flex w-full items-center justify-center gap-2 rounded-xl bg-blue-600 px-5 py-3 font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50"
            >
              <ArrowDownUp size={18} />
              {loading
                ? t("Processing transfer...")
                : pendingRequest
                  ? t("Retry Pending Transfer")
                  : t("Submit Transfer")}
            </button>

            {portfolios.length === 0 && <p className="text-center text-sm text-amber-700">{t("Create an active portfolio before making a bank transfer.")}</p>}
            {accounts.length < 2 && (
              <p className="text-center text-sm text-amber-700">{t("At least two accounts are required to make a transfer.")}</p>
            )}
          </form>
        </section>

        <aside className="h-fit rounded-2xl bg-slate-950 p-6 text-white">
          <h3 className="font-semibold">{t("Transfer Summary")}</h3>
          <p className="mt-1 text-sm text-slate-400">{t("Review the operation before submitting.")}</p>

          <div className="my-6 space-y-5">
            <div>
              <p className="text-xs uppercase tracking-wide text-slate-500">{t("Source")}</p>
              <p className="mt-1 font-medium">
                {sourceAccount?.accountHolder ?? t("Not selected")} · {sourcePortfolio?.name ?? t("No portfolio")}
              </p>
            </div>

            <div>
              <p className="text-xs uppercase tracking-wide text-slate-500">{t("Destination")}</p>
              <p className="mt-1 font-medium">
                {destinationAccount?.accountHolder ?? t("Not selected")} · {destinationPortfolio?.name ?? t("No portfolio")}
              </p>
            </div>

            <div className="border-t border-slate-800 pt-5">
              <p className="text-xs uppercase tracking-wide text-slate-500">{t("Amount")}</p>
              <p className="mt-1 text-2xl font-bold">
                {amount ? Number(amount).toFixed(2) : '0.00'}
              </p>
            </div>
          </div>

          <div className="rounded-xl bg-slate-900 p-4">
            <div className="flex items-center gap-2 text-sm text-slate-300">
              <CheckCircle2 size={17} className="text-green-400" />{t("Server-side balance validation")}</div>
            <div className="mt-3 flex items-center gap-2 text-sm text-slate-300">
              <CheckCircle2 size={17} className="text-green-400" />{t("Atomic database transaction")}</div>
            <div className="mt-3 flex items-center gap-2 text-sm text-slate-300">
              <CheckCircle2 size={17} className="text-green-400" />{t("Account locking")}</div>
            <div className="mt-3 flex items-center gap-2 text-sm text-slate-300">
              <CheckCircle2 size={17} className="text-green-400" />{t("Idempotency protection against duplicate requests")}</div>
          </div>

          <p className="mt-5 text-xs leading-relaxed text-slate-500">{t("The backend is responsible for validating and executing the transfer. The frontend never changes account balances directly.")}</p>
        </aside>
      </div>

      <section className="rounded-2xl border border-slate-200 bg-white p-6">
        <div className="mb-5">
          <h3 className="text-lg font-bold text-slate-900">{t("Transfer between portfolios")}</h3>
          <p className="mt-1 text-sm text-slate-500">{t("Move cash directly between portfolios without selecting bank accounts. The operation creates a debit and a credit linked by one transfer record; it is not income or an expense.")}</p>
        </div>
        <form onSubmit={handlePortfolioTransfer} className="grid gap-4 md:grid-cols-2">
          <label className="block text-sm font-semibold text-slate-700">{t("From portfolio")}
            <select required value={portfolioTransferSourceId} onChange={event => { const selected = portfolios.find(item => item.id === event.target.value); setPortfolioTransferSourceId(event.target.value); if (selected) setPortfolioTransferCurrency(selected.baseCurrency) }} disabled={loading || Boolean(portfolioTransferKey)} className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-3 text-sm"><option value="">{t("Select source portfolio")}</option>{portfolios.map(item => <option key={item.id} value={item.id}>{item.name} · {item.baseCurrency}</option>)}</select>
          </label>
          <label className="block text-sm font-semibold text-slate-700">{t("To portfolio")}
            <select required value={portfolioTransferDestinationId} onChange={event => setPortfolioTransferDestinationId(event.target.value)} disabled={loading || Boolean(portfolioTransferKey)} className="mt-2 w-full rounded-xl border border-slate-300 bg-white px-3 py-3 text-sm"><option value="">{t("Select destination portfolio")}</option>{portfolios.filter(item => item.id !== portfolioTransferSourceId).map(item => <option key={item.id} value={item.id}>{item.name} · {item.baseCurrency}</option>)}</select>
          </label>
          <label className="block text-sm font-semibold text-slate-700">{t("Effective date")}
            <input required type="date" value={portfolioTransferDate} onChange={event => setPortfolioTransferDate(event.target.value)} disabled={loading || Boolean(portfolioTransferKey)} className="mt-2 w-full rounded-xl border border-slate-300 px-3 py-3 text-sm" />
          </label>
          <label className="block text-sm font-semibold text-slate-700">{t("Currency")}
            <input required minLength={3} maxLength={3} value={portfolioTransferCurrency} onChange={event => setPortfolioTransferCurrency(event.target.value.toUpperCase())} disabled={loading || Boolean(portfolioTransferKey)} className="mt-2 w-full rounded-xl border border-slate-300 px-3 py-3 text-sm uppercase" />
          </label>
          <label className="block text-sm font-semibold text-slate-700">{t("Amount")}
            <input required type="number" min="0.01" step="0.01" value={portfolioTransferAmount} onChange={event => setPortfolioTransferAmount(limitDecimalPlaces(event.target.value))} disabled={loading || Boolean(portfolioTransferKey)} className="mt-2 w-full rounded-xl border border-slate-300 px-3 py-3 text-sm" />
          </label>
          <label className="block text-sm font-semibold text-slate-700 md:col-span-2">{t("Description")}
            <input maxLength={500} value={portfolioTransferDescription} onChange={event => setPortfolioTransferDescription(event.target.value)} disabled={loading || Boolean(portfolioTransferKey)} className="mt-2 w-full rounded-xl border border-slate-300 px-3 py-3 text-sm" />
          </label>
          <label className="block text-sm font-semibold text-slate-700 md:col-span-2">{t("Reason / source")}
            <textarea required maxLength={500} rows={2} value={portfolioTransferReason} onChange={event => setPortfolioTransferReason(event.target.value)} disabled={loading || Boolean(portfolioTransferKey)} className="mt-2 w-full rounded-xl border border-slate-300 px-3 py-3 text-sm" />
          </label>
          {portfolioTransferError && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-700 md:col-span-2">{portfolioTransferError}</p>}
          {portfolioTransferSuccess && <p role="status" className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-700 md:col-span-2">{portfolioTransferSuccess}</p>}
          <div className="flex flex-wrap gap-2 md:col-span-2">
            <button type="submit" disabled={loading || portfolios.length < 2 || !portfolioTransferAmount || !portfolioTransferReason.trim()} className="rounded-xl bg-blue-600 px-5 py-3 text-sm font-semibold text-white disabled:opacity-50">{loading ? t("Processing...") : portfolioTransferKey ? t("Retry pending portfolio transfer") : t("Transfer between portfolios")}</button>
          </div>
        </form>
      </section>

      <div className="rounded-xl border border-slate-200 bg-white p-5">
        <h3 className="font-semibold text-slate-800">{t("How transfers work")}</h3>
        <p className="mt-2 text-sm leading-relaxed text-slate-500">{t("Every transfer is processed by the LedgerFlow API. The source account is debited and the destination account is credited within a single database transaction. If an operation fails, the backend rolls back the transaction.")}</p>
      </div>
    </div>
  )
}
