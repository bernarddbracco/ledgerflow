import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { apiFetch } from '../api'
import { getIntlLocale, useI18n } from '../i18n'

type ReferenceIndex = {
  id: string
  code: string
  name: string
  periodicity: 'DAILY' | 'MONTHLY'
  rateBasis: 'PERIOD_RATE' | 'ANNUALIZED_RATE'
  referencePreviousMonth: boolean
  active: boolean
  source: string
  createdAt: string
}

type Observation = {
  id: string
  indexId: string
  referenceDate: string
  publicationDate: string | null
  value: number
  dailyVariation: number
  periodBusinessDays: number | null
  source: string
  createdAt: string
  origin: 'MANUAL' | 'IMPORTED' | 'LEGACY'
  updatedAt: string
}

const inputClass = 'min-h-10 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100'
const buttonClass = 'inline-flex min-h-10 items-center justify-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50'
const secondaryButtonClass = 'inline-flex min-h-10 items-center justify-center rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm font-semibold text-slate-600 transition hover:bg-slate-50'

function percentToDecimal(value: string) {
  const normalized = value.trim()
  const negative = normalized.startsWith('-')
  const unsigned = negative ? normalized.slice(1) : normalized
  const [whole = '0', fraction = ''] = unsigned.split('.')
  const digits = `${whole || '0'}${fraction}`
  const decimalPosition = whole.length - 2
  const result = decimalPosition <= 0
    ? `0.${'0'.repeat(-decimalPosition)}${digits}`
    : `${digits.slice(0, decimalPosition)}.${digits.slice(decimalPosition)}`
  return `${negative ? '-' : ''}${result}`
}

function percent(value: number) {
  return `${(value * 100) .toLocaleString(getIntlLocale(), { maximumFractionDigits: 10 })}%`
}

async function readError(response: Response, fallback: string) {
  try {
    const body = await response.json() as { message?: string }
    return body.message || fallback
  } catch {
    return fallback
  }
}

export default function ReferenceIndices({ apiBaseUrl, onIndicesChanged }: { apiBaseUrl: string; onIndicesChanged: () => void }) {
  const { t } = useI18n()
  const [indices, setIndices] = useState<ReferenceIndex[]>([])
  const [selectedIndexId, setSelectedIndexId] = useState('')
  const [observations, setObservations] = useState<Observation[]>([])
  const observationRequest = useRef(0)
  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [periodicity, setPeriodicity] = useState<'DAILY' | 'MONTHLY'>('DAILY')
  const [rateBasis, setRateBasis] = useState<'PERIOD_RATE' | 'ANNUALIZED_RATE'>('PERIOD_RATE')
  const [referencePreviousMonth, setReferencePreviousMonth] = useState(false)
  const [indexSource, setIndexSource] = useState('MANUAL')
  const [referenceDate, setReferenceDate] = useState('')
  const [publicationDate, setPublicationDate] = useState('')
  const [valuePercent, setValuePercent] = useState('')
  const [periodBusinessDays, setPeriodBusinessDays] = useState('')
  const [observationSource, setObservationSource] = useState('MANUAL')
  const [editingObservationId, setEditingObservationId] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  const request = useCallback(async <T,>(path: string, options?: RequestInit): Promise<T> => {
    const response = await apiFetch(`${apiBaseUrl}${path}`, options)
    if (!response.ok) throw new Error(await readError(response, `Request failed: HTTP ${response.status}`))
    if (response.status === 204) return undefined as T
    return response.json() as Promise<T>
  }, [apiBaseUrl])

  const loadIndices = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      const data = await request<ReferenceIndex[]>('/api/reference-indices')
      setIndices(data)
      setSelectedIndexId(current => data.some(item => item.id === current) ? current : data[0]?.id ?? '')
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : 'Unable to load reference indices.')
    } finally {
      setLoading(false)
    }
  }, [request])

  const loadObservations = useCallback(async (indexId: string) => {
    const sequence = ++observationRequest.current
    if (!indexId) {
      setObservations([])
      return
    }
    try {
      const data = await request<Observation[]>(`/api/reference-indices/${indexId}/observations`)
      if (sequence === observationRequest.current) setObservations(data)
    } catch (loadError) {
      if (sequence === observationRequest.current) {
        setError(loadError instanceof Error ? t(loadError.message) : t('Unable to load index observations.'))
      }
    }
  }, [request])

  useEffect(() => { void loadIndices() }, [loadIndices])
  useEffect(() => { void loadObservations(selectedIndexId) }, [selectedIndexId, loadObservations])
  useEffect(() => {
    setEditingObservationId(null)
    setObservations([])
    setReferenceDate('')
    setPublicationDate('')
    setValuePercent('')
    setPeriodBusinessDays('')
    setObservationSource('MANUAL')
  }, [selectedIndexId])

  const selectedIndex = indices.find(item => item.id === selectedIndexId)

  const createIndex = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setSubmitting(true)
    setError(null)
    setSuccess(null)
    try {
      const created = await request<ReferenceIndex>('/api/reference-indices', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          code: code.trim().toUpperCase(),
          name: name.trim(),
          periodicity,
          rateBasis,
          referencePreviousMonth: periodicity === 'MONTHLY' && referencePreviousMonth,
          source: indexSource.trim() || 'MANUAL',
        }),
      })
      setCode('')
      setName('')
      setReferencePreviousMonth(false)
      await loadIndices()
      onIndicesChanged()
      setSelectedIndexId(created.id)
      setSuccess(t('Index {{code}} registered successfully.', { code: created.code }))
    } catch (submitError) {
      setError(submitError instanceof Error ? t(submitError.message) : 'Unable to register index.')
    } finally {
      setSubmitting(false)
    }
  }

  const addObservation = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (!selectedIndex) return
    setSubmitting(true)
    setError(null)
    setSuccess(null)
    try {
      const decimalValue = percentToDecimal(valuePercent)
      const path = `/api/reference-indices/${selectedIndex.id}/observations`
      await request<Observation>(editingObservationId ? `${path}/${editingObservationId}` : path, {
        method: editingObservationId ? 'PUT' : 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          referenceDate,
          publicationDate,
          value: decimalValue,
          periodBusinessDays: selectedIndex.periodicity === 'MONTHLY' ? Number(periodBusinessDays) : null,
          source: observationSource.trim() || 'MANUAL',
        }),
      })
      setValuePercent('')
      setPeriodBusinessDays('')
      setEditingObservationId(null)
      await loadObservations(selectedIndex.id)
      setSuccess(t("Index observation saved. The daily variation was stored separately from the official value."))
    } catch (submitError) {
      setError(submitError instanceof Error ? t(submitError.message) : 'Unable to save index observation.')
    } finally {
      setSubmitting(false)
    }
  }

  function editObservation(item: Observation) {
    setEditingObservationId(item.id)
    setReferenceDate(item.referenceDate)
    setPublicationDate(item.publicationDate ?? '')
    setValuePercent((item.value * 100).toLocaleString('en-US', { useGrouping: false, maximumFractionDigits: 12 }))
    setPeriodBusinessDays(item.periodBusinessDays?.toString() ?? '')
    setObservationSource(item.source)
    setError(null)
    setSuccess(null)
  }

  async function deleteObservation(item: Observation) {
    if (!selectedIndexId || !window.confirm('Delete this personal observation?')) return
    setSubmitting(true)
    setError(null)
    setSuccess(null)
    try {
      await request<void>(`/api/reference-indices/${selectedIndexId}/observations/${item.id}`, { method: 'DELETE' })
      if (editingObservationId === item.id) setEditingObservationId(null)
      await loadObservations(selectedIndexId)
      setSuccess('Personal observation deleted.')
    } catch (deleteError) {
      setError(deleteError instanceof Error ? deleteError.message : 'Unable to delete observation.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="space-y-5">
      <div>
        <p className="text-xs font-bold uppercase tracking-[0.18em] text-blue-600">{t("Market reference data")}</p>
        <h3 className="mt-1 text-xl font-bold text-slate-950">{t("Reference indices")}</h3>
        <p className="mt-1 max-w-3xl text-sm text-slate-500">{t("Maintain index definitions and dated observations. Official values are stored separately from the derived daily rate used by future accrual and yield-curve calculations.")}</p>
      </div>

      {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{t(error)}</div>}
      {success && <div role="status" className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">{t(success)}</div>}

      <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_minmax(0,1.3fr)]">
        <section className="rounded-2xl border border-slate-200 bg-white p-5">
          <h4 className="font-bold text-slate-900">{t("Register an index")}</h4>
          <form onSubmit={createIndex} className="mt-4 space-y-3">
            <label className="block">
              <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t("Code")}</span>
              <input required maxLength={30} className={inputClass} value={code} onChange={event => setCode(event.target.value.toUpperCase())} placeholder={t("CDI, IPCA, CPI")} />
            </label>
            <label className="block">
              <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t("Name")}</span>
              <input required maxLength={120} className={inputClass} value={name} onChange={event => setName(event.target.value)} placeholder={t("Index name")} />
            </label>
            <label className="block">
              <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t("Periodicity")}</span>
              <select className={inputClass} value={periodicity} onChange={event => { setPeriodicity(event.target.value as 'DAILY' | 'MONTHLY'); setReferencePreviousMonth(false); if (event.target.value === 'MONTHLY') setRateBasis('PERIOD_RATE') }}>
                <option value="DAILY">{t("Daily")}</option>
                <option value="MONTHLY">{t("Monthly")}</option>
              </select>
            </label>
            <label className="block">
              <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t("Rate basis")}</span>
              <select className={inputClass} value={rateBasis} onChange={event => setRateBasis(event.target.value as 'PERIOD_RATE' | 'ANNUALIZED_RATE')}>
                <option value="PERIOD_RATE">{t("Rate for the observation period")}</option>
                {periodicity === 'DAILY' && <option value="ANNUALIZED_RATE">{t("Annualized rate (252 business days)")}</option>}
              </select>
            </label>
            {periodicity === 'MONTHLY' && (
              <label className="flex items-start gap-2 text-sm text-slate-700">
                <input type="checkbox" checked={referencePreviousMonth} onChange={event => setReferencePreviousMonth(event.target.checked)} className="mt-0.5 h-4 w-4 rounded border-slate-300 accent-blue-600" />
                <span>{t("Observation refers to the previous month (published in the following month)")}</span>
              </label>
            )}
            <label className="block">
              <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t("Default source")}</span>
              <input maxLength={80} className={inputClass} value={indexSource} onChange={event => setIndexSource(event.target.value)} placeholder={t("BCB, IBGE, BLS, ANBIMA")} />
            </label>
            <button disabled={submitting || !code.trim() || !name.trim()} className={buttonClass}>{t("Register index")}</button>
          </form>
          <div className="mt-5 border-t border-slate-100 pt-4">
            <h4 className="font-bold text-slate-900">{t("Registered indices")}</h4>
            {loading ? <p className="mt-3 text-sm text-slate-500">{t("Loading indices...")}</p> : (
              <div className="mt-3 space-y-2">
                {indices.map(item => (
                  <button key={item.id} type="button" onClick={() => setSelectedIndexId(item.id)}
                    className={`flex w-full items-start justify-between gap-3 rounded-xl border px-3 py-3 text-left ${selectedIndexId === item.id ? 'border-blue-300 bg-blue-50' : 'border-slate-200 hover:bg-slate-50'}`}>
                    <span><strong className="block text-sm text-slate-900">{item.code} · {item.name}</strong><span className="mt-1 block text-xs text-slate-500">{t(item.periodicity)} · {item.rateBasis === 'ANNUALIZED_RATE' ? t("annualized") : t("period rate")} · {item.source}{item.referencePreviousMonth ? t("· previous-month reference") : ''}</span></span>
                    <span className="text-xs font-semibold text-slate-500">{item.active ? t("ACTIVE") : t("INACTIVE")}</span>
                  </button>
                ))}
                {indices.length === 0 && <p className="text-sm text-slate-500">{t("No indices registered.")}</p>}
              </div>
            )}
          </div>
        </section>

        <section className="rounded-2xl border border-slate-200 bg-white p-5">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <h4 className="font-bold text-slate-900">{t("Index observations")}</h4>
              <p className="mt-1 text-xs text-slate-500">{selectedIndex ? `${selectedIndex.code} · ${t(selectedIndex.periodicity)}` : t("Select or register an index.")}</p>
            </div>
            <button type="button" onClick={() => void loadObservations(selectedIndexId)} disabled={!selectedIndexId} className={secondaryButtonClass}>{t("Refresh")}</button>
          </div>
          {selectedIndex && (
            <form onSubmit={addObservation} className="mt-4 grid gap-3 sm:grid-cols-2">
              <label className="block">
                <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t("Reference date")} {selectedIndex.periodicity === 'MONTHLY' ? t("(first day of reference month)") : ''}</span>
                <input required type="date" className={inputClass} value={referenceDate} onChange={event => setReferenceDate(event.target.value)} />
              </label>
              <label className="block">
                <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t("Publication date")}</span>
                <input required type="date" className={inputClass} value={publicationDate} onChange={event => setPublicationDate(event.target.value)} />
              </label>
              <label className="block">
                <span className="mb-1.5 block text-xs font-semibold text-slate-600">{selectedIndex.rateBasis === 'ANNUALIZED_RATE' ? t("Annualized rate (% p.a.)") : t("Official variation (%)")}</span>
                <input required type="number" step="0.0000000001" min="-99.9999999999" className={inputClass} value={valuePercent} onChange={event => setValuePercent(event.target.value)} placeholder={selectedIndex.rateBasis === 'ANNUALIZED_RATE' ? 'e.g. 13.15' : selectedIndex.periodicity === 'DAILY' ? 'e.g. 0.0456' : 'e.g. 0.30'} />
              </label>
              {selectedIndex.periodicity === 'MONTHLY' && (
                <label className="block">
                  <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t("Business days in reference period")}</span>
                  <input required type="number" min="1" max="31" step="1" className={inputClass} value={periodBusinessDays} onChange={event => setPeriodBusinessDays(event.target.value)} placeholder={t("Calendar-derived count")} />
                </label>
              )}
              <label className="block sm:col-span-2">
                <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t("Observation source")}</span>
                <input maxLength={80} className={inputClass} value={observationSource} onChange={event => setObservationSource(event.target.value)} />
              </label>
              <div className="flex flex-wrap gap-2 sm:col-span-2">
                <button disabled={submitting || !referenceDate || !publicationDate || !valuePercent || (selectedIndex.periodicity === 'MONTHLY' && !periodBusinessDays)} className={buttonClass}>{editingObservationId ? t('Update personal observation') : t('Save personal observation')}</button>
                {editingObservationId && <button type="button" onClick={() => {
                  setEditingObservationId(null); setReferenceDate(''); setPublicationDate(''); setValuePercent(''); setPeriodBusinessDays(''); setObservationSource('MANUAL')
                }} className={secondaryButtonClass}>{t('Cancel edit')}</button>}
              </div>
            </form>
          )}
          <p className="mt-3 rounded-lg bg-slate-50 px-3 py-2 text-xs leading-5 text-slate-500">{t("Values are entered as percentages and stored as decimal rates (3% = 0.03). Monthly period rates are converted using the informed business-day count: (1 + period rate)^(1 / business days) − 1. Annualized daily rates use a 252-business-day conversion. Direct daily rates are stored unchanged as the daily variation.")}</p>
          <div className="mt-4 overflow-x-auto">
            <table className="w-full min-w-[680px] text-left text-sm">
              <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-3 py-3">{t('Reference')}</th><th className="px-3 py-3">{t('Published')}</th><th className="px-3 py-3">{t('Value')}</th><th className="px-3 py-3">{t('Daily variation')}</th><th className="px-3 py-3">{t('Business days')}</th><th className="px-3 py-3">{t('Source')}</th><th className="px-3 py-3">{t('Origin')}</th><th className="px-3 py-3">{t('Actions')}</th></tr></thead>
              <tbody className="divide-y divide-slate-100">
                {observations.map(item => <tr key={item.id}>
                  <td className="px-3 py-3">{item.referenceDate}</td>
                  <td className="px-3 py-3">{item.publicationDate ?? '—'}</td>
                  <td className="px-3 py-3 font-semibold">{percent(item.value)}</td>
                  <td className="px-3 py-3">{percent(item.dailyVariation)}</td>
                  <td className="px-3 py-3">{item.periodBusinessDays ?? '—'}</td>
                  <td className="px-3 py-3">{item.source}</td>
                  <td className="px-3 py-3">{item.origin === 'MANUAL' ? t("Personal") : t("Imported")}</td>
                  <td className="px-3 py-3">{item.origin === 'MANUAL' ? (
                    <div className="flex gap-2">
                      <button type="button" disabled={submitting} onClick={() => editObservation(item)} className={secondaryButtonClass}>{t("Edit")}</button>
                      <button type="button" disabled={submitting} onClick={() => void deleteObservation(item)} className={secondaryButtonClass}>{t("Delete")}</button>
                    </div>
                  ) : t("Read only")}</td>
                </tr>)}
              </tbody>
            </table>
            {selectedIndex && observations.length === 0 && <p className="py-6 text-center text-sm text-slate-500">{t("No observations recorded for this index.")}</p>}
          </div>
        </section>
      </div>
    </div>
  )
}
