import { useCallback, useEffect, useMemo, useState } from 'react'
import { Activity, AlertTriangle, CalendarClock, Clock3, History, RefreshCw } from 'lucide-react'
import { apiFetch } from '../api'
import { getIntlLocale, useI18n } from '../i18n'

type Portfolio = { id: string; name: string; baseCurrency: string; status: string }
type Run = {
  id: string; fromDate: string; toDate: string; reason: string; triggerType: string; status: string
  affectedPositionsCount: number; createdVersionsCount: number; errorDetails: string | null
  startedAt: string | null; completedAt: string | null
}
type Coverage = {
  instrumentId: string; instrumentCode: string | null; instrumentName: string | null; firstPositionDate: string; priceObservationCount: number
  carriedForwardCandidateDays: number; noPriorPriceCandidateDays: number; unverifiedWeekdays: string[]
}
type Preflight = {
  endDate: string; sourceEventCount: number; priceObservationCount: number; instrumentCount: number
  unverifiedWeekdayCount: number; carriedForwardCandidateDays: number; noPriorPriceCandidateDays: number
  exchangeHolidayCalendarVerified: boolean; instruments: Coverage[]
}
type Invalidation = { instrumentId: string; instrumentCode: string | null; instrumentName: string | null; earliestReferenceDate: string; latestPriceReferenceDate: string; priceSource: string; reason: string }
type Snapshot = {
  id: string; instrumentId: string; instrumentCode: string | null; instrumentName: string | null; assetClass: string | null; referenceDate: string; quantity: number; averageCost: number
  costBasis: number; closingPrice: number | null; marketValue: number | null; realizedPnl: number
  unrealizedPnl: number | null; purchaseAmount: number; saleAmount: number
  cashDistributionsReceivedAmount: number; currency: string; qualityStatus: string; currentVersionId: string | null
}
type Version = {
  id: string; versionNumber: number; snapshotType: string; quantity: number; averageCost: number
  costBasis: number; closingPrice: number | null; marketValue: number | null; realizedPnl: number
  unrealizedPnl: number | null; currency: string; qualityStatus: string; sourceFingerprint: string
  priceReferenceId: string | null; priceSource: string | null; priceValue: number | null
  priceCurrency: string | null; priceEffectiveAt: string | null; priceRecordedAt: string | null
  recalculationRunId: string | null; supersedesVersionId: string | null
  calculatedAt: string; recordedAt: string
}

function localDateValue(date: Date) {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}
function shiftDate(value: string, years: number) {
  const date = new Date(`${value}T12:00:00`)
  date.setFullYear(date.getFullYear() + years)
  return localDateValue(date)
}
function number(value: number | null, locale: string) {
  if (value === null || value === undefined) return '—'
  return new Intl.NumberFormat(locale, { minimumFractionDigits: 2, maximumFractionDigits: 8 }).format(value)
}
function dateLabel(value: string | null, locale: string) {
  return value ? new Date(`${value.slice(0, 10)}T12:00:00`).toLocaleDateString(locale) : '—'
}

export default function HistoricalSnapshots({ apiBaseUrl = '' }: { apiBaseUrl?: string }) {
  const { t } = useI18n()
  const today = useMemo(() => localDateValue(new Date()), [])
  const [portfolios, setPortfolios] = useState<Portfolio[]>([])
  const [portfolioId, setPortfolioId] = useState('')
  const [endDate, setEndDate] = useState(today)
  const [fromDate, setFromDate] = useState(shiftDate(today, -1))
  const [preflight, setPreflight] = useState<Preflight | null>(null)
  const [acceptedCalendarWarning, setAcceptedCalendarWarning] = useState(false)
  const [runs, setRuns] = useState<Run[]>([])
  const [invalidations, setInvalidations] = useState<Invalidation[]>([])
  const [snapshots, setSnapshots] = useState<Snapshot[]>([])
  const [versions, setVersions] = useState<Version[]>([])
  const [selectedSnapshot, setSelectedSnapshot] = useState<Snapshot | null>(null)
  const [loading, setLoading] = useState(false)
  const [preflighting, setPreflighting] = useState(false)
  const [processing, setProcessing] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const base = `${apiBaseUrl}/api/portfolios/${portfolioId}/snapshot-history`
  const loadRuns = useCallback(async () => {
    if (!portfolioId) return
    const response = await apiFetch(`${base}/runs`)
    if (!response.ok) throw new Error(t('Unable to load snapshot runs.'))
    setRuns(await response.json() as Run[])
  }, [base, portfolioId, t])

  const loadSnapshots = useCallback(async () => {
    if (!portfolioId || !fromDate || !endDate) return
    const params = new URLSearchParams({ fromDate, toDate: endDate })
    const response = await apiFetch(`${base}/snapshots?${params.toString()}`)
    if (!response.ok) throw new Error(t('Unable to load historical snapshots.'))
    setSnapshots(await response.json() as Snapshot[])
  }, [base, endDate, fromDate, portfolioId, t])

  const loadInvalidations = useCallback(async () => {
    if (!portfolioId) return
    const response = await apiFetch(`${base}/invalidations`)
    if (!response.ok) throw new Error(t('Unable to load pending price recalculations.'))
    setInvalidations(await response.json() as Invalidation[])
  }, [base, portfolioId, t])

  useEffect(() => {
    let active = true
    apiFetch(`${apiBaseUrl}/api/portfolios`)
      .then(async response => {
        if (!response.ok) throw new Error(t('Unable to load portfolios.'))
        return await response.json() as Portfolio[]
      })
      .then(data => {
        if (!active) return
        const activePortfolios = data.filter(item => item.status === 'ACTIVE')
        setPortfolios(activePortfolios)
        setPortfolioId(current => current || activePortfolios[0]?.id || '')
      })
      .catch(reason => { if (active) setError(reason instanceof Error ? reason.message : t('An unexpected error occurred.')) })
    return () => { active = false }
  }, [apiBaseUrl, t])

  useEffect(() => {
    if (!portfolioId) return
    let active = true
    setLoading(true)
    Promise.all([loadRuns(), loadSnapshots(), loadInvalidations()])
      .catch(reason => { if (active) setError(reason instanceof Error ? reason.message : t('An unexpected error occurred.')) })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [portfolioId, loadRuns, loadSnapshots, loadInvalidations, t])

  useEffect(() => {
    const activeRun = runs.some(run => run.status === 'PENDING' || run.status === 'RUNNING')
    if (!activeRun) return
    const timer = window.setInterval(() => {
      void Promise.all([loadRuns(), loadSnapshots(), loadInvalidations()]).catch(() => undefined)
    }, 2500)
    return () => window.clearInterval(timer)
  }, [runs, loadRuns, loadSnapshots, loadInvalidations])

  async function runPreflight() {
    if (!portfolioId || !endDate) return
    setPreflighting(true)
    setError(null)
    setPreflight(null)
    setAcceptedCalendarWarning(false)
    try {
      const response = await apiFetch(`${base}/preflight`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ endDate }),
      })
      if (!response.ok) throw new Error(t('Unable to check historical price coverage.'))
      setPreflight(await response.json() as Preflight)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('An unexpected error occurred.'))
    } finally {
      setPreflighting(false)
    }
  }

  async function processSnapshots() {
    if (!portfolioId || !preflight) return
    setProcessing(true)
    setError(null)
    try {
      const response = await apiFetch(`${base}/runs`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ endDate, acceptUnverifiedCalendar: acceptedCalendarWarning }),
      })
      if (!response.ok) {
        const payload = await response.json().catch(() => null) as { message?: string } | null
        throw new Error(payload?.message || t('Unable to start snapshot processing.'))
      }
      const run = await response.json() as Run
      setRuns(current => [run, ...current.filter(item => item.id !== run.id)])
      await loadRuns()
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('An unexpected error occurred.'))
    } finally {
      setProcessing(false)
    }
  }


  async function reprocessInstrument(invalidation: Invalidation) {
    if (!portfolioId) return
    if (!preflight) {
      await runPreflight()
      return
    }
    setProcessing(true)
    setError(null)
    try {
      const response = await apiFetch(`${base}/invalidations/${invalidation.instrumentId}/reprocess`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ endDate, acceptUnverifiedCalendar: acceptedCalendarWarning }),
      })
      if (!response.ok) {
        const payload = await response.json().catch(() => null) as { message?: string } | null
        throw new Error(payload?.message || t('Unable to start targeted recalculation.'))
      }
      const run = await response.json() as Run
      setRuns(current => [run, ...current.filter(item => item.id !== run.id)])
      await Promise.all([loadRuns(), loadInvalidations()])
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('An unexpected error occurred.'))
    } finally {
      setProcessing(false)
    }
  }

  async function showVersions(snapshot: Snapshot) {
    setSelectedSnapshot(snapshot)
    setVersions([])
    try {
      const response = await apiFetch(`${base}/snapshots/${snapshot.instrumentId}/${snapshot.referenceDate}/versions`)
      if (!response.ok) throw new Error(t('Unable to load snapshot versions.'))
      setVersions(await response.json() as Version[])
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('An unexpected error occurred.'))
    }
  }

  const moneyLocale = getIntlLocale()
  const activeRuns = runs.filter(run => run.status === 'PENDING' || run.status === 'RUNNING').length

  return (
    <div className="space-y-6">
      <section className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-6">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <div className="flex items-center gap-2"><History className="text-blue-600" size={21} /><h3 className="text-lg font-bold">{t('Historical snapshots')}</h3></div>
            <p className="mt-1 text-sm text-slate-500">{t('Review daily position history, inspect data quality and run manual recalculations.')}</p>
          </div>
          <button type="button" onClick={() => { void Promise.all([loadRuns(), loadSnapshots(), loadInvalidations()]) }} disabled={loading || !portfolioId}
            className="inline-flex min-h-10 items-center gap-2 rounded-xl border border-slate-300 px-3 py-2 text-sm font-semibold text-slate-700 disabled:opacity-50">
            <RefreshCw size={16} />{t('Refresh')}
          </button>
        </div>
        <div className="mt-5 grid gap-4 sm:grid-cols-3">
          <label className="text-sm font-medium text-slate-700">{t('Portfolio')}
            <select value={portfolioId} onChange={event => { setPortfolioId(event.target.value); setPreflight(null); setSelectedSnapshot(null) }}
              className="mt-2 min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3">
              <option value="">{t('Select a portfolio')}</option>
              {portfolios.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
            </select>
          </label>
          <label className="text-sm font-medium text-slate-700">{t('End date for processing')}
            <input type="date" value={endDate} max={today} onChange={event => { const value = event.target.value; setEndDate(value); setFromDate(current => current > value ? value : current); setPreflight(null) }}
              className="mt-2 min-h-11 w-full rounded-xl border border-slate-300 px-3" />
          </label>
          <div className="flex items-end">
            <button type="button" onClick={() => void runPreflight()} disabled={!portfolioId || !endDate || preflighting || processing}
              className="inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-xl border border-blue-200 bg-blue-50 px-4 py-2 text-sm font-semibold text-blue-700 disabled:opacity-50">
              <CalendarClock size={17} />{preflighting ? t('Checking coverage...') : t('Check price coverage')}
            </button>
          </div>
        </div>
        {error && <div role="alert" className="mt-4 rounded-xl border border-red-200 bg-red-50 p-3 text-sm text-red-700">{t(error)}</div>}
        {preflight && (
          <div className="mt-5 rounded-xl border border-amber-200 bg-amber-50 p-4">
            <div className="flex items-start gap-2"><AlertTriangle className="mt-0.5 shrink-0 text-amber-700" size={18} />
              <div className="min-w-0">
                <p className="font-semibold text-amber-900">{t('Price coverage review')}</p>
                <p className="mt-1 text-sm text-amber-900">{t('The exchange holiday calendar is not configured. Weekdays without an exact quote are shown as unverified candidates, not confirmed missing prices. Review exchange holidays before continuing.')}</p>
              </div>
            </div>
            <div className="mt-4 grid gap-3 sm:grid-cols-4">
              <CoverageMetric label={t('Instruments')} value={preflight.instrumentCount} />
              <CoverageMetric label={t('Source events')} value={preflight.sourceEventCount} />
              <CoverageMetric label={t('Unverified weekdays')} value={preflight.unverifiedWeekdayCount} />
              <CoverageMetric label={t('No prior price')} value={preflight.noPriorPriceCandidateDays} />
            </div>
            <div className="mt-4 space-y-2">
              {preflight.instruments.map(item => (
                <div key={item.instrumentId} className="rounded-lg border border-amber-200/70 bg-white/70 p-3 text-xs text-slate-700">
                  <div className="flex flex-wrap justify-between gap-2"><span className="font-semibold">{item.instrumentCode ?? item.instrumentId}</span><span className="ml-2 text-slate-500">{item.instrumentName ?? item.instrumentId}</span><span>{t('First position')}: {dateLabel(item.firstPositionDate, moneyLocale)}</span></div>
                  <p className="mt-1">{t('Price observations')}: {item.priceObservationCount} · {t('Carried-forward candidates')}: {item.carriedForwardCandidateDays} · {t('No prior price')}: {item.noPriorPriceCandidateDays}</p>
                  {item.unverifiedWeekdays.length > 0 && <p className="mt-1 text-xs text-amber-800">{item.unverifiedWeekdays.slice(0, 10).map(value => dateLabel(value, moneyLocale)).join(' · ')}{item.unverifiedWeekdays.length > 10 ? ` · +${item.unverifiedWeekdays.length - 10}` : ''}</p>}
                  {item.unverifiedWeekdays.length > 0 && <p className="mt-1 break-words text-amber-800">{item.unverifiedWeekdays.slice(0, 12).map(value => dateLabel(value, moneyLocale)).join(', ')}{item.unverifiedWeekdays.length > 12 ? '…' : ''}</p>}
                </div>
              ))}
            </div>
            <label className="mt-4 flex items-start gap-2 text-sm text-amber-950">
              <input type="checkbox" checked={acceptedCalendarWarning} onChange={event => setAcceptedCalendarWarning(event.target.checked)} className="mt-1" />
              <span>{t('I reviewed the unverified weekdays and authorize processing with any resulting incomplete snapshots clearly marked.')}</span>
            </label>
            <button type="button" onClick={() => void processSnapshots()} disabled={!acceptedCalendarWarning || processing || preflighting || activeRuns > 0}
              className="mt-4 inline-flex min-h-11 items-center gap-2 rounded-xl bg-blue-600 px-5 py-2.5 text-sm font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50">
              <Activity size={17} />{processing ? t('Starting...') : t('Process snapshots')}
            </button>
          </div>
        )}
      </section>

      <section className="rounded-2xl border border-slate-200 bg-white">
        <div className="border-b border-slate-100 p-5"><h3 className="font-bold">{t('Pending price recalculations')}</h3><p className="mt-1 text-xs text-slate-500">{t('A historical price change can affect this asset from the first published snapshot on or after the changed price date.')}</p></div>
        {invalidations.length === 0 ? <p className="p-5 text-sm text-slate-500">{t('No pending price recalculations.')}</p> : <div className="divide-y divide-slate-100">
          {invalidations.map(item => <div key={item.instrumentId} className="flex flex-wrap items-center justify-between gap-3 p-4">
            <div className="min-w-0"><p className="font-semibold">{item.instrumentCode ?? item.instrumentId} · {item.instrumentName ?? item.instrumentId}</p><p className="mt-1 text-xs text-slate-500">{t('Reprocess from')} {dateLabel(item.earliestReferenceDate, moneyLocale)} · {t('Price reference date')}: {dateLabel(item.latestPriceReferenceDate, moneyLocale)} · {item.priceSource}</p><p className="mt-1 text-xs text-slate-500">{t(item.reason)}</p></div>
            <button type="button" onClick={() => void reprocessInstrument(item)} disabled={processing || activeRuns > 0 || !preflight || !acceptedCalendarWarning}
              className="min-h-10 rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50">{t('Reprocess from')} {dateLabel(item.earliestReferenceDate, moneyLocale)}</button>
          </div>)}
        </div>}
      </section>

      <section className="rounded-2xl border border-slate-200 bg-white">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 p-5">
          <div><h3 className="font-bold">{t('Processing history')}</h3><p className="mt-1 text-xs text-slate-500">{t('Manual runs and their publication results.')}</p></div>
          {activeRuns > 0 && <span className="inline-flex items-center gap-2 rounded-full bg-blue-50 px-3 py-1 text-xs font-semibold text-blue-700"><Clock3 size={14} />{activeRuns} {t('active')}</span>}
        </div>
        {runs.length === 0 ? <p className="p-6 text-center text-sm text-slate-500">{loading ? t('Loading...') : t('No snapshot runs yet.')}</p> : (
          <div className="divide-y divide-slate-100">
            {runs.map(run => <div key={run.id} className="flex flex-wrap items-center justify-between gap-3 p-4">
              <div className="min-w-0"><p className="text-sm font-semibold">{dateLabel(run.fromDate, moneyLocale)} – {dateLabel(run.toDate, moneyLocale)}</p><p className="mt-1 text-xs text-slate-500">{t(run.reason)} · {run.id.slice(0, 8)}</p>{run.errorDetails && <p className="mt-1 text-xs text-red-600">{run.errorDetails}</p>}</div>
              <div className="text-right"><p className="text-sm font-semibold">{t(run.status)}</p><p className="mt-1 text-xs text-slate-500">{run.affectedPositionsCount} {t('snapshots')} · {run.createdVersionsCount} {t('new versions')}</p></div>
            </div>)}
          </div>
        )}
      </section>

      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 p-5">
          <div><h3 className="font-bold">{t('Daily position snapshots')}</h3><p className="mt-1 text-xs text-slate-500">{t('Select a row to inspect its immutable version history.')}</p></div>
          <div className="flex flex-wrap gap-2">
            <label className="text-xs text-slate-500">{t('From')} <input type="date" value={fromDate} max={endDate} onChange={event => setFromDate(event.target.value)} className="ml-1 rounded-lg border border-slate-300 px-2 py-1.5 text-sm text-slate-700" /></label>
            <label className="text-xs text-slate-500">{t('To')} <input type="date" value={endDate} max={today} onChange={event => { setEndDate(event.target.value); setPreflight(null) }} className="ml-1 rounded-lg border border-slate-300 px-2 py-1.5 text-sm text-slate-700" /></label>
            <button type="button" onClick={() => void loadSnapshots()} className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm font-semibold">{t('Apply')}</button>
          </div>
        </div>
        {snapshots.length === 0 ? <p className="p-8 text-center text-sm text-slate-500">{loading ? t('Loading...') : t('No snapshots found for this period.')}</p> : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[1050px] text-left text-sm">
              <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr>
                <th className="px-4 py-3">{t('Date')}</th><th className="px-4 py-3">{t('Instrument')}</th><th className="px-4 py-3">{t('Quantity')}</th><th className="px-4 py-3">{t('Average cost')}</th><th className="px-4 py-3">{t('Price')}</th><th className="px-4 py-3">{t('Market value')}</th><th className="px-4 py-3">{t('Quality')}</th><th className="px-4 py-3">{t('Versions')}</th>
              </tr></thead>
              <tbody>{snapshots.map(item => <tr key={item.id} className="border-t border-slate-100 hover:bg-slate-50">
                <td className="whitespace-nowrap px-4 py-3">{dateLabel(item.referenceDate, moneyLocale)}</td><td className="px-4 py-3"><span className="font-semibold">{item.instrumentCode ?? item.instrumentId.slice(0, 12)}</span><span className="ml-2 text-xs text-slate-500">{item.instrumentName ?? item.instrumentId}</span></td><td className="px-4 py-3">{number(item.quantity, moneyLocale)}</td><td className="px-4 py-3">{number(item.averageCost, moneyLocale)} {item.currency}</td><td className="px-4 py-3">{number(item.closingPrice, moneyLocale)}</td><td className="px-4 py-3">{number(item.marketValue, moneyLocale)} {item.currency}</td>
                <td className="px-4 py-3"><span className={`rounded-full px-2 py-1 text-xs font-semibold ${item.qualityStatus === 'COMPLETE' ? 'bg-green-50 text-green-700' : 'bg-amber-50 text-amber-700'}`}>{t(item.qualityStatus)}</span></td>
                <td className="px-4 py-3"><button type="button" onClick={() => void showVersions(item)} className="font-semibold text-blue-700 hover:underline">{t('View history')}</button></td>
              </tr>)}</tbody>
            </table>
          </div>
        )}
      </section>

      {selectedSnapshot && <section className="rounded-2xl border border-slate-200 bg-white p-5">
        <div className="flex flex-wrap items-center justify-between gap-2"><div><h3 className="font-bold">{t('Immutable version history')}</h3><p className="mt-1 text-xs text-slate-500">{selectedSnapshot.instrumentCode ?? selectedSnapshot.instrumentId} · {selectedSnapshot.instrumentName ?? selectedSnapshot.instrumentId} · {dateLabel(selectedSnapshot.referenceDate, moneyLocale)}</p></div><button type="button" onClick={() => { setSelectedSnapshot(null); setVersions([]) }} className="text-sm font-semibold text-slate-500">{t('Close')}</button></div>
        {versions.length === 0 ? <p className="py-5 text-sm text-slate-500">{t('No version records found.')}</p> : <div className="mt-4 space-y-3">{versions.map(version => <div key={version.id} className="rounded-xl border border-slate-200 p-4">
          <div className="flex flex-wrap justify-between gap-2"><p className="font-semibold">{t('Version')} {version.versionNumber} · {t(version.snapshotType)}</p><span className="text-xs text-slate-500">{t(version.qualityStatus)}</span></div>
          <p className="mt-2 text-sm">{t('Quantity')}: {number(version.quantity, moneyLocale)} · {t('Cost basis')}: {number(version.costBasis, moneyLocale)} {version.currency} · {t('Price')}: {number(version.priceValue, moneyLocale)} {version.priceCurrency ?? ''} · {t('Market value')}: {number(version.marketValue, moneyLocale)}</p>
          <p className="mt-1 break-all text-xs text-slate-500">{t('Price source')}: {version.priceSource ?? '—'} · {t('Price reference')}: {version.priceReferenceId ?? '—'}</p>
          <p className="mt-1 text-xs text-slate-500">{t('Price effective at')}: {version.priceEffectiveAt ? new Date(version.priceEffectiveAt).toLocaleString(moneyLocale) : '—'} · {t('Price recorded at')}: {version.priceRecordedAt ? new Date(version.priceRecordedAt).toLocaleString(moneyLocale) : '—'}</p>
          <p className="mt-1 text-xs text-slate-500">{t('Calculated at')}: {new Date(version.calculatedAt).toLocaleString(moneyLocale)} · {t('Recorded at')}: {new Date(version.recordedAt).toLocaleString(moneyLocale)}</p>
          <p className="mt-1 break-all font-mono text-[10px] text-slate-400">{version.sourceFingerprint}</p>
        </div>)}</div>}
      </section>}
    </div>
  )
}

function CoverageMetric({ label, value }: { label: string; value: number }) {
  return <div className="rounded-lg border border-amber-200/70 bg-white/70 p-3"><p className="text-xs text-slate-500">{label}</p><p className="mt-1 text-xl font-bold text-slate-900">{value}</p></div>
}
