import { useEffect, useState, type FormEvent } from 'react'
import { apiFetch } from '../api'
import { useI18n } from '../i18n'

type CapitalFlow = {
  id: string
  flowType: 'NEW_MONEY' | 'DEFINITIVE_EXIT'
  effectiveDate: string
  currency: string
  amount: number
  description: string | null
  reason: string
  actor: string
  createdAt: string
}

export default function CapitalFlows({ apiBaseUrl }: { apiBaseUrl: string }) {
  const { t } = useI18n()
  const [flows, setFlows] = useState<CapitalFlow[]>([])
  const [flowType, setFlowType] = useState<CapitalFlow['flowType']>('NEW_MONEY')
  const [effectiveDate, setEffectiveDate] = useState(() => new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(new Date()))
  const [currency, setCurrency] = useState('BRL')
  const [amount, setAmount] = useState('')
  const [description, setDescription] = useState('')
  const [reason, setReason] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')

  async function load() {
    const response = await apiFetch(`${apiBaseUrl}/api/capital-flows`)
    if (!response.ok) throw new Error(t('Unable to load external capital flows.'))
    setFlows(await response.json() as CapitalFlow[])
  }

  useEffect(() => {
    void load().catch(err => setError(err instanceof Error ? err.message : t('Unable to load external capital flows.')))
  }, [apiBaseUrl])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setLoading(true)
    setError('')
    setSuccess('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/capital-flows`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ flowType, effectiveDate, currency, amount: Number(amount), description, reason }),
      })
      if (!response.ok) {
        let message = `Unable to record external capital flow: HTTP ${response.status}`
        try {
          const body = await response.json() as { message?: string }
          if (body.message) message = body.message
        } catch { /* Keep the HTTP status message. */ }
        throw new Error(message)
      }
      setAmount('')
      setDescription('')
      setReason('')
      await load()
      setSuccess(t('External capital flow recorded.'))
    } catch (err) {
      setError(err instanceof Error ? t(err.message) : t('Unable to record external capital flow.'))
    } finally {
      setLoading(false)
    }
  }

  const money = (value: number, code: string) => new Intl.NumberFormat(undefined, { style: 'currency', currency: code }).format(value)

  return (
    <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
      <div className="border-b border-slate-100 px-5 py-4">
        <h3 className="font-bold text-slate-900">{t('External capital flows')}</h3>
        <p className="mt-1 text-xs text-slate-500">{t('Record Dinheiro Novo or Saída Definitiva at owner level. No portfolio or bank account is required; these events do not change an individual portfolio cash balance.')}</p>
      </div>
      <div className="grid gap-5 p-5 xl:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
        <form onSubmit={submit} className="space-y-3">
          <label className="block text-xs font-semibold text-slate-600">{t('Capital flow type')}
            <select className="mt-1 min-h-10 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm" value={flowType} onChange={event => setFlowType(event.target.value as CapitalFlow['flowType'])}>
              <option value="NEW_MONEY">{t('Dinheiro Novo — external contribution')}</option>
              <option value="DEFINITIVE_EXIT">{t('Saída Definitiva — external withdrawal')}</option>
            </select>
          </label>
          <div className="grid gap-3 sm:grid-cols-2">
            <label className="block text-xs font-semibold text-slate-600">{t('Effective date')}
              <input required type="date" className="mt-1 min-h-10 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" value={effectiveDate} onChange={event => setEffectiveDate(event.target.value)} />
            </label>
            <label className="block text-xs font-semibold text-slate-600">{t('Currency')}
              <input required minLength={3} maxLength={3} className="mt-1 min-h-10 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm uppercase" value={currency} onChange={event => setCurrency(event.target.value.toUpperCase())} />
            </label>
          </div>
          <label className="block text-xs font-semibold text-slate-600">{t('Amount')}
            <input required type="number" min="0.01" step="0.01" className="mt-1 min-h-10 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" value={amount} onChange={event => setAmount(event.target.value)} />
          </label>
          <label className="block text-xs font-semibold text-slate-600">{t('Description')}
            <input maxLength={500} className="mt-1 min-h-10 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" value={description} onChange={event => setDescription(event.target.value)} />
          </label>
          <label className="block text-xs font-semibold text-slate-600">{t('Reason / source')}
            <textarea required maxLength={500} rows={2} className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" value={reason} onChange={event => setReason(event.target.value)} />
          </label>
          {error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-xs text-red-700">{error}</p>}
          {success && <p role="status" className="rounded-lg bg-emerald-50 p-3 text-xs text-emerald-700">{success}</p>}
          <button disabled={loading || !amount || !reason.trim()} className="min-h-10 rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white disabled:opacity-50">{loading ? t('Saving...') : t('Record external flow')}</button>
        </form>
        <div className="space-y-2">
          <h4 className="text-sm font-semibold text-slate-800">{t('External capital history')}</h4>
          {flows.length === 0 && <p className="rounded-lg bg-slate-50 p-4 text-xs text-slate-500">{t('No external capital flows recorded yet.')}</p>}
          {flows.map(flow => <div key={flow.id} className="rounded-lg border border-slate-100 p-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-sm font-semibold text-slate-800">{t(flow.flowType === 'NEW_MONEY' ? 'Dinheiro Novo' : 'Saída Definitiva')}</span>
              <span className={`text-sm font-bold ${flow.flowType === 'NEW_MONEY' ? 'text-emerald-700' : 'text-rose-700'}`}>{money(flow.amount, flow.currency)}</span>
            </div>
            <p className="mt-1 text-xs text-slate-500">{flow.effectiveDate} · {flow.currency}{flow.description ? ` · ${flow.description}` : ''}</p>
            <p className="mt-1 text-xs text-slate-600">{flow.reason}</p>
          </div>)}
        </div>
      </div>
    </section>
  )
}
