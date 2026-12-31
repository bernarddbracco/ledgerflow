import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react'
import { Plus, RefreshCw, Trash2 } from 'lucide-react'
import { apiFetch } from '../api'
import { getIntlLocale, useI18n } from '../i18n'

type FundInstrument = {
  id: string
  code: string
  name: string
  assetClass: 'INVESTMENT_FUND' | 'ETF' | 'REAL_ESTATE_FUND'
  currency: string
}

type PortfolioOption = { id: string; name: string; baseCurrency: string }

type ManualTaxRow = {
  id: string
  portfolioId: string
  actualIncomeTax: string
  actualIof: string
  reason: string
  evidenceReference: string
}

type FundIncomeEvent = {
  id: string
  instrumentId: string
  instrumentName: string
  currency: string
  eventType: 'INTEREST' | 'AMORTIZATION' | 'DISTRIBUTION'
  nickname: string
  recordDate: string
  paymentDate: string
  totalPu: number
  interestPercent?: number
  amortizationPercent?: number
  interestPercentMode?: 'MANUAL' | 'FUND_RULE'
  grossAmount: number
  portfoliosAffected: number
}

type Props = {
  apiBaseUrl: string
  instruments: FundInstrument[]
  portfolios: PortfolioOption[]
  onSuccess?: (message: string) => void
}

const inputClass = 'min-h-10 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100'
const buttonClass = 'inline-flex min-h-10 items-center justify-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50'
const secondaryButtonClass = 'inline-flex min-h-9 items-center justify-center gap-2 rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-semibold text-slate-600 transition hover:bg-slate-50 disabled:opacity-50'

function todayInBrazil() {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(new Date())
}

function decimalValue(value: string): number | null {
  if (!value.trim()) return null
  const parsed = Number(value.trim().replace(',', '.'))
  return Number.isFinite(parsed) ? parsed : null
}

function decimalText(value: number): string {
  if (!Number.isFinite(value)) return ''
  return value.toFixed(8).replace(/0+$/, '').replace(/\.$/, '') || '0'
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

function formatPu(value: number) {
  return new Intl.NumberFormat(getIntlLocale(), {
    minimumFractionDigits: 2,
    maximumFractionDigits: 8,
  }).format(value)
}

export default function FundIncomeEvents({
  apiBaseUrl,
  instruments,
  portfolios,
  onSuccess,
}: Props) {
  const { t } = useI18n()
  const fundInstruments = useMemo(
    () => instruments.filter(item => ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(item.assetClass)),
    [instruments],
  )
  const [instrumentId, setInstrumentId] = useState('')
  const [eventType, setEventType] = useState<FundIncomeEvent['eventType']>('INTEREST')
  const [nickname, setNickname] = useState('')
  const [announcedDate, setAnnouncedDate] = useState('')
  const [recordDate, setRecordDate] = useState(todayInBrazil)
  const [exDate, setExDate] = useState('')
  const [paymentDate, setPaymentDate] = useState(todayInBrazil)
  const [totalPu, setTotalPu] = useState('')
  const [splitMode, setSplitMode] = useState<'PU' | 'PERCENT'>('PU')
  const [splitComponent, setSplitComponent] = useState<'INTEREST' | 'AMORTIZATION'>('INTEREST')
  const [interestPu, setInterestPu] = useState('')
  const [amortizationPu, setAmortizationPu] = useState('')
  const [interestPercent, setInterestPercent] = useState('15')
  const [amortizationPercent, setAmortizationPercent] = useState('85')
  const [interestPercentMode, setInterestPercentMode] = useState<'MANUAL' | 'FUND_RULE'>('MANUAL')
  const [fundRuleInterestPercent, setFundRuleInterestPercent] = useState<number | null>(null)
  const [manualTaxRows, setManualTaxRows] = useState<ManualTaxRow[]>([])
  const [events, setEvents] = useState<FundIncomeEvent[]>([])
  const [loading, setLoading] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const selectedInstrument = fundInstruments.find(item => item.id === instrumentId)

  useEffect(() => {
    if (!instrumentId) { setFundRuleInterestPercent(null); return }
    let active = true
    apiFetch(`${apiBaseUrl}/api/instruments/${instrumentId}/fund-rules`)
      .then(async response => response.ok ? await response.json() as Array<{
        id: string; ruleCode: string; valueNumeric: number | null; unit: string;
        reviewStatus: string; effectiveFrom: string | null; effectiveTo: string | null
      }> : [])
      .then(rules => {
        if (!active) return
        const applicable = rules
          .filter(rule => rule.ruleCode === 'income_interest_percent' && rule.unit === 'PERCENTAGE'
            && rule.reviewStatus === 'CONFIRMED'
            && (!rule.effectiveFrom || rule.effectiveFrom <= paymentDate)
            && (!rule.effectiveTo || rule.effectiveTo >= paymentDate))
          .sort((a, b) => (b.effectiveFrom ?? '').localeCompare(a.effectiveFrom ?? ''))[0]
        setFundRuleInterestPercent(applicable?.valueNumeric ?? null)
      })
      .catch(() => { if (active) setFundRuleInterestPercent(null) })
    return () => { active = false }
  }, [apiBaseUrl, instrumentId, paymentDate])

  useEffect(() => {
    if (!instrumentId && fundInstruments.length > 0) {
      setInstrumentId(fundInstruments[0].id)
    }
  }, [fundInstruments, instrumentId])

  const loadEvents = useCallback(async () => {
    setLoading(true)
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/fund-income-events`)
      if (!response.ok) throw new Error(await readError(response, 'Unable to load fund income events.'))
      setEvents(await response.json() as FundIncomeEvent[])
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : t('Unable to load fund income events.'))
    } finally {
      setLoading(false)
    }
  }, [apiBaseUrl, t])

  useEffect(() => {
    void loadEvents()
  }, [loadEvents])

  function applyTotalPu(value: string, nextType = eventType, nextMode = splitMode, nextComponent = splitComponent) {
    setTotalPu(value)
    const total = decimalValue(value)
    if (total === null) return
    if (nextType === 'INTEREST') {
      setInterestPu(decimalText(total))
      setAmortizationPu('0')
      setInterestPercent('15')
      setAmortizationPercent('85')
      setInterestPercentMode('MANUAL')
      return
    }
    if (interestPercentMode === 'FUND_RULE' && fundRuleInterestPercent !== null) {
      setInterestPercent(decimalText(fundRuleInterestPercent))
      setAmortizationPercent(decimalText(100 - fundRuleInterestPercent))
    }
    if (nextMode === 'PERCENT') {
      const rate = interestPercentMode === 'FUND_RULE' && fundRuleInterestPercent !== null
        ? fundRuleInterestPercent : (decimalValue(interestPercent) ?? 15)
      const interest = total * rate / 100
      setInterestPercent(decimalText(rate))
      setAmortizationPercent(decimalText(100 - rate))
      setInterestPu(decimalText(interest))
      setAmortizationPu(decimalText(total - interest))
    } else {
      const selectedPu = decimalValue(
        nextComponent === 'INTEREST' ? interestPu : amortizationPu,
      ) ?? (nextComponent === 'INTEREST' ? total * 0.15 : total * 0.85)
      const interest = nextComponent === 'INTEREST' ? selectedPu : total - selectedPu
      setInterestPu(decimalText(interest))
      setAmortizationPu(decimalText(total - interest))
      if (total > 0) {
        const percent = interest * 100 / total
        setInterestPercent(decimalText(percent))
        setAmortizationPercent(decimalText(100 - percent))
      }
    }
  }

  function changeEventType(value: FundIncomeEvent['eventType']) {
    setEventType(value)
    if (value !== 'INTEREST') {
      setSplitMode('PERCENT')
      setSplitComponent('INTEREST')
      setInterestPercent(interestPercentMode === 'FUND_RULE' && fundRuleInterestPercent !== null
        ? decimalText(fundRuleInterestPercent) : '15')
      setAmortizationPercent(interestPercentMode === 'FUND_RULE' && fundRuleInterestPercent !== null
        ? decimalText(100 - fundRuleInterestPercent) : '85')
      applyTotalPu(totalPu, value, 'PERCENT', 'INTEREST')
      return
    }
    applyTotalPu(totalPu, value, splitMode)
  }

  function changeSplitMode(value: 'PU' | 'PERCENT') {
    setSplitMode(value)
    applyTotalPu(totalPu, eventType, value)
  }

  function changeSplitComponent(value: 'INTEREST' | 'AMORTIZATION') {
    setSplitComponent(value)
    applyTotalPu(totalPu, eventType, splitMode, value)
  }

  function changePuComponent(value: string) {
    const total = decimalValue(totalPu)
    const selected = decimalValue(value)
    if (total === null || selected === null || eventType === 'INTEREST') return
    const interest = splitComponent === 'INTEREST' ? selected : total - selected
    setInterestPu(decimalText(interest))
    setAmortizationPu(decimalText(total - interest))
    if (total > 0) {
      const percent = interest * 100 / total
      setInterestPercent(decimalText(percent))
      setAmortizationPercent(decimalText(100 - percent))
    }
  }

  function changePercentageComponent(value: string) {
    const total = decimalValue(totalPu)
    const selected = decimalValue(value)
    if (total === null || selected === null || eventType === 'INTEREST') return
    const interestRate = splitComponent === 'INTEREST' ? selected : 100 - selected
    const interest = total * interestRate / 100
    setInterestPercent(decimalText(interestRate))
    setAmortizationPercent(decimalText(100 - interestRate))
    setInterestPu(decimalText(interest))
    setAmortizationPu(decimalText(total - interest))
  }

  function changeInterestPercentMode(mode: 'MANUAL' | 'FUND_RULE') {
    setInterestPercentMode(mode)
    if (mode === 'FUND_RULE') setSplitMode('PERCENT')
    const rate = mode === 'FUND_RULE' ? fundRuleInterestPercent : 15
    if (rate === null || rate === undefined) return
    const total = decimalValue(totalPu) ?? 0
    setInterestPercent(decimalText(rate))
    setAmortizationPercent(decimalText(100 - rate))
    setInterestPu(decimalText(total * rate / 100))
    setAmortizationPu(decimalText(total - (total * rate / 100)))
  }

  useEffect(() => {
    if (interestPercentMode !== 'FUND_RULE' || fundRuleInterestPercent === null) return
    const total = decimalValue(totalPu) ?? 0
    const interest = total * fundRuleInterestPercent / 100
    setInterestPercent(decimalText(fundRuleInterestPercent))
    setAmortizationPercent(decimalText(100 - fundRuleInterestPercent))
    setInterestPu(decimalText(interest))
    setAmortizationPu(decimalText(total - interest))
  }, [interestPercentMode, fundRuleInterestPercent, totalPu])

  function updateManualTax(id: string, patch: Partial<ManualTaxRow>) {
    setManualTaxRows(current => current.map(row => row.id === id ? { ...row, ...patch } : row))
  }

  function addManualTax() {
    if (portfolios.length === 0) return
    setManualTaxRows(current => [...current, {
      id: crypto.randomUUID(),
      portfolioId: portfolios[0].id,
      actualIncomeTax: '',
      actualIof: '',
      reason: '',
      evidenceReference: '',
    }])
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedInstrument) {
      setError(t('Select a fund before registering the event.'))
      return
    }
    const total = decimalValue(totalPu)
    if (total === null || total <= 0) {
      setError(t('Total PU must be greater than zero.'))
      return
    }
    const actualTaxRows = manualTaxRows.filter(row => row.actualIncomeTax.trim() || row.actualIof.trim())
    if (new Set(actualTaxRows.map(row => row.portfolioId)).size !== actualTaxRows.length) {
      setError(t('Only one manual tax override can be entered per portfolio.'))
      return
    }
    if (actualTaxRows.some(row => !row.reason.trim())) {
      setError(t('A reason is required for each manual actual tax value.'))
      return
    }
    if (eventType !== 'INTEREST') {
      const interest = decimalValue(interestPu)
      const amortization = decimalValue(amortizationPu)
      if (interest === null || amortization === null || interest < 0 || amortization < 0
          || Math.abs(interest + amortization - total) > 0.00000001) {
        setError(t('Interest PU plus amortization PU must equal total PU.'))
        return
      }
    }

    setSubmitting(true)
    setError(null)
    try {
      const body = {
        instrumentId: selectedInstrument.id,
        eventType,
        nickname: nickname.trim(),
        announcedDate: announcedDate || null,
        recordDate,
        exDate: exDate || null,
        paymentDate,
        currency: selectedInstrument.currency,
        totalPu,
        interestPu: eventType === 'INTEREST' ? totalPu : splitMode === 'PU' ? interestPu : null,
        amortizationPu: eventType === 'INTEREST' ? '0' : splitMode === 'PU' ? amortizationPu : null,
        interestPercent: eventType === 'INTEREST' ? '100' : splitMode === 'PERCENT' ? interestPercent : null,
        amortizationPercent: eventType === 'INTEREST' ? '0' : splitMode === 'PERCENT' ? amortizationPercent : null,
        interestPercentMode: eventType === 'INTEREST' ? 'MANUAL' : interestPercentMode,
        manualTaxes: actualTaxRows.map(row => ({
          portfolioId: row.portfolioId,
          actualIncomeTax: row.actualIncomeTax.trim() || null,
          actualIof: row.actualIof.trim() || null,
          reason: row.reason.trim(),
          evidenceReference: row.evidenceReference.trim() || null,
        })),
      }
      const response = await apiFetch(`${apiBaseUrl}/api/fund-income-events`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Idempotency-Key': crypto.randomUUID(),
        },
        body: JSON.stringify(body),
      })
      if (!response.ok) throw new Error(await readError(response, 'Unable to record fund income event.'))
      setNickname('')
      setTotalPu('')
      setInterestPu('')
      setAmortizationPu('')
      setInterestPercent('100')
      setAmortizationPercent('0')
      setManualTaxRows([])
      await loadEvents()
      onSuccess?.(t('Fund income event recorded successfully.'))
    } catch (submitError) {
      setError(submitError instanceof Error ? t(submitError.message) : t('Unable to record fund income event.'))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="space-y-5">
      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
        <div className="border-b border-slate-100 px-5 py-4">
          <h3 className="text-base font-bold text-slate-950">{t('Fund income and amortization events')}</h3>
          <p className="mt-1 text-sm text-slate-500">
            {t('Register fund interest, amortization or combined distributions across the owner’s eligible portfolios.')}
          </p>
        </div>
        <form onSubmit={submit} className="space-y-5 p-5">
          {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
          {fundInstruments.length === 0 ? (
            <p className="rounded-xl bg-slate-50 p-4 text-sm text-slate-600">
              {t('Add an investment fund, ETF or real estate fund before registering income events.')}
            </p>
          ) : (
            <>
              <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
                <label className="block min-w-0 xl:col-span-2">
                  <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t('Fund / instrument')}</span>
                  <select className={inputClass} value={instrumentId} onChange={event => setInstrumentId(event.target.value)} required>
                    {fundInstruments.map(item => <option key={item.id} value={item.id}>{item.code} — {item.name}</option>)}
                  </select>
                </label>
                <label className="block min-w-0">
                  <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t('Event type')}</span>
                  <select className={inputClass} value={eventType} onChange={event => changeEventType(event.target.value as FundIncomeEvent['eventType'])}>
                    <option value="INTEREST">{t('Interest only')}</option>
                    <option value="AMORTIZATION">{t('Amortization (interest + principal)')}</option>
                    <option value="DISTRIBUTION">{t('Interest + amortization')}</option>
                  </select>
                </label>
                <label className="block min-w-0">
                  <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t('Event nickname')}</span>
                  <input className={inputClass} value={nickname} onChange={event => setNickname(event.target.value)} maxLength={200} required placeholder={t('e.g. December distribution')} />
                </label>
              </div>

              <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
                <label className="block min-w-0">
                  <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t('Announcement date')}</span>
                  <input type="date" className={inputClass} value={announcedDate} onChange={event => setAnnouncedDate(event.target.value)} />
                </label>
                <label className="block min-w-0">
                  <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t('Record date')}</span>
                  <input type="date" className={inputClass} value={recordDate} onChange={event => setRecordDate(event.target.value)} required />
                </label>
                <label className="block min-w-0">
                  <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t('Ex-date')}</span>
                  <input type="date" className={inputClass} value={exDate} onChange={event => setExDate(event.target.value)} />
                </label>
                <label className="block min-w-0">
                  <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t('Payment date')}</span>
                  <input type="date" className={inputClass} value={paymentDate} onChange={event => setPaymentDate(event.target.value)} required />
                </label>
              </div>

              <div className="rounded-xl border border-blue-100 bg-blue-50/60 p-4">
                <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
                  <label className="block min-w-0">
                    <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Total PU (amount per unit)')}</span>
                    <input type="number" min="0.00000001" step="0.00000001" className={inputClass}
                      value={totalPu} onChange={event => applyTotalPu(event.target.value)} required />
                  </label>
                  {eventType !== 'INTEREST' && (
                    <label className="block min-w-0">
                      <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Interest percentage source')}</span>
                      <select className={inputClass} value={interestPercentMode}
                        onChange={event => changeInterestPercentMode(event.target.value as 'MANUAL' | 'FUND_RULE')}>
                        <option value="MANUAL">{t('Manual percentage (15% default)')}</option>
                        <option value="FUND_RULE">{t('Follow confirmed fund rule')}</option>
                      </select>
                    </label>
                  )}
                  {eventType !== 'INTEREST' && interestPercentMode === 'FUND_RULE' && (
                    <div className="rounded-lg border border-slate-200 bg-white p-3 text-xs text-slate-600">
                      {fundRuleInterestPercent === null
                        ? t('No confirmed income interest percentage rule is effective on the payment date.')
                        : t('Following confirmed fund rule') + ': ' + decimalText(fundRuleInterestPercent) + '%'}
                    </div>
                  )}
                  {eventType !== 'INTEREST' && (
                    <label className="block min-w-0">
                      <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Split input mode')}</span>
                      <select disabled={interestPercentMode === 'FUND_RULE'} className={inputClass} value={splitMode} onChange={event => changeSplitMode(event.target.value as 'PU' | 'PERCENT')}>
                        <option value="PU">{t('Enter by PU')}</option>
                        <option value="PERCENT">{t('Enter by percentage')}</option>
                      </select>
                    </label>
                  )}
                  {eventType !== 'INTEREST' && (
                    <label className="block min-w-0">
                      <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Component to enter')}</span>
                      <select disabled={interestPercentMode === 'FUND_RULE'} className={inputClass} value={splitComponent}
                        onChange={event => changeSplitComponent(event.target.value as 'INTEREST' | 'AMORTIZATION')}>
                        <option value="INTEREST">{t('Interest component')}</option>
                        <option value="AMORTIZATION">{t('Amortization component')}</option>
                      </select>
                    </label>
                  )}
                  {eventType !== 'INTEREST' && splitMode === 'PU' && (
                    <label className="block min-w-0">
                      <span className="mb-1.5 block text-xs font-semibold text-slate-700">
                        {t(splitComponent === 'INTEREST' ? 'Interest PU' : 'Amortization PU')}
                      </span>
                      <input type="number" min="0" step="0.00000001" className={inputClass}
                        value={splitComponent === 'INTEREST' ? interestPu : amortizationPu}
                        onChange={event => changePuComponent(event.target.value)} />
                    </label>
                  )}
                  {eventType !== 'INTEREST' && splitMode === 'PERCENT' && (
                    <label className="block min-w-0">
                      <span className="mb-1.5 block text-xs font-semibold text-slate-700">
                        {t(splitComponent === 'INTEREST' ? 'Interest percentage' : 'Amortization percentage')}
                      </span>
                      <input type="number" min="0" max="100" step="0.000001" className={inputClass}
                        disabled={interestPercentMode === 'FUND_RULE'}
                        value={splitComponent === 'INTEREST' ? interestPercent : amortizationPercent}
                        onChange={event => changePercentageComponent(event.target.value)} />
                    </label>
                  )}
                  {(eventType === 'INTEREST' || splitMode === 'PERCENT' || splitComponent === 'AMORTIZATION') && (
                    <div className="min-w-0">
                      <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Interest PU')}</span>
                      <div className="flex min-h-10 items-center rounded-lg border border-slate-200 bg-white px-3 text-sm text-slate-700">
                        {formatPu(decimalValue(interestPu) ?? (eventType === 'INTEREST' ? decimalValue(totalPu) ?? 0 : 0))}
                      </div>
                    </div>
                  )}
                  {(eventType === 'INTEREST' || splitMode === 'PERCENT' || splitComponent === 'INTEREST') && (
                    <div className="min-w-0">
                      <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Amortization PU')}</span>
                      <div className="flex min-h-10 items-center rounded-lg border border-slate-200 bg-white px-3 text-sm text-slate-700">
                        {formatPu(decimalValue(amortizationPu) ?? (eventType === 'AMORTIZATION' ? decimalValue(totalPu) ?? 0 : 0))}
                      </div>
                    </div>
                  )}
                  <div className="min-w-0">
                    <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('PU reconciliation')}</span>
                    <div className="flex min-h-10 items-center rounded-lg border border-slate-200 bg-white px-3 text-sm font-semibold text-slate-700">
                      {formatPu((decimalValue(interestPu) ?? 0) + (decimalValue(amortizationPu) ?? 0))}
                      <span className="ml-2 text-xs font-normal text-slate-500">/ {formatPu(decimalValue(totalPu) ?? 0)}</span>
                    </div>
                  </div>
                </div>
                <p className="mt-3 text-xs leading-5 text-slate-600">
                  {t('Gross proceeds are calculated as eligible quantity × total PU. Interest PU is taxable under the applicable fund rule; amortization PU reduces remaining lot cost basis without reducing units.')}
                </p>
              </div>

              <div className="space-y-3 rounded-xl border border-slate-200 p-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <h4 className="text-sm font-bold text-slate-800">{t('Manual actual tax overrides')}</h4>
                    <p className="mt-1 text-xs text-slate-500">{t('Optional for onshore funds held by Brazilian resident individuals. Offshore funds, institutional investors and non-residents require manually confirmed actual IR/IOF and a reason; calculated values remain stored separately and all overrides are audited.')}</p>
                  </div>
                  <button type="button" className={secondaryButtonClass} onClick={addManualTax} disabled={portfolios.length === 0}>
                    <Plus size={14} /> {t('Add portfolio tax override')}
                  </button>
                </div>
                {manualTaxRows.map(row => (
                  <div key={row.id} className="grid gap-3 rounded-lg bg-slate-50 p-3 md:grid-cols-2 xl:grid-cols-6">
                    <label className="block min-w-0 xl:col-span-2">
                      <span className="mb-1 block text-xs font-semibold text-slate-600">{t('Portfolio')}</span>
                      <select className={inputClass} value={row.portfolioId} onChange={event => updateManualTax(row.id, { portfolioId: event.target.value })}>
                        {portfolios.map(portfolio => <option key={portfolio.id} value={portfolio.id}>{portfolio.name}</option>)}
                      </select>
                    </label>
                    <label className="block min-w-0">
                      <span className="mb-1 block text-xs font-semibold text-slate-600">{t('Actual IR')}</span>
                      <input type="number" min="0" step="0.00000001" className={inputClass} value={row.actualIncomeTax}
                        onChange={event => updateManualTax(row.id, { actualIncomeTax: event.target.value })} />
                    </label>
                    <label className="block min-w-0">
                      <span className="mb-1 block text-xs font-semibold text-slate-600">{t('Actual IOF')}</span>
                      <input type="number" min="0" step="0.00000001" className={inputClass} value={row.actualIof}
                        onChange={event => updateManualTax(row.id, { actualIof: event.target.value })} />
                    </label>
                    <label className="block min-w-0 xl:col-span-2">
                      <span className="mb-1 block text-xs font-semibold text-slate-600">{t('Reason')}</span>
                      <input className={inputClass} value={row.reason} maxLength={1000}
                        onChange={event => updateManualTax(row.id, { reason: event.target.value })} />
                    </label>
                    <label className="block min-w-0 xl:col-span-5">
                      <span className="mb-1 block text-xs font-semibold text-slate-600">{t('Evidence reference')}</span>
                      <input className={inputClass} value={row.evidenceReference} maxLength={1500}
                        onChange={event => updateManualTax(row.id, { evidenceReference: event.target.value })} />
                    </label>
                    <div className="flex items-end justify-end">
                      <button type="button" className={secondaryButtonClass} onClick={() => setManualTaxRows(current => current.filter(item => item.id !== row.id))}>
                        <Trash2 size={14} /> {t('Remove')}
                      </button>
                    </div>
                  </div>
                ))}
              </div>

              <div className="flex flex-wrap items-center justify-between gap-3">
                <p className="max-w-2xl text-xs text-slate-500">
                  {t('The event is applied to every eligible portfolio owned by this user. Historical amortization is blocked when later lot disposals require transaction reprocessing.')}
                </p>
                <button type="submit" className={buttonClass} disabled={submitting || !selectedInstrument}>
                  {submitting ? t('Recording event...') : t('Register fund income event')}
                </button>
              </div>
            </>
          )}
        </form>
      </section>

      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 px-5 py-4">
          <div>
            <h3 className="text-base font-bold text-slate-950">{t('Registered fund income events')}</h3>
            <p className="mt-1 text-sm text-slate-500">{t('Event history across all portfolios owned by this user.')}</p>
          </div>
          <button type="button" className={secondaryButtonClass} onClick={() => void loadEvents()} disabled={loading}>
            <RefreshCw size={14} className={loading ? 'animate-spin' : ''} /> {t('Refresh')}
          </button>
        </div>
        {events.length === 0 ? (
          <p className="p-5 text-sm text-slate-500">{loading ? t('Loading events...') : t('No fund income events recorded yet.')}</p>
        ) : (
          <div className="divide-y divide-slate-100">
            {events.map(item => (
              <div key={item.id} className="grid gap-2 px-5 py-4 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center">
                <div className="min-w-0">
                  <p className="truncate text-sm font-semibold text-slate-800">{item.nickname}</p>
                  <p className="mt-1 text-xs text-slate-500">{item.instrumentName} · {t(item.eventType)} · {t('Record date')}: {item.recordDate} · {t('Payment date')}: {item.paymentDate}</p>
                  <p className="mt-1 text-xs text-slate-500">{t('Affected portfolios')}: {item.portfoliosAffected} · {t('Total PU')}: {formatPu(Number(item.totalPu))}</p>
                  <p className="mt-1 text-xs text-slate-500">{t('Interest percentage')}: {item.interestPercent == null ? '—' : `${formatPu(Number(item.interestPercent))}%`} · {t(item.interestPercentMode ?? 'MANUAL')}</p>
                </div>
                <p className="text-sm font-bold tabular-nums text-slate-900">{formatMoney(Number(item.grossAmount), item.currency)}</p>
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  )
}
