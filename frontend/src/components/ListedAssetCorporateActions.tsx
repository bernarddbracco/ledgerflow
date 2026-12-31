import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react'
import { ChevronDown, ChevronUp, Plus, RefreshCw } from 'lucide-react'
import { apiFetch } from '../api'
import { getIntlLocale, useI18n } from '../i18n'

type EventType =
  | 'DIVIDEND'
  | 'JCP'
  | 'BONUS_SHARES'
  | 'BONUS_CASH'
  | 'SUBSCRIPTION_RIGHT'
  | 'SPLIT'
  | 'REVERSE_SPLIT'
  | 'CAPITAL_REDUCTION'

type ListedInstrument = {
  id: string
  code: string
  name: string
  assetClass: 'EQUITY' | 'ETF' | 'REAL_ESTATE_FUND'
  currency: string
}

type PortfolioOption = { id: string; name: string; baseCurrency: string }

type CorporateActionEvent = {
  id: string
  instrumentId: string
  instrumentCode: string
  instrumentName: string
  eventType: EventType
  nickname: string
  announcedDate: string | null
  dateCom: string
  exDate: string
  paymentDate: string | null
  currency: string
  amountPerUnit: number | null
  taxPerUnit: number
  interestPercent: number | null
  interestAmountPerUnit: number | null
  quantityFactor: number | null
  subscriptionPricePerUnit: number | null
  portfoliosAffected: number
  eligibleQuantity: number
  rightsQuantity: number
  grossAmount: number
  taxAmount: number
}

type PortfolioAllocation = {
  id: string
  portfolioId: string
  portfolioName: string
  eligibleQuantity: number
  rightsQuantity: number
  grossAmount: number
  taxAmount: number
  netAmount: number
  quantityBefore: number
  quantityAfter: number
  costBasisBefore: number
  costBasisAfter: number
  cashEntryId: string | null
  taxCashEntryId: string | null
}

type LotAllocation = {
  id: string
  portfolioName: string
  lotBeforeId: string
  lotAfterId: string | null
  eligibleQuantity: number
  grossAmount: number
  taxAmount: number
  quantityBefore: number
  quantityAfter: number
  costBasisBefore: number
  costBasisAfter: number
  calculationRevision: number
}

type AuditItem = {
  action: string
  actorId: string
  reason: string | null
  createdAt: string
  afterState: unknown
}

type EventDetail = CorporateActionEvent & {
  portfolios: PortfolioAllocation[]
  lotAllocations: LotAllocation[]
  auditHistory: AuditItem[]
  subscriptionExercises: Array<{
    id: string
    portfolioId: string
    quantity: number
    unitPrice: number
    grossAmount: number
    fees: number
    investmentTransactionId: string | null
    cashEntryId: string | null
    createdAt: string
  }>
}

type Props = {
  apiBaseUrl: string
  instruments: ListedInstrument[]
  portfolios: PortfolioOption[]
  onSuccess?: (message: string) => void
}

const inputClass = 'min-h-10 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100'
const buttonClass = 'inline-flex min-h-10 items-center justify-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50'
const secondaryButtonClass = 'inline-flex min-h-9 items-center justify-center gap-2 rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-semibold text-slate-600 transition hover:bg-slate-50 disabled:opacity-50'

function todayInBrazil() {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(new Date())
}

function readError(response: Response, fallback: string) {
  return response.json()
    .then((body: { message?: string }) => body.message || fallback)
    .catch(() => fallback)
}

function formatMoney(value: number, currency: string) {
  return new Intl.NumberFormat(getIntlLocale(), {
    style: 'currency',
    currency,
    maximumFractionDigits: 2,
  }).format(value)
}

function formatQuantity(value: number) {
  return new Intl.NumberFormat(getIntlLocale(), {
    minimumFractionDigits: 0,
    maximumFractionDigits: 8,
  }).format(value)
}

function isCashEvent(type: EventType) {
  return ['DIVIDEND', 'JCP', 'BONUS_CASH', 'CAPITAL_REDUCTION'].includes(type)
}

function needsFactor(type: EventType) {
  return ['BONUS_SHARES', 'SUBSCRIPTION_RIGHT', 'SPLIT', 'REVERSE_SPLIT'].includes(type)
}

function eventTypeLabel(type: EventType, t: (value: string) => string) {
  const labels: Record<EventType, string> = {
    DIVIDEND: 'Dividends / income',
    JCP: 'Interest on equity (JCP)',
    BONUS_SHARES: 'Share bonus',
    BONUS_CASH: 'Cash bonus',
    SUBSCRIPTION_RIGHT: 'Subscription rights / offer',
    SPLIT: 'Stock split',
    REVERSE_SPLIT: 'Reverse split',
    CAPITAL_REDUCTION: 'Capital reduction',
  }
  return t(labels[type])
}

export default function ListedAssetCorporateActions({
  apiBaseUrl,
  instruments,
  portfolios,
  onSuccess,
}: Props) {
  const { t } = useI18n()
  const listedInstruments = useMemo(
    () => instruments.filter(item => ['EQUITY', 'ETF', 'REAL_ESTATE_FUND'].includes(item.assetClass)),
    [instruments],
  )
  const [instrumentId, setInstrumentId] = useState('')
  const [eventType, setEventType] = useState<EventType>('DIVIDEND')
  const [nickname, setNickname] = useState('')
  const [announcedDate, setAnnouncedDate] = useState('')
  const [dateCom, setDateCom] = useState('')
  const [exDate, setExDate] = useState('')
  const [paymentDate, setPaymentDate] = useState(todayInBrazil)
  const [amountPerUnit, setAmountPerUnit] = useState('')
  const [taxPerUnit, setTaxPerUnit] = useState('0')
  const [interestPercent, setInterestPercent] = useState('15')
  const [quantityFactor, setQuantityFactor] = useState('')
  const [subscriptionPrice, setSubscriptionPrice] = useState('')
  const [events, setEvents] = useState<CorporateActionEvent[]>([])
  const [details, setDetails] = useState<Record<string, EventDetail>>({})
  const [expandedEventId, setExpandedEventId] = useState<string | null>(null)
  const [loadingDetailId, setLoadingDetailId] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)
  const [exerciseValues, setExerciseValues] = useState<Record<string, { quantity: string; fees: string; tradeDate: string; settlementDate: string }>>({})
  const [exercisingKey, setExercisingKey] = useState<string | null>(null)

  const selectedInstrument = listedInstruments.find(item => item.id === instrumentId)
  const cashEvent = isCashEvent(eventType)

  useEffect(() => {
    if (!instrumentId && listedInstruments.length > 0) {
      setInstrumentId(listedInstruments[0].id)
    }
  }, [instrumentId, listedInstruments])

  const loadEvents = useCallback(async () => {
    setLoading(true)
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/listed-asset-corporate-actions`)
      if (!response.ok) throw new Error(await readError(response, 'Unable to load corporate actions.'))
      setEvents(await response.json() as CorporateActionEvent[])
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : t('Unable to load corporate actions.'))
    } finally {
      setLoading(false)
    }
  }, [apiBaseUrl, t])

  useEffect(() => {
    void loadEvents()
  }, [loadEvents])

  async function loadDetail(eventId: string) {
    setLoadingDetailId(eventId)
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/listed-asset-corporate-actions/${eventId}`)
      if (!response.ok) throw new Error(await readError(response, 'Unable to load corporate action details.'))
      const detail = await response.json() as EventDetail
      setDetails(current => ({ ...current, [eventId]: detail }))
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : t('Unable to load corporate action details.'))
    } finally {
      setLoadingDetailId(null)
    }
  }

  async function toggleDetails(eventId: string) {
    if (expandedEventId === eventId) {
      setExpandedEventId(null)
      return
    }
    setExpandedEventId(eventId)
    if (!details[eventId]) await loadDetail(eventId)
  }

  async function exerciseRights(
    eventItem: CorporateActionEvent,
    portfolio: PortfolioAllocation,
  ) {
    const key = `${eventItem.id}:${portfolio.portfolioId}`
    const values = exerciseValues[key] ?? {
      quantity: '',
      fees: '0',
      tradeDate: todayInBrazil(),
      settlementDate: todayInBrazil(),
    }
    setError(null)
    setSuccess(null)
    if (!values.quantity || Number(values.quantity) <= 0) {
      setError(t('Enter a positive subscription exercise quantity.'))
      return
    }
    const exercised = (details[eventItem.id]?.subscriptionExercises ?? [])
      .filter(item => item.portfolioId === portfolio.portfolioId)
      .reduce((total, item) => total + item.quantity, 0)
    const remaining = portfolio.rightsQuantity - exercised
    if (Number(values.quantity) > remaining) {
      setError(t('Exercise quantity exceeds the remaining rights.'))
      return
    }
    if (!values.tradeDate || !values.settlementDate || values.settlementDate < values.tradeDate) {
      setError(t('Settlement date cannot be before trade date.'))
      return
    }
    setExercisingKey(key)
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/listed-asset-corporate-actions/${eventItem.id}/exercise`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': crypto.randomUUID(),
        },
        body: JSON.stringify({
          portfolioId: portfolio.portfolioId,
          quantity: Number(values.quantity),
          fees: Number(values.fees || 0),
          tradeDate: values.tradeDate,
          settlementDate: values.settlementDate,
        }),
      })
      if (!response.ok) throw new Error(await readError(response, 'Unable to exercise subscription rights.'))
      const detail = await response.json() as EventDetail
      setDetails(current => ({ ...current, [eventItem.id]: detail }))
      setSuccess(t('Subscription rights exercised successfully.'))
      onSuccess?.(t('Subscription rights exercised successfully.'))
      await loadEvents()
    } catch (exerciseError) {
      setError(exerciseError instanceof Error ? t(exerciseError.message) : t('Unable to exercise subscription rights.'))
    } finally {
      setExercisingKey(null)
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    setSuccess(null)
    if (!selectedInstrument) {
      setError(t('Select a listed asset before registering an event.'))
      return
    }
    if (!dateCom || !exDate || dateCom >= exDate) {
      setError(t('Ex-date must be after the date-com.'))
      return
    }
    if (cashEvent && (!paymentDate || !amountPerUnit || Number(amountPerUnit) <= 0)) {
      setError(t('Cash corporate actions require a positive amount per unit and payment date.'))
      return
    }
    if (needsFactor(eventType) && (!quantityFactor || Number(quantityFactor) <= 0)) {
      setError(t('Enter a positive quantity factor or rights ratio.'))
      return
    }
    if (eventType === 'SUBSCRIPTION_RIGHT' && (!subscriptionPrice || Number(subscriptionPrice) <= 0)) {
      setError(t('Enter a positive subscription price per right.'))
      return
    }
    if ((eventType === 'SPLIT' || eventType === 'BONUS_SHARES') && Number(quantityFactor) <= 1) {
      setError(t('Bonus shares and stock splits require a factor greater than one.'))
      return
    }
    if (eventType === 'REVERSE_SPLIT' && Number(quantityFactor) >= 1) {
      setError(t('Reverse split requires a factor below one.'))
      return
    }
    if (cashEvent && interestPercent.trim() !== ''
        && (!Number.isFinite(Number(interestPercent)) || Number(interestPercent) < 0 || Number(interestPercent) > 100)) {
      setError(t('Interest percentage must be between 0 and 100.'))
      return
    }
    if (cashEvent && Number(taxPerUnit || 0) > Number(amountPerUnit)) {
      setError(t('Tax per unit cannot exceed gross amount per unit.'))
      return
    }

    setSubmitting(true)
    try {
      const payload = {
        instrumentId,
        eventType,
        nickname: nickname.trim(),
        announcedDate: announcedDate || null,
        dateCom,
        exDate,
        paymentDate: cashEvent ? paymentDate : null,
        currency: selectedInstrument.currency,
        amountPerUnit: cashEvent ? Number(amountPerUnit) : null,
        taxPerUnit: cashEvent ? Number(taxPerUnit || 0) : 0,
        interestPercent: cashEvent && interestPercent.trim() !== '' ? Number(interestPercent) : null,
        quantityFactor: needsFactor(eventType) ? Number(quantityFactor) : null,
        subscriptionPricePerUnit: eventType === 'SUBSCRIPTION_RIGHT' ? Number(subscriptionPrice) : null,
      }
      const response = await apiFetch(`${apiBaseUrl}/api/listed-asset-corporate-actions`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': crypto.randomUUID(),
        },
        body: JSON.stringify(payload),
      })
      if (!response.ok) throw new Error(await readError(response, 'Unable to register corporate action.'))
      const created = await response.json() as EventDetail
      setSuccess(t('Corporate action registered successfully.'))
      setNickname('')
      setAmountPerUnit('')
      setTaxPerUnit('0')
      setInterestPercent('15')
      setQuantityFactor('')
      setSubscriptionPrice('')
      await loadEvents()
      onSuccess?.(t('Corporate action registered successfully.'))
      if (created?.id) {
        setExpandedEventId(created.id)
        setDetails(current => ({ ...current, [created.id]: created }))
      }
    } catch (submitError) {
      setError(submitError instanceof Error ? t(submitError.message) : t('Unable to register corporate action.'))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="space-y-5">
      <section className="rounded-2xl border border-slate-200 bg-white">
        <div className="border-b border-slate-100 px-5 py-4">
          <h3 className="font-bold text-slate-900">{t('Register listed asset corporate action')}</h3>
          <p className="mt-1 text-xs text-slate-500">{t('The event is processed across every portfolio owned by you that holds the asset on the date-com.')}</p>
          <p className="mt-1 text-[11px] text-slate-400">{t('Available portfolios')}: {portfolios.length}</p>
        </div>
        <form onSubmit={submit} className="grid gap-3 p-5 sm:grid-cols-2 xl:grid-cols-4">
          <label className="block min-w-0 sm:col-span-2">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Listed asset')}</span>
            <select required className={inputClass} value={instrumentId} onChange={event => setInstrumentId(event.target.value)}>
              <option value="">{t('Select a listed asset')}</option>
              {listedInstruments.map(item => <option key={item.id} value={item.id}>{item.code} · {item.name}</option>)}
            </select>
          </label>
          <label className="block min-w-0 sm:col-span-2">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Event type')}</span>
            <select className={inputClass} value={eventType} onChange={event => {
              const nextType = event.target.value as EventType
              setEventType(nextType)
              setInterestPercent(isCashEvent(nextType) ? '15' : '')
            }}>
              {(['DIVIDEND', 'JCP', 'BONUS_SHARES', 'BONUS_CASH', 'SUBSCRIPTION_RIGHT', 'SPLIT', 'REVERSE_SPLIT', 'CAPITAL_REDUCTION'] as EventType[])
                .map(type => <option key={type} value={type}>{eventTypeLabel(type, t)}</option>)}
            </select>
          </label>
          <label className="block min-w-0 sm:col-span-2">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Event nickname')}</span>
            <input required maxLength={200} className={inputClass} value={nickname}
              onChange={event => setNickname(event.target.value)} placeholder={t('e.g. Dividend 2026')} />
          </label>
          <label className="block min-w-0">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Announcement date')}</span>
            <input type="date" className={inputClass} value={announcedDate} onChange={event => setAnnouncedDate(event.target.value)} />
          </label>
          <label className="block min-w-0">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Date-com')}</span>
            <input required type="date" className={inputClass} value={dateCom} onChange={event => setDateCom(event.target.value)} />
          </label>
          <label className="block min-w-0">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Ex-date')}</span>
            <input required type="date" className={inputClass} value={exDate} onChange={event => setExDate(event.target.value)} />
          </label>
          <label className="block min-w-0">
            <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Payment date')}</span>
            <input type="date" required={cashEvent} className={inputClass} value={paymentDate}
              onChange={event => setPaymentDate(event.target.value)} disabled={!cashEvent} />
          </label>
          {cashEvent && (
            <>
              <label className="block min-w-0">
                <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Amount per unit (main field)')} · {selectedInstrument?.currency ?? 'BRL'}</span>
                <input required type="number" min="0.00000001" step="0.00000001" className={inputClass}
                  value={amountPerUnit} onChange={event => setAmountPerUnit(event.target.value)} />
              </label>
              <label className="block min-w-0">
                <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Tax charged per unit')}</span>
                <input type="number" min="0" step="0.00000001" className={inputClass}
                  value={taxPerUnit} onChange={event => setTaxPerUnit(event.target.value)} />
              </label>
              <label className="block min-w-0">
                <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Interest portion of this event (%)')}</span>
                <input type="number" min="0" max="100" step="0.000001" className={inputClass}
                  disabled={!isCashEvent(eventType)} value={interestPercent} onChange={event => setInterestPercent(event.target.value)}
                  placeholder={t('Optional; starts at 15%')} />
                <span className="mt-1 block text-[11px] text-slate-500">{t('Optional composition field. It does not change the cash amount or tax charged. Disabled for split, reverse split and non-cash events.')}</span>
              </label>
              <div className="sm:col-span-2 xl:col-span-4 rounded-lg border border-blue-100 bg-blue-50/60 px-3 py-2 text-xs text-blue-900">
                {t('Gross proceeds = eligible quantity × amount per unit.')}
              </div>
            </>
          )}
          {needsFactor(eventType) && (
            <label className="block min-w-0">
              <span className="mb-1.5 block text-xs font-semibold text-slate-700">
                {t(eventType === 'SUBSCRIPTION_RIGHT' ? 'Rights per share' : 'Quantity multiplier')}
              </span>
              <input required type="number" min="0.000000000001" step="0.000000000001" className={inputClass}
                value={quantityFactor} onChange={event => setQuantityFactor(event.target.value)} />
              <span className="mt-1 block text-[11px] text-slate-500">
                {t(eventType === 'SUBSCRIPTION_RIGHT'
                  ? 'Example: 0.10 rights for each share held.'
                  : 'Use 1.10 for a 10% share bonus, 2.0 for a 2-for-1 split, or 0.10 for a 1-for-10 reverse split.')}
              </span>
            </label>
          )}
          {eventType === 'SUBSCRIPTION_RIGHT' && (
            <label className="block min-w-0">
              <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Subscription price per right')} · {selectedInstrument?.currency ?? 'BRL'}</span>
              <input required type="number" min="0.00000001" step="0.00000001" className={inputClass}
                value={subscriptionPrice} onChange={event => setSubscriptionPrice(event.target.value)} />
            </label>
          )}
          {error && <div role="alert" className="sm:col-span-2 xl:col-span-4 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</div>}
          {success && <div role="status" className="sm:col-span-2 xl:col-span-4 rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-800">{success}</div>}
          <div className="sm:col-span-2 xl:col-span-4 flex flex-wrap items-center justify-between gap-3">
            <p className="text-xs text-slate-500">{t('Position-changing events require chronological registration and cannot be applied when later sales already exist.')}</p>
            <button type="submit" disabled={submitting || !instrumentId} className={buttonClass}>
              <Plus size={16} />{submitting ? t('Saving...') : t('Register event')}
            </button>
          </div>
        </form>
      </section>

      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 px-5 py-4">
          <div>
            <h3 className="font-bold text-slate-900">{t('Corporate action history')}</h3>
            <p className="mt-1 text-xs text-slate-500">{t('Events are recorded once and allocated to eligible owner portfolios.')}</p>
          </div>
          <button type="button" disabled={loading} onClick={() => void loadEvents()} className={secondaryButtonClass}>
            <RefreshCw size={14} />{t('Refresh')}
          </button>
        </div>
        {loading ? (
          <div className="p-8 text-center text-sm text-slate-500">{t('Loading corporate actions...')}</div>
        ) : events.length === 0 ? (
          <div className="p-8 text-center text-sm text-slate-500">{t('No corporate actions recorded yet.')}</div>
        ) : (
          <div className="divide-y divide-slate-100">
            {events.map(item => (
              <div key={item.id} className="px-5 py-4">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <p className="font-semibold text-slate-900">{item.nickname}</p>
                    <p className="mt-1 text-xs text-slate-500">{item.instrumentCode} · {item.instrumentName} · {eventTypeLabel(item.eventType, t)}</p>
                    <p className="mt-1 text-xs text-slate-500">{item.announcedDate ? `${t('Announcement date')}: ${item.announcedDate} · ` : ''}{t('Date-com')}: {item.dateCom} · {t('Ex-date')}: {item.exDate}{item.paymentDate ? ` · ${t('Payment date')}: ${item.paymentDate}` : ''}</p>
                  </div>
                  <div className="text-right">
                    <p className="text-sm font-bold text-slate-900">
                      {isCashEvent(item.eventType)
                        ? formatMoney(item.grossAmount, item.currency)
                        : item.eventType === 'SUBSCRIPTION_RIGHT'
                          ? `${formatQuantity(item.rightsQuantity)} ${t('rights')}`
                          : `×${formatQuantity(item.quantityFactor ?? 0)}`}
                    </p>
                    <p className="mt-1 text-xs text-slate-500">{formatQuantity(item.eligibleQuantity)} {t('eligible units')} · {item.portfoliosAffected} {t('portfolios')}</p>
                    {item.taxAmount > 0 && <p className="mt-1 text-xs text-slate-500">{t('Tax')}: {formatMoney(item.taxAmount, item.currency)}</p>}
                  </div>
                  <button type="button" disabled={loadingDetailId === item.id} onClick={() => void toggleDetails(item.id)} className={secondaryButtonClass}>
                    {expandedEventId === item.id ? <ChevronUp size={14} /> : <ChevronDown size={14} />}
                    {t(expandedEventId === item.id ? 'Hide details' : 'View details')}
                  </button>
                </div>
                {expandedEventId === item.id && (
                  <div className="mt-4 space-y-4 rounded-xl border border-slate-200 bg-slate-50 p-4">
                    {!details[item.id] ? (
                      <p className="text-sm text-slate-500">{t('Loading corporate action details...')}</p>
                    ) : (
                      <>
                        <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
                          <div><p className="text-xs text-slate-500">{t('Amount per unit')}</p><p className="font-semibold">{item.amountPerUnit == null ? '—' : formatMoney(item.amountPerUnit, item.currency)}</p></div>
                          <div><p className="text-xs text-slate-500">{t('Tax per unit')}</p><p className="font-semibold">{formatMoney(item.taxPerUnit, item.currency)}</p></div>
                          <div><p className="text-xs text-slate-500">{t('Interest portion of this event (%)')}</p><p className="font-semibold">{item.interestPercent == null ? '—' : `${formatQuantity(item.interestPercent)}%`}</p></div>
                          <div><p className="text-xs text-slate-500">{t('Interest amount per unit')}</p><p className="font-semibold">{item.interestAmountPerUnit == null ? '—' : formatMoney(item.interestAmountPerUnit, item.currency)}</p></div>
                          <div><p className="text-xs text-slate-500">{t('Quantity factor / rights ratio')}</p><p className="font-semibold">{item.quantityFactor == null ? '—' : formatQuantity(item.quantityFactor)}</p></div>
                          <div><p className="text-xs text-slate-500">{t('Subscription price')}</p><p className="font-semibold">{item.subscriptionPricePerUnit == null ? '—' : formatMoney(item.subscriptionPricePerUnit, item.currency)}</p></div>
                        </div>
                        <div>
                          <h4 className="mb-2 text-sm font-bold text-slate-800">{t('Portfolio allocations')}</h4>
                          <div className="overflow-x-auto">
                            <table className="w-full min-w-[760px] text-left text-xs">
                              <thead className="text-slate-500"><tr>
                                <th className="py-2 pr-3">{t('Portfolio')}</th><th className="py-2 pr-3">{t('Eligible quantity')}</th>
                                <th className="py-2 pr-3">{t('Rights quantity')}</th><th className="py-2 pr-3">{t('Gross amount')}</th>
                                <th className="py-2 pr-3">{t('Tax')}</th><th className="py-2 pr-3">{t('Net amount')}</th>
                                <th className="py-2 pr-3">{t('Quantity before / after')}</th><th className="py-2">{t('Cost basis before / after')}</th>
                              </tr></thead>
                              <tbody className="divide-y divide-slate-200">
                                {details[item.id].portfolios.map(portfolio => (
                                  <tr key={portfolio.id}>
                                    <td className="py-2 pr-3 font-medium">{portfolio.portfolioName}</td>
                                    <td className="py-2 pr-3">{formatQuantity(portfolio.eligibleQuantity)}</td>
                                    <td className="py-2 pr-3">{portfolio.rightsQuantity > 0 ? formatQuantity(portfolio.rightsQuantity) : '—'}</td>
                                    <td className="py-2 pr-3">{formatMoney(portfolio.grossAmount, item.currency)}</td>
                                    <td className="py-2 pr-3">{formatMoney(portfolio.taxAmount, item.currency)}</td>
                                    <td className="py-2 pr-3">{formatMoney(portfolio.netAmount, item.currency)}</td>
                                    <td className="py-2 pr-3">{formatQuantity(portfolio.quantityBefore)} / {formatQuantity(portfolio.quantityAfter)}</td>
                                    <td className="py-2">{formatMoney(portfolio.costBasisBefore, item.currency)} / {formatMoney(portfolio.costBasisAfter, item.currency)}</td>
                                  </tr>
                                ))}
                              </tbody>
                            </table>
                          </div>
                        </div>
                        {item.eventType === 'SUBSCRIPTION_RIGHT' && (
                          <div>
                            <h4 className="mb-2 text-sm font-bold text-slate-800">{t('Exercise subscription rights')}</h4>
                            <div className="grid gap-3 lg:grid-cols-2">
                              {details[item.id].portfolios.filter(portfolio => portfolio.rightsQuantity > 0).map(portfolio => {
                                const exerciseKey = `${item.id}:${portfolio.portfolioId}`
                                const values = exerciseValues[exerciseKey] ?? {
                                  quantity: '',
                                  fees: '0',
                                  tradeDate: todayInBrazil(),
                                  settlementDate: todayInBrazil(),
                                }
                                const exercised = details[item.id].subscriptionExercises
                                  .filter(exercise => exercise.portfolioId === portfolio.portfolioId)
                                  .reduce((total, exercise) => total + exercise.quantity, 0)
                                const remaining = Math.max(0, portfolio.rightsQuantity - exercised)
                                return (
                                  <div key={portfolio.portfolioId} className="rounded-lg border border-slate-200 bg-white p-3">
                                    <div className="mb-3 flex items-start justify-between gap-3">
                                      <div><p className="text-sm font-semibold">{portfolio.portfolioName}</p><p className="text-xs text-slate-500">{t('Remaining rights')}: {formatQuantity(remaining)}</p></div>
                                      <p className="text-xs font-semibold text-slate-600">{item.subscriptionPricePerUnit == null ? '—' : formatMoney(item.subscriptionPricePerUnit, item.currency)} / {t('right')}</p>
                                    </div>
                                    {remaining > 0 ? (
                                      <form onSubmit={event => { event.preventDefault(); void exerciseRights(item, portfolio) }} className="grid gap-2 sm:grid-cols-2">
                                        <label className="text-xs font-medium text-slate-600">{t('Exercise quantity')}
                                          <input required type="number" min="0.00000001" max={remaining} step="0.00000001" className={inputClass}
                                            value={values.quantity}
                                            onChange={event => setExerciseValues(current => ({ ...current, [exerciseKey]: { ...values, quantity: event.target.value } }))} />
                                        </label>
                                        <label className="text-xs font-medium text-slate-600">{t('Fees')}
                                          <input type="number" min="0" step="0.00000001" className={inputClass}
                                            value={values.fees}
                                            onChange={event => setExerciseValues(current => ({ ...current, [exerciseKey]: { ...values, fees: event.target.value } }))} />
                                        </label>
                                        <label className="text-xs font-medium text-slate-600">{t('Trade date')}
                                          <input required type="date" min={item.exDate} className={inputClass}
                                            value={values.tradeDate}
                                            onChange={event => setExerciseValues(current => ({ ...current, [exerciseKey]: { ...values, tradeDate: event.target.value } }))} />
                                        </label>
                                        <label className="text-xs font-medium text-slate-600">{t('Settlement date')}
                                          <input required type="date" className={inputClass}
                                            value={values.settlementDate}
                                            onChange={event => setExerciseValues(current => ({ ...current, [exerciseKey]: { ...values, settlementDate: event.target.value } }))} />
                                        </label>
                                        <button type="submit" disabled={exercisingKey === exerciseKey} className={`${buttonClass} sm:col-span-2`}>
                                          {exercisingKey === exerciseKey ? t('Saving...') : t('Exercise rights')}
                                        </button>
                                      </form>
                                    ) : <p className="text-xs text-slate-500">{t('No remaining rights to exercise.')}</p>}
                                  </div>
                                )
                              })}
                            </div>
                          </div>
                        )}
                        <div>
                          <h4 className="mb-2 text-sm font-bold text-slate-800">{t('Lot allocations')}</h4>
                          <div className="overflow-x-auto">
                            <table className="w-full min-w-[720px] text-left text-xs">
                              <thead className="text-slate-500"><tr>
                                <th className="py-2 pr-3">{t('Portfolio')}</th><th className="py-2 pr-3">{t('Eligible quantity')}</th>
                                <th className="py-2 pr-3">{t('Quantity before / after')}</th><th className="py-2 pr-3">{t('Cost basis before / after')}</th>
                                <th className="py-2 pr-3">{t('Gross amount')}</th><th className="py-2">{t('Tax')}</th>
                              </tr></thead>
                              <tbody className="divide-y divide-slate-200">
                                {details[item.id].lotAllocations.map(allocation => (
                                  <tr key={allocation.id}>
                                    <td className="py-2 pr-3">{allocation.portfolioName}</td>
                                    <td className="py-2 pr-3">{formatQuantity(allocation.eligibleQuantity)}</td>
                                    <td className="py-2 pr-3">{formatQuantity(allocation.quantityBefore)} / {formatQuantity(allocation.quantityAfter)}</td>
                                    <td className="py-2 pr-3">{formatMoney(allocation.costBasisBefore, item.currency)} / {formatMoney(allocation.costBasisAfter, item.currency)}</td>
                                    <td className="py-2 pr-3">{formatMoney(allocation.grossAmount, item.currency)}</td>
                                    <td className="py-2">{formatMoney(allocation.taxAmount, item.currency)}</td>
                                  </tr>
                                ))}
                              </tbody>
                            </table>
                          </div>
                        </div>
                        <div>
                          <h4 className="mb-2 text-sm font-bold text-slate-800">{t('Audit history')}</h4>
                          <div className="space-y-2">
                            {details[item.id].auditHistory.map((audit, index) => (
                              <div key={`${audit.action}-${index}`} className="rounded-lg border border-slate-200 bg-white p-3">
                                <p className="text-xs font-semibold text-slate-800">{t(audit.action)} · {new Date(audit.createdAt).toLocaleString(getIntlLocale())}</p>
                                {audit.reason && <p className="mt-1 text-xs text-slate-500">{audit.reason}</p>}
                              </div>
                            ))}
                          </div>
                        </div>
                      </>
                    )}
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  )
}
