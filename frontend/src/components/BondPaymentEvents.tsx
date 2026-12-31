import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react'
import { ChevronDown, ChevronUp, RefreshCw } from 'lucide-react'
import { apiFetch } from '../api'
import { getIntlLocale, useI18n } from '../i18n'

type BondCoupon = {
  id: string
  couponNumber: number
  paymentDate: string
  amortizationPercent: number
  interestReincorporated: boolean
}

type BondOption = {
  instrument: { id: string; code: string; name: string; currency: string; maturityDate: string | null }
  coupons: BondCoupon[]
}

type BondPortfolioAllocation = {
  id: string
  portfolioId: string
  portfolioName: string
  eligibleQuantity: number
  interestAmount: number
  principalAmortizedAmount: number
  principalRedeemedAmount: number
  grossCashAmount: number
  calculatedIr: number
  calculatedIof: number
  actualIr: number | null
  actualIof: number | null
  netCashAmount: number
  quantityAfter: number
  costBasisAfter: number
  taxSource: string | null
  taxReason: string | null
  taxEvidenceReference: string | null
  taxTreatmentCode: string
  taxCollectionMode: string
  investorTaxProfileSnapshot?: Record<string, unknown>
}

type BondEvent = {
  id: string
  bondCode: string
  bondName: string
  eventType: 'COUPON' | 'AMORTIZATION' | 'MATURITY'
  nickname: string
  paymentDate: string
  currency: string
  interestPu: number | null
  amortizedPu: number | null
  maturityPu: number | null
  totalPu: number
  interestReincorporated: boolean
  taxRegime: string
  fxRateToBrl?: number
  fxRateSource?: string | null
  portfoliosAffected?: number
  eligibleQuantity?: number
  grossCashAmount?: number
  calculatedIr?: number
  calculatedIof?: number
  actualOrCalculatedIr?: number
  actualOrCalculatedIof?: number
  portfolios?: BondPortfolioAllocation[]
  taxAuditHistory?: Array<{
    id: string
    portfolioId: string
    sourceType: string
    reason: string
    evidenceReference: string | null
    createdAt: string
  }>
}

type Props = {
  apiBaseUrl: string
  onSuccess?: (message: string) => void
}

const inputClass = 'min-h-10 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100'
const buttonClass = 'inline-flex min-h-10 items-center justify-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50'
const secondaryButtonClass = 'inline-flex min-h-9 items-center justify-center gap-2 rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-semibold text-slate-600 transition hover:bg-slate-50 disabled:opacity-50'

function todayInBrazil() {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(new Date())
}

function money(value: number, currency: string) {
  return new Intl.NumberFormat(getIntlLocale(), { style: 'currency', currency, maximumFractionDigits: 2 }).format(value)
}

function pu(value: number | null) {
  return value == null ? '—' : new Intl.NumberFormat(getIntlLocale(), { minimumFractionDigits: 2, maximumFractionDigits: 8 }).format(value)
}

async function errorMessage(response: Response, fallback: string) {
  return response.json().then((body: { message?: string }) => body.message || fallback).catch(() => fallback)
}

export default function BondPaymentEvents({ apiBaseUrl, onSuccess }: Props) {
  const { t } = useI18n()
  const [bonds, setBonds] = useState<BondOption[]>([])
  const [events, setEvents] = useState<BondEvent[]>([])
  const [instrumentId, setInstrumentId] = useState('')
  const [eventType, setEventType] = useState<BondEvent['eventType']>('COUPON')
  const [couponId, setCouponId] = useState('')
  const [nickname, setNickname] = useState('')
  const [paymentDate, setPaymentDate] = useState(todayInBrazil)
  const [interestPu, setInterestPu] = useState('')
  const [amortizedPu, setAmortizedPu] = useState('')
  const [maturityPu, setMaturityPu] = useState('')
  const [fxRateToBrl, setFxRateToBrl] = useState('')
  const [fxRateSource, setFxRateSource] = useState('')
  const [interestReincorporated, setInterestReincorporated] = useState(false)
  const [details, setDetails] = useState<Record<string, BondEvent>>({})
  const [taxForms, setTaxForms] = useState<Record<string, { ir: string; iof: string; source: string; reason: string; evidence: string }>>({})
  const [loading, setLoading] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const selectedBond = useMemo(() => bonds.find(item => item.instrument.id === instrumentId) ?? null, [bonds, instrumentId])
  const selectedCoupon = useMemo(() => selectedBond?.coupons.find(item => item.id === couponId) ?? null, [selectedBond, couponId])

  const load = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      const [bondResponse, eventResponse] = await Promise.all([
        apiFetch(`${apiBaseUrl}/api/bonds`),
        apiFetch(`${apiBaseUrl}/api/bond-payment-events`),
      ])
      if (!bondResponse.ok) throw new Error(await errorMessage(bondResponse, t('Unable to load bonds.')))
      if (!eventResponse.ok) throw new Error(await errorMessage(eventResponse, t('Unable to load bond payment events.')))
      setBonds(await bondResponse.json() as BondOption[])
      setEvents(await eventResponse.json() as BondEvent[])
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : t('Unable to load bond payment events.'))
    } finally {
      setLoading(false)
    }
  }, [apiBaseUrl, t])

  useEffect(() => { void load() }, [load])

  useEffect(() => {
    if (!selectedCoupon) return
    setPaymentDate(selectedCoupon.paymentDate)
    setInterestReincorporated(selectedCoupon.interestReincorporated)
  }, [selectedCoupon])

  async function toggleDetails(eventId: string) {
    if (details[eventId]) {
      setDetails(current => {
        const next = { ...current }
        delete next[eventId]
        return next
      })
      return
    }
    const response = await apiFetch(`${apiBaseUrl}/api/bond-payment-events/${eventId}`)
    if (!response.ok) {
      setError(await errorMessage(response, t('Unable to load event details.')))
      return
    }
    const detail = await response.json() as BondEvent
    setDetails(current => ({ ...current, [eventId]: detail }))
    for (const allocation of detail.portfolios ?? []) {
      setTaxForms(current => ({
        ...current,
        [`${eventId}:${allocation.portfolioId}`]: {
          ir: String(allocation.actualIr ?? allocation.calculatedIr ?? 0),
          iof: String(allocation.actualIof ?? allocation.calculatedIof ?? 0),
          source: allocation.taxSource ?? 'BROKER_STATEMENT',
          reason: allocation.taxReason ?? '',
          evidence: allocation.taxEvidenceReference ?? '',
        },
      }))
    }
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    if (!instrumentId || !nickname.trim()) {
      setError(t('Select a bond and enter an event description.'))
      return
    }
    if (eventType === 'COUPON' && (!interestPu || Number(interestPu) <= 0)) {
      setError(t('Enter a positive interest PU for the coupon.'))
      return
    }
    if (eventType === 'AMORTIZATION' && (!amortizedPu || Number(amortizedPu) <= 0)) {
      setError(t('Enter a positive amortized principal PU.'))
      return
    }
    if (eventType === 'MATURITY' && (!maturityPu || Number(maturityPu) <= 0)) {
      setError(t('Enter the total maturity PU.'))
      return
    }
    if (selectedBond?.instrument.currency !== 'BRL' && (!fxRateToBrl || Number(fxRateToBrl) <= 0 || !fxRateSource.trim())) {
      setError(t('Enter a positive event-date exchange rate to BRL for foreign-currency bonds.'))
      return
    }
    setSubmitting(true)
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/bond-payment-events`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Idempotency-Key': crypto.randomUUID() },
        body: JSON.stringify({
          instrumentId,
          couponId: eventType === 'COUPON' && couponId ? couponId : null,
          eventType,
          nickname: nickname.trim(),
          paymentDate,
          interestPu: eventType === 'MATURITY' ? null : (interestPu ? Number(interestPu) : null),
          amortizedPu: eventType === 'AMORTIZATION' ? (amortizedPu ? Number(amortizedPu) : null) : null,
          maturityPu: eventType === 'MATURITY' ? Number(maturityPu) : null,
          interestReincorporated: eventType === 'COUPON' ? interestReincorporated : false,
          taxRegime: 'STANDARD_REGRESSIVE',
          fxRateToBrl: fxRateToBrl ? Number(fxRateToBrl) : null,
          fxRateSource: fxRateSource.trim() || null,
        }),
      })
      if (!response.ok) throw new Error(await errorMessage(response, t('Unable to record bond payment event.')))
      setNickname('')
      setInterestPu('')
      setAmortizedPu('')
      setMaturityPu('')
      setCouponId('')
      await load()
      onSuccess?.(t('Bond payment event recorded successfully.'))
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : t('Unable to record bond payment event.'))
    } finally {
      setSubmitting(false)
    }
  }

  async function saveActualTax(eventId: string, portfolioId: string) {
    const key = `${eventId}:${portfolioId}`
    const form = taxForms[key]
    if (!form?.reason.trim()) {
      setError(t('Provide a reason for the actual tax override.'))
      return
    }
    setError(null)
    const response = await apiFetch(`${apiBaseUrl}/api/bond-payment-events/${eventId}/portfolios/${portfolioId}/actual-tax`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        actualIr: Number(form.ir || 0),
        actualIof: Number(form.iof || 0),
        sourceType: form.source,
        reason: form.reason.trim(),
        evidenceReference: form.evidence.trim() || null,
      }),
    })
    if (!response.ok) {
      setError(await errorMessage(response, t('Unable to save actual tax values.')))
      return
    }
    const detail = await response.json() as BondEvent
    setDetails(current => ({ ...current, [eventId]: detail }))
    onSuccess?.(t('Actual tax values saved with audit history.'))
    await load()
  }

  return (
    <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-4 sm:p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-base font-bold text-slate-900">{t('Bond coupons, amortizations and maturities')}</h3>
          <p className="mt-1 text-xs text-slate-500">{t('Each event is applied to every portfolio of the owner that holds the bond.')}</p>
        </div>
        <button type="button" onClick={() => void load()} className={secondaryButtonClass} disabled={loading}>
          <RefreshCw size={14} className={loading ? 'animate-spin' : ''} /> {t('Refresh')}
        </button>
      </div>

      <form onSubmit={submit} className="grid min-w-0 gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <label className="min-w-0">
          <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Bond')}</span>
          <select required className={inputClass} value={instrumentId} onChange={event => { setInstrumentId(event.target.value); setCouponId('') }}>
            <option value="">{t('Select a bond')}</option>
            {bonds.map(bond => <option key={bond.instrument.id} value={bond.instrument.id}>{bond.instrument.code} — {bond.instrument.name}</option>)}
          </select>
        </label>
        <label className="min-w-0">
          <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Event type')}</span>
          <select className={inputClass} value={eventType} onChange={event => setEventType(event.target.value as BondEvent['eventType'])}>
            <option value="COUPON">{t('Coupon / interest')}</option>
            <option value="AMORTIZATION">{t('Principal amortization')}</option>
            <option value="MATURITY">{t('Maturity / redemption')}</option>
          </select>
        </label>
        {eventType === 'COUPON' && (
          <label className="min-w-0">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Scheduled coupon (optional)')}</span>
            <select className={inputClass} value={couponId} onChange={event => setCouponId(event.target.value)}>
              <option value="">{t('Manual / unscheduled')}</option>
              {(selectedBond?.coupons ?? []).map(coupon => (
                <option key={coupon.id} value={coupon.id}>{t('Coupon')} {coupon.couponNumber} · {coupon.paymentDate}</option>
              ))}
            </select>
          </label>
        )}
        <label className="min-w-0">
          <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Event description / nickname')}</span>
          <input required maxLength={200} className={inputClass} value={nickname} onChange={event => setNickname(event.target.value)} placeholder={t('e.g. Semiannual coupon')} />
        </label>
        <label className="min-w-0">
          <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Payment date')}</span>
          <input required type="date" className={inputClass} value={paymentDate} onChange={event => setPaymentDate(event.target.value)} />
        </label>
        {eventType !== 'MATURITY' && (
          <label className="min-w-0">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Interest PU (per bond unit)')}</span>
            <input type="number" min="0" step="0.00000001" className={inputClass} value={interestPu} onChange={event => setInterestPu(event.target.value)} />
          </label>
        )}
        {eventType === 'AMORTIZATION' && (
          <label className="min-w-0">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Amortized principal PU')}</span>
            <input type="number" min="0" step="0.00000001" className={inputClass} value={amortizedPu} onChange={event => setAmortizedPu(event.target.value)} />
          </label>
        )}
        {eventType === 'MATURITY' && (
          <label className="min-w-0">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Total maturity PU (principal + interest)')}</span>
            <input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={maturityPu} onChange={event => setMaturityPu(event.target.value)} />
          </label>
        )}
        {selectedBond?.instrument.currency !== 'BRL' && (
          <label className="min-w-0">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Event-date FX rate to BRL')}</span>
            <input required type="number" min="0.000000000001" step="0.000000000001" className={inputClass} value={fxRateToBrl} onChange={event => setFxRateToBrl(event.target.value)} placeholder="e.g. 5.250000000000" />
            <span className="mt-1 block text-[11px] text-slate-500">{t('BRL per one unit of bond currency. Used for Brazilian resident annual tax estimates; keep the rate and source with your event evidence.')}</span>
            <input required maxLength={100} className={inputClass + ' mt-2'} value={fxRateSource} onChange={event => setFxRateSource(event.target.value)} placeholder={t('FX rate source (e.g. BCB PTAX, broker statement)')} />
          </label>
        )}
        <div className="rounded-lg border border-blue-100 bg-blue-50/60 px-3 py-2 text-xs text-blue-900">
          {t('Tax treatment is resolved automatically for each portfolio from its linked investor tax profile and the bond issuer country/category. Unverified or unsupported cases are flagged for manual review.')}
        </div>
        {eventType === 'COUPON' && (
          <label className="flex items-center gap-2 self-end rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700">
            <input type="checkbox" checked={interestReincorporated} onChange={event => setInterestReincorporated(event.target.checked)} />
            {t('Reinvest / reincorporate interest into bond principal')}
          </label>
        )}
        <div className="sm:col-span-2 xl:col-span-4 rounded-lg border border-blue-100 bg-blue-50/60 px-3 py-2 text-xs text-blue-900">
          {eventType === 'MATURITY'
            ? t('Maturity PU is the total received per unit. The remaining lot principal is separated from taxable interest; the position is closed.')
            : t('Total payment = eligible quantity × (interest PU + amortized principal PU). Principal amortization reduces lot cost basis; only interest is taxable.')}
        </div>
        <div className="sm:col-span-2 xl:col-span-4">
          <button disabled={submitting || loading || bonds.length === 0} className={buttonClass}>
            {submitting ? t('Recording...') : t('Record payment event')}
          </button>
        </div>
      </form>

      {error && <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {loading && <p className="text-sm text-slate-500">{t('Loading bond payment events...')}</p>}
      {!loading && bonds.length === 0 && <p className="text-sm text-slate-500">{t('No bonds are registered in the bond catalogue yet.')}</p>}

      <div className="divide-y divide-slate-100 rounded-xl border border-slate-200">
        {events.map(item => (
          <div key={item.id} className="p-3 sm:p-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="min-w-0">
                <p className="font-semibold text-slate-900">{item.nickname} · {item.bondCode}</p>
                <p className="mt-1 text-xs text-slate-500">{item.bondName} · {item.paymentDate} · {t(item.eventType)}</p>
                <p className="mt-1 text-xs text-slate-600">{t('Total PU')}: {pu(item.totalPu)} · {t('Portfolios')}: {item.portfoliosAffected ?? '—'} · {t('Eligible quantity')}: {pu(item.eligibleQuantity ?? 0)} · {t('Gross cash')}: {money(item.grossCashAmount ?? 0, item.currency)}</p>
                {item.fxRateToBrl && item.currency !== 'BRL' && <p className="mt-1 text-xs text-slate-500">{t('Event-date FX rate to BRL')}: {item.fxRateToBrl.toFixed(8)} · {item.fxRateSource || '—'}</p>}
              </div>
              <button type="button" className={secondaryButtonClass} onClick={() => void toggleDetails(item.id)}>
                {details[item.id] ? <ChevronUp size={14} /> : <ChevronDown size={14} />}
                {details[item.id] ? t('Hide details') : t('Allocations and tax')}
              </button>
            </div>
            {details[item.id] && (
              <div className="mt-3 space-y-3">
                {(details[item.id].portfolios ?? []).map(allocation => {
                  const key = `${item.id}:${allocation.portfolioId}`
                  const form = taxForms[key] ?? { ir: String(allocation.actualIr ?? allocation.calculatedIr), iof: String(allocation.actualIof ?? allocation.calculatedIof), source: 'BROKER_STATEMENT', reason: '', evidence: '' }
                  const taxCurrency = allocation.taxCollectionMode === 'ANNUAL_TAX_ESTIMATE' ? 'BRL' : item.currency
                  return (
                    <div key={allocation.portfolioId} className="rounded-lg border border-slate-200 p-3">
                      <div className="flex flex-wrap justify-between gap-2">
                        <p className="text-sm font-semibold text-slate-900">{allocation.portfolioName}</p>
                        <p className="text-xs text-slate-500">{t('Eligible quantity')}: {pu(allocation.eligibleQuantity)}</p>
                      </div>
                      <div className="mt-2 grid grid-cols-2 gap-2 text-xs sm:grid-cols-4">
                        <p>{t('Interest')}: <strong>{money(allocation.interestAmount, item.currency)}</strong></p>
                        <p>{t('Principal amortized')}: <strong>{money(allocation.principalAmortizedAmount, item.currency)}</strong></p>
                        <p>{t('Calculated IR / IOF')}: <strong>{money(allocation.calculatedIr, taxCurrency)} / {money(allocation.calculatedIof, taxCurrency)}</strong></p>
                        <p>{t('Tax treatment')}: <strong>{t(allocation.taxTreatmentCode)}</strong></p>
                        <p>{t('Tax collection')}: <strong>{t(allocation.taxCollectionMode)}</strong></p>
                        <p>{t('Net cash')}: <strong>{money(allocation.netCashAmount, item.currency)}</strong></p>
                      </div>
                      <div className="mt-3 grid gap-2 sm:grid-cols-2 xl:grid-cols-5">
                        <input aria-label={t('Actual IR')} type="number" min="0" step="0.01" className={inputClass} value={form.ir}
                          onChange={event => setTaxForms(current => ({ ...current, [key]: { ...form, ir: event.target.value } }))} placeholder={allocation.taxCollectionMode === 'ANNUAL_TAX_ESTIMATE' ? t('Actual IR (BRL)') : t('Actual IR')} />
                        <input aria-label={t('Actual IOF')} type="number" min="0" step="0.01" className={inputClass} value={form.iof}
                          onChange={event => setTaxForms(current => ({ ...current, [key]: { ...form, iof: event.target.value } }))} placeholder={allocation.taxCollectionMode === 'ANNUAL_TAX_ESTIMATE' ? t('Actual IOF (BRL)') : t('Actual IOF')} />
                        <select aria-label={t('Tax source')} className={inputClass} value={form.source}
                          onChange={event => setTaxForms(current => ({ ...current, [key]: { ...form, source: event.target.value } }))}>
                          <option value="BROKER_STATEMENT">{t('Broker statement')}</option>
                          <option value="BANK_STATEMENT">{t('Bank statement')}</option>
                          <option value="MANUAL">{t('Manual confirmation')}</option>
                        </select>
                        <input aria-label={t('Reason')} maxLength={1000} className={inputClass} value={form.reason}
                          onChange={event => setTaxForms(current => ({ ...current, [key]: { ...form, reason: event.target.value } }))} placeholder={t('Reason (required)')} />
                        <input aria-label={t('Evidence reference')} maxLength={1500} className={inputClass} value={form.evidence}
                          onChange={event => setTaxForms(current => ({ ...current, [key]: { ...form, evidence: event.target.value } }))} placeholder={t('Evidence reference')} />
                      </div>
                      <button type="button" className={secondaryButtonClass + ' mt-2'} onClick={() => void saveActualTax(item.id, allocation.portfolioId)}>
                        {t('Save actual tax and audit')}
                      </button>
                      {(details[item.id].taxAuditHistory ?? []).filter(audit => audit.portfolioId === allocation.portfolioId).length > 0 && (
                        <div className="mt-3 rounded-lg bg-slate-50 p-3">
                          <p className="text-xs font-semibold text-slate-700">{t('Tax audit history')}</p>
                          <ul className="mt-2 space-y-2">
                            {(details[item.id].taxAuditHistory ?? []).filter(audit => audit.portfolioId === allocation.portfolioId).map(audit => (
                              <li key={audit.id} className="text-xs text-slate-600">
                                <span className="font-medium">{new Date(audit.createdAt).toLocaleString(getIntlLocale())}</span>
                                {' · '}{audit.sourceType}{' · '}{audit.reason}
                                {audit.evidenceReference ? <span className="block text-slate-500">{t('Evidence reference')}: {audit.evidenceReference}</span> : null}
                              </li>
                            ))}
                          </ul>
                        </div>
                      )}
                    </div>
                  )
                })}
              </div>
            )}
          </div>
        ))}
        {events.length === 0 && !loading && <p className="p-4 text-sm text-slate-500">{t('No bond payment events recorded yet.')}</p>}
      </div>
    </section>
  )
}
