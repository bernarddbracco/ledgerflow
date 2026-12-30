import { useCallback, useEffect, useState } from 'react'
import { AlertCircle, CheckCircle2, ChevronDown, ChevronUp, Clock3, LoaderCircle, RefreshCw, RotateCcw } from 'lucide-react'
import { apiFetch } from '../api'
import { getIntlLocale, useI18n } from '../i18n'

type PendingMarketPrice = {
  eventId: string
  providerCode: string
  providerIdentifier: string
  canonicalKey: string | null
  reasonCode: string
  status: 'WAITING_FOR_INSTRUMENT' | 'NEEDS_REVIEW' | string
  deliveryCount: number
  firstSeenAt: string
  lastSeenAt: string
}

function dateLabel(value: string) {
  return new Date(value).toLocaleString(getIntlLocale(), { dateStyle: 'medium', timeStyle: 'short' })
}

export default function UnmatchedMarketPriceEvents() {
  const { t } = useI18n()
  const [items, setItems] = useState<PendingMarketPrice[]>([])
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [activeId, setActiveId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [expanded, setExpanded] = useState(false)

  const load = useCallback(async (background = false) => {
    if (background) setRefreshing(true)
    else setLoading(true)
    try {
      const response = await apiFetch('/api/market-data/unmatched-prices')
      if (!response.ok) {
        const body = await response.json().catch(() => ({})) as { message?: string }
        throw new Error(body.message || t('Unable to load unmatched market prices.'))
      }
      setItems(await response.json() as PendingMarketPrice[])
      setError(null)
    } catch (loadError) {
      setError(loadError instanceof Error ? loadError.message : t('Unable to load unmatched market prices.'))
    } finally {
      setLoading(false)
      setRefreshing(false)
    }
  }, [t])

  useEffect(() => { void load() }, [load])

  const replay = async (item: PendingMarketPrice) => {
    const needsReview = item.status === 'NEEDS_REVIEW'
    if (needsReview && !window.confirm(t('This event has an identifier mismatch. Confirm that you reviewed the instrument identifiers and want to replay it?'))) return
    setActiveId(item.eventId)
    setError(null)
    setNotice(null)
    try {
      const url = `/api/market-data/unmatched-prices/${item.eventId}/replay${needsReview ? '?confirmIdentifierMatch=true' : ''}`
      const response = await apiFetch(url, { method: 'POST' })
      if (!response.ok) {
        const body = await response.json().catch(() => ({})) as { message?: string }
        throw new Error(body.message || t('Unable to replay this market price event.'))
      }
      setNotice(t('Market price event replayed successfully.'))
      await load(true)
    } catch (replayError) {
      setError(replayError instanceof Error ? replayError.message : t('Unable to replay this market price event.'))
    } finally {
      setActiveId(null)
    }
  }

  return (
    <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
      <div className="flex flex-wrap items-center justify-between gap-3 p-3 sm:px-4">
        <div className="min-w-0">
          <h3 className="font-semibold text-slate-800">{t('Unmatched market prices')}</h3>
          <p className="mt-0.5 text-xs text-slate-500">
            {items.length} {t('pending events')} · {t('Events safely stored because their instruments were not mapped in Core.')}
          </p>
        </div>
        <div className="flex shrink-0 items-center gap-2">
          <button type="button" onClick={() => setExpanded(value => !value)} aria-expanded={expanded}
            className="inline-flex min-h-9 items-center gap-2 rounded-lg border border-slate-300 px-3 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-50">
            {expanded ? <ChevronUp size={14} /> : <ChevronDown size={14} />}
            {expanded ? t('Collapse') : t('Expand')}
          </button>
          <button type="button" disabled={refreshing || loading} onClick={() => void load(true)}
            className="inline-flex min-h-9 items-center gap-2 rounded-lg border border-slate-300 px-3 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-50 disabled:opacity-50">
            <RefreshCw size={14} className={refreshing ? 'animate-spin' : ''} />{t('Refresh')}
          </button>
        </div>
      </div>
      {expanded && (
        <div className="border-t border-slate-100">
      {notice && <div role="status" className="m-4 flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800"><CheckCircle2 size={17} />{notice}</div>}
      {error && <div role="alert" className="m-4 flex items-center gap-2 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700"><AlertCircle size={17} />{error}</div>}
      {loading ? (
        <div className="flex items-center justify-center gap-2 p-10 text-sm text-slate-500"><LoaderCircle size={18} className="animate-spin" />{t('Loading pending market prices...')}</div>
      ) : items.length === 0 ? (
        <div className="p-10 text-center">
          <CheckCircle2 size={28} className="mx-auto text-emerald-500" />
          <p className="mt-3 text-sm font-semibold text-slate-700">{t('No unmatched market prices')}</p>
          <p className="mt-1 text-xs text-slate-500">{t('All received market-price events are mapped or have already been replayed.')}</p>
        </div>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full min-w-[900px] text-left text-sm">
            <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr>
              <th className="px-5 py-3">{t('Provider / identifier')}</th>
              <th className="px-5 py-3">{t('Reason')}</th>
              <th className="px-5 py-3">{t('First received')}</th>
              <th className="px-5 py-3 text-right">{t('Deliveries')}</th>
              <th className="px-5 py-3">{t('Status')}</th>
              <th className="px-5 py-3 text-right">{t('Action')}</th>
            </tr></thead>
            <tbody className="divide-y divide-slate-100">
              {items.map(item => <tr key={item.eventId} className="align-top">
                <td className="px-5 py-4">
                  <p className="font-semibold text-slate-800">{item.providerCode}</p>
                  <p className="mt-1 font-mono text-xs text-slate-600">{item.providerIdentifier}</p>
                  {item.canonicalKey && <p className="mt-1 text-xs text-slate-400">{item.canonicalKey}</p>}
                  <p className="mt-1 break-all text-[10px] text-slate-400">ID: {item.eventId}</p>
                </td>
                <td className="px-5 py-4">
                  <p className="font-medium text-slate-700">{item.reasonCode}</p>
                  <p className="mt-1 text-xs text-slate-400">{dateLabel(item.lastSeenAt)}</p>
                </td>
                <td className="whitespace-nowrap px-5 py-4 text-slate-600">{dateLabel(item.firstSeenAt)}</td>
                <td className="px-5 py-4 text-right tabular-nums">{item.deliveryCount}</td>
                <td className="px-5 py-4">
                  <span className={`inline-flex rounded-full px-2.5 py-1 text-xs font-semibold ${item.status === 'NEEDS_REVIEW' ? 'bg-amber-50 text-amber-800' : 'bg-blue-50 text-blue-700'}`}>
                    {item.status === 'NEEDS_REVIEW' ? t('Needs review') : t('Waiting for instrument')}
                  </span>
                </td>
                <td className="px-5 py-4 text-right">
                  <button type="button" disabled={activeId !== null} onClick={() => void replay(item)}
                    className="inline-flex min-h-9 items-center gap-2 rounded-lg bg-blue-600 px-3 py-2 text-xs font-semibold text-white hover:bg-blue-700 disabled:opacity-50">
                    {activeId === item.eventId ? <LoaderCircle size={14} className="animate-spin" /> : item.status === 'NEEDS_REVIEW' ? <AlertCircle size={14} /> : <RotateCcw size={14} />}
                    {activeId === item.eventId ? t('Replaying...') : item.status === 'NEEDS_REVIEW' ? t('Review and replay') : t('Replay')}
                  </button>
                </td>
              </tr>)}
            </tbody>
          </table>
        </div>
      )}
      <div className="border-t border-slate-100 px-5 py-3 text-xs text-slate-400">
        <Clock3 size={13} className="mr-1 inline" />{t('Pending events are retained until successfully replayed; no automatic expiry is applied.')}
      </div>
        </div>
      )}
    </section>
  )
}
