import { useCallback, useEffect, useState } from 'react'
import {
  AlertCircle,
  CheckCircle2,
  Clock3,
  Database,
  FileUp,
  LoaderCircle,
  RefreshCw,
  Upload,
} from 'lucide-react'
import { apiFetch } from '../api'
import { getIntlLocale, useI18n } from '../i18n'

type ImportRun = {
  id: string
  providerCode: string
  importType: string
  status: 'RUNNING' | 'SUCCEEDED' | 'PARTIAL' | 'FAILED' | string
  startedAt: string
  finishedAt: string | null
  recordsReceived: number
  recordsInserted: number
  recordsUpdated: number
  recordsSkipped: number
  recordsFailed: number
  errorSummary: string | null
}

type ProviderKey = 'tesouro-direto' | 'cvm' | 'bcb-sgs' | 'bcb-sgs-history' | 'bls-cpi' | 'b3-cotahist'

const providers: {
  key: ProviderKey
  title: string
  description: string
  label: string
}[] = [
  {
    key: 'tesouro-direto',
    title: 'Tesouro Direto',
    description: 'Import official Treasury Direct prices and rates.',
    label: 'Import latest data',
  },
  {
    key: 'cvm',
    title: 'CVM',
    description: 'Import daily investment-fund data from CVM public datasets.',
    label: 'Import latest data',
  },
  {
    key: 'bcb-sgs',
    title: 'Banco Central (SGS)',
    description: 'Import recent CDI and IPCA economic indicator observations.',
    label: 'Import recent 90 days',
  },
  {
    key: 'bcb-sgs-history',
    title: 'Banco Central historical series',
    description: 'Run the historical SGS series import.',
    label: 'Import historical series',
  },
  {
    key: 'bls-cpi',
    title: 'U.S. Bureau of Labor Statistics',
    description: 'Import the CPI-U consumer price index history.',
    label: 'Import CPI-U',
  },
]

function formatDate(value: string | null) {
  if (!value) return '—'
  return new Date(value).toLocaleString(getIntlLocale(), {
    dateStyle: 'medium',
    timeStyle: 'short',
  })
}

function statusLabel(status: string, t: (value: string) => string) {
  switch (status) {
    case 'SUCCEEDED': return t('Succeeded')
    case 'PARTIAL': return t('Partial')
    case 'FAILED': return t('Failed')
    case 'RUNNING': return t('Running')
    case 'UPLOADING': return t('Uploading')
    case 'QUEUED': return t('Queued')
    default: return status
  }
}

export default function MarketDataImportCenter() {
  const { t } = useI18n()
  const [runs, setRuns] = useState<ImportRun[]>([])
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [activeImport, setActiveImport] = useState<ProviderKey | null>(null)
  const [selectedFile, setSelectedFile] = useState<File | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const loadRuns = useCallback(async (background = false) => {
    if (background) setRefreshing(true)
    else setLoading(true)
    try {
      const response = await apiFetch('/api/market-data/imports/runs?limit=25')
      if (!response.ok) {
        const body = await response.json().catch(() => ({})) as { message?: string }
        throw new Error(body.message || t('Unable to load import history.'))
      }
      setRuns(await response.json() as ImportRun[])
      setError(null)
    } catch (loadError) {
      setError(loadError instanceof Error ? loadError.message : t('Unable to load import history.'))
    } finally {
      setLoading(false)
      setRefreshing(false)
    }
  }, [t])

  useEffect(() => {
    void loadRuns()
  }, [loadRuns])

  const hasRunningRuns = runs.some(run => run.status === 'RUNNING' || run.status === 'QUEUED' || run.status === 'UPLOADING')
  const hasActiveRuns = runs.some(run => run.status === 'RUNNING' || run.status === 'QUEUED' || run.status === 'UPLOADING')

  useEffect(() => {
    if (!hasActiveRuns) return
    const interval = window.setInterval(() => void loadRuns(true), 3000)
    return () => window.clearInterval(interval)
  }, [hasActiveRuns, loadRuns])

  const runImport = async (provider: ProviderKey) => {
    if (provider === 'b3-cotahist' && !selectedFile) {
      setError(t('Choose an authorized COTAHIST TXT or ZIP file first.'))
      return
    }
    if (provider === 'b3-cotahist' && selectedFile && selectedFile.size > 200 * 1024 * 1024) {
      setError(t('The selected file exceeds the 200 MB upload limit.'))
      return
    }

    setActiveImport(provider)
    setError(null)
    setNotice(null)
    try {
      if (provider === 'b3-cotahist' && selectedFile) {
        const sessionResponse = await apiFetch(
          `/api/market-data/imports/b3-cotahist/upload-session?fileName=${encodeURIComponent(selectedFile.name)}&sizeBytes=${selectedFile.size}`,
          { method: 'POST' },
        )
        const session = await sessionResponse.json().catch(() => ({})) as {
          message?: string
          runId?: string
          uploadUrl?: string
          uploadHeaders?: Record<string, string>
        }
        if (!sessionResponse.ok || !session.runId || !session.uploadUrl) {
          throw new Error(session.message || t('The Market Data import failed.'))
        }
        await loadRuns(true)

        const uploadResponse = await fetch(session.uploadUrl, {
          method: 'PUT',
          headers: session.uploadHeaders ?? {},
          body: selectedFile,
        })
        if (!uploadResponse.ok) {
          throw new Error(`Cloud Storage upload failed (HTTP ${uploadResponse.status}).`)
        }

        const completeResponse = await apiFetch(
          `/api/market-data/imports/b3-cotahist/${session.runId}/complete`,
          { method: 'POST' },
        )
        const completion = await completeResponse.json().catch(() => ({})) as { message?: string }
        if (!completeResponse.ok) {
          throw new Error(completion.message || t('The Market Data import failed.'))
        }
        setNotice(t('COTAHIST upload completed and processing was queued. Track progress in execution history.'))
        setSelectedFile(null)
        await loadRuns(true)
      } else {
        const response = await apiFetch(`/api/market-data/imports/${provider}`, {
          method: 'POST',
          body: new FormData(),
        })
        const body = await response.json().catch(() => ({})) as { message?: string }
        if (!response.ok) throw new Error(body.message || t('The Market Data import failed.'))
        setNotice(t('Import request completed. The execution history has been refreshed.'))
        await loadRuns(true)
      }
    } catch (importError) {
      setError(importError instanceof Error ? importError.message : t('The Market Data import failed.'))
      await loadRuns(true)
    } finally {
      setActiveImport(null)
    }
  }

  const providerCodes: Record<ProviderKey, string> = {
    'tesouro-direto': 'TESOURO_DIRETO',
    cvm: 'CVM',
    'bcb-sgs': 'BCB_SGS',
    'bcb-sgs-history': 'BCB_SGS',
    'bls-cpi': 'BLS_CPI',
    'b3-cotahist': 'B3_COTAHIST',
  }

  const runCard = (provider: typeof providers[number]) => {
    const busy = activeImport === provider.key
      || runs.some(run => run.providerCode === providerCodes[provider.key] && run.status === 'RUNNING')
    return (
      <article key={provider.key} className="flex min-w-0 flex-col rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
        <div className="flex items-start gap-3">
          <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-blue-50 text-blue-700">
            <Database size={21} />
          </div>
          <div className="min-w-0">
            <h3 className="font-semibold text-slate-900">{t(provider.title)}</h3>
            <p className="mt-1 text-sm leading-5 text-slate-500">{t(provider.description)}</p>
          </div>
        </div>
        <button
          type="button"
          disabled={activeImport !== null || hasRunningRuns}
          onClick={() => void runImport(provider.key)}
          className="mt-5 inline-flex min-h-11 items-center justify-center gap-2 rounded-xl bg-blue-600 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-60"
        >
          {busy ? <LoaderCircle size={17} className="animate-spin" /> : <RefreshCw size={16} />}
          {busy ? t('Importing...') : t(provider.label)}
        </button>
      </article>
    )
  }

  return (
    <div className="space-y-6">
      <section className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-6">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div>
            <h3 className="text-lg font-bold">{t('Market Data imports')}</h3>
            <p className="mt-1 max-w-3xl text-sm leading-6 text-slate-500">
              {t('Run authorized provider imports and review their execution results. Requests are sent through the authenticated LedgerFlow Core API; the Market Data import token never reaches the browser.')}
            </p>
          </div>
          <span className="inline-flex items-center gap-2 rounded-lg bg-emerald-50 px-3 py-2 text-xs font-semibold text-emerald-700">
            <CheckCircle2 size={15} />{t('Authenticated workspace')}
          </span>
        </div>
        {notice && (
          <div role="status" className="mt-4 flex items-start gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
            <CheckCircle2 size={17} className="mt-0.5 shrink-0" />{notice}
          </div>
        )}
        {error && (
          <div role="alert" className="mt-4 flex items-start gap-2 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
            <AlertCircle size={17} className="mt-0.5 shrink-0" />{error}
          </div>
        )}
      </section>

      <section>
        <div className="mb-3">
          <h3 className="text-base font-bold text-slate-900">{t('Public data providers')}</h3>
          <p className="mt-1 text-sm text-slate-500">{t('Manual imports are protected by a server-side token and require an authenticated LedgerFlow session.')}</p>
        </div>
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-3">
          {providers.map(runCard)}
        </div>
      </section>

      <section className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-6">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="flex items-start gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-indigo-50 text-indigo-700">
              <FileUp size={20} />
            </div>
            <div>
              <h3 className="font-bold text-slate-900">{t('B3 COTAHIST file import')}</h3>
              <p className="mt-1 max-w-2xl text-sm leading-5 text-slate-500">
                {t('Upload an authorized B3 COTAHIST TXT or ZIP file. LedgerFlow does not download files from B3 or bypass data licensing.')}
              </p>
            </div>
          </div>
        </div>
        <div className="mt-5 flex flex-col gap-3 sm:flex-row sm:items-end">
          <label className="min-w-0 flex-1">
            <span className="mb-2 block text-sm font-semibold text-slate-700">{t('COTAHIST file (TXT or ZIP)')}</span>
            <input
              type="file"
              accept=".txt,.zip,text/plain,application/zip,application/x-zip-compressed"
              onChange={event => setSelectedFile(event.target.files?.[0] ?? null)}
              className="block min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-slate-600 file:mr-3 file:rounded-lg file:border-0 file:bg-slate-100 file:px-3 file:py-1.5 file:text-sm file:font-semibold file:text-slate-700"
            />
            <span className="mt-1 block text-xs text-slate-400">{t('Maximum file size: 200 MB.')}</span>
          </label>
          <button
            type="button"
            disabled={!selectedFile || activeImport !== null || hasRunningRuns}
            onClick={() => void runImport('b3-cotahist')}
            className="inline-flex min-h-11 shrink-0 items-center justify-center gap-2 rounded-xl bg-blue-600 px-5 py-2.5 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50"
          >
            {activeImport === 'b3-cotahist' ? <LoaderCircle size={17} className="animate-spin" /> : <Upload size={17} />}
            {activeImport === 'b3-cotahist' ? t('Uploading...') : t('Upload and import')}
          </button>
        </div>
        {selectedFile && (
          <p className="mt-3 text-sm text-slate-600">
            {t('Selected file')}: <span className="font-semibold">{selectedFile.name}</span> · {(selectedFile.size / (1024 * 1024)).toFixed(1)} MB
          </p>
        )}
      </section>

      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 p-5 sm:px-6">
          <div>
            <h3 className="font-bold text-slate-900">{t('Import execution history')}</h3>
            <p className="mt-1 text-sm text-slate-500">{t('Latest 25 import executions reported by Market Data.')}</p>
          </div>
          <button
            type="button"
            disabled={refreshing || loading}
            onClick={() => void loadRuns(true)}
            className="inline-flex min-h-10 items-center gap-2 rounded-lg border border-slate-300 px-3 py-2 text-sm font-semibold text-slate-600 hover:bg-slate-50 disabled:opacity-50"
          >
            <RefreshCw size={15} className={refreshing ? 'animate-spin' : ''} />{t('Refresh')}
          </button>
        </div>
        {loading ? (
          <div className="flex items-center justify-center gap-2 p-10 text-sm text-slate-500">
            <LoaderCircle size={18} className="animate-spin" />{t('Loading import history...')}
          </div>
        ) : runs.length === 0 ? (
          <div className="p-10 text-center">
            <Clock3 size={28} className="mx-auto text-slate-300" />
            <p className="mt-3 text-sm font-semibold text-slate-600">{t('No import executions found')}</p>
            <p className="mt-1 text-xs text-slate-400">{t('Run one of the provider imports to create the first entry.')}</p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[760px] text-left text-sm">
              <thead className="bg-slate-50 text-xs uppercase text-slate-500">
                <tr>
                  <th className="px-5 py-3">{t('Provider')}</th>
                  <th className="px-5 py-3">{t('Started')}</th>
                  <th className="px-5 py-3">{t('Status')}</th>
                  <th className="px-5 py-3 text-right">{t('Received')}</th>
                  <th className="px-5 py-3 text-right">{t('Inserted')}</th>
                  <th className="px-5 py-3 text-right">{t('Updated')}</th>
                  <th className="px-5 py-3 text-right">{t('Skipped')}</th>
                  <th className="px-5 py-3 text-right">{t('Failed')}</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {runs.map(run => (
                  <tr key={run.id} className="align-top">
                    <td className="px-5 py-4">
                      <p className="font-semibold text-slate-800">{run.providerCode}</p>
                      <p className="mt-1 text-xs text-slate-400">{run.importType}</p>
                      {run.errorSummary && <p className="mt-2 max-w-xs text-xs text-red-600">{run.errorSummary}</p>}
                    </td>
                    <td className="whitespace-nowrap px-5 py-4 text-slate-600">{formatDate(run.startedAt)}</td>
                    <td className="px-5 py-4">
                      <span className={`inline-flex rounded-full px-2.5 py-1 text-xs font-semibold ${
                        run.status === 'SUCCEEDED' ? 'bg-emerald-50 text-emerald-700'
                          : run.status === 'RUNNING' || run.status === 'QUEUED' || run.status === 'UPLOADING'
                            ? 'bg-amber-50 text-amber-700'
                            : 'bg-red-50 text-red-700'
                      }`}>{statusLabel(run.status, t)}</span>
                    </td>
                    <td className="px-5 py-4 text-right tabular-nums">{run.recordsReceived}</td>
                    <td className="px-5 py-4 text-right tabular-nums">{run.recordsInserted}</td>
                    <td className="px-5 py-4 text-right tabular-nums">{run.recordsUpdated}</td>
                    <td className="px-5 py-4 text-right tabular-nums">{run.recordsSkipped}</td>
                    <td className="px-5 py-4 text-right tabular-nums">{run.recordsFailed}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  )
}
