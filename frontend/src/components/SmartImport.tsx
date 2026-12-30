import { useEffect, useState, type FormEvent } from 'react'
import {
  AlertTriangle,
  CheckCircle2,
  FileSpreadsheet,
  FileText,
  FileUp,
  LoaderCircle,
  ShieldCheck,
  Sparkles,
  XCircle,
} from 'lucide-react'
import { apiFetch } from '../api'
import { getIntlLocale, useI18n } from '../i18n'

type Portfolio = {
  id: string
  name: string
  status: 'ACTIVE' | 'ARCHIVED'
}

type PositionCandidate = {
  instrument_name: string | null
  ticker: string | null
  isin: string | null
  quantity: string | null
  unit_price: string | null
  gross_value: string | null
  currency: string | null
  as_of_date: string | null
  source_page: string | null
}

type TransactionCandidate = {
  operation: string
  instrument_name: string | null
  ticker: string | null
  isin: string | null
  quantity: string | null
  unit_price: string | null
  gross_value: string | null
  fees: string | null
  currency: string | null
  trade_date: string | null
  settlement_date: string | null
  description: string | null
  source_page: string | null
}

type CashMovementCandidate = {
  movement_type: string
  amount: string | null
  currency: string | null
  movement_date: string | null
  description: string | null
  source_page: string | null
}

type ExtractionResult = {
  extraction_id: string
  source_file_sha256: string
  model: string
  extracted_at: string
  document_type: string
  institution: string | null
  account_reference_masked: string | null
  statement_date: string | null
  period_start: string | null
  period_end: string | null
  currency: string | null
  positions: PositionCandidate[]
  transactions: TransactionCandidate[]
  cash_movements: CashMovementCandidate[]
  warnings: string[]
  uncertain_fields: string[]
  job_id?: string
  job_status?: string
  job_created_at?: string
}

type ImportJobSummary = {
  id: string
  originalFilename: string
  documentType: string
  status: string
  positionCount: number
  transactionCount: number
  cashMovementCount: number
  createdAt: string
}

const MAX_FILE_BYTES = 15 * 1024 * 1024
const ACCEPTED_TYPES = [
  'application/pdf',
  'image/jpeg',
  'image/png',
  'image/webp',
  'text/csv',
  'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
]
const ACCEPTED_EXTENSIONS = '.pdf,.jpg,.jpeg,.png,.webp,.csv,.xlsx'
const MIME_BY_EXTENSION: Record<string, string> = {
  pdf: 'application/pdf',
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  webp: 'image/webp',
  csv: 'text/csv',
  xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
}

function formatDate(value: string | null) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleDateString(getIntlLocale())
}

function Value({ value }: { value: string | null | undefined }) {
  return <span>{value?.trim() || '—'}</span>
}

function SummaryCard({ label, value }: { label: string; value: number }) {
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-4">
      <p className="text-xs font-medium text-slate-500">{label}</p>
      <p className="mt-1 text-2xl font-bold text-slate-950">{value.toLocaleString()}</p>
    </div>
  )
}

export default function SmartImport({ apiBaseUrl = '' }: { apiBaseUrl?: string }) {
  const { t } = useI18n()
  const [portfolios, setPortfolios] = useState<Portfolio[]>([])
  const [portfolioId, setPortfolioId] = useState('')
  const [selectedFile, setSelectedFile] = useState<File | null>(null)
  const [loadingPortfolios, setLoadingPortfolios] = useState(true)
  const [analyzing, setAnalyzing] = useState(false)
  const [error, setError] = useState('')
  const [extraction, setExtraction] = useState<ExtractionResult | null>(null)
  const [recentJobs, setRecentJobs] = useState<ImportJobSummary[]>([])
  const [historyLoading, setHistoryLoading] = useState(false)

  useEffect(() => {
    let active = true
    apiFetch(`${apiBaseUrl}/api/portfolios`)
      .then(async response => {
        if (!response.ok) throw new Error(t('Unable to load your portfolios.'))
        return await response.json() as Portfolio[]
      })
      .then(data => {
        if (!active) return
        const available = data.filter(item => item.status === 'ACTIVE')
        setPortfolios(available)
        if (available.length === 1) setPortfolioId(available[0].id)
      })
      .catch(loadError => {
        if (active) setError(loadError instanceof Error ? loadError.message : t('Unable to load your portfolios.'))
      })
      .finally(() => { if (active) setLoadingPortfolios(false) })
    return () => { active = false }
  }, [apiBaseUrl, t])

  useEffect(() => {
    if (!portfolioId) { setRecentJobs([]); return }
    let active = true
    setHistoryLoading(true)
    apiFetch(`${apiBaseUrl}/api/smart-import/jobs?portfolioId=${encodeURIComponent(portfolioId)}`)
      .then(async response => {
        if (!response.ok) throw new Error(t('Unable to load import history.'))
        return await response.json() as ImportJobSummary[]
      })
      .then(data => { if (active) setRecentJobs(data) })
      .catch(() => { if (active) setRecentJobs([]) })
      .finally(() => { if (active) setHistoryLoading(false) })
    return () => { active = false }
  }, [apiBaseUrl, portfolioId, t])

  async function openJob(jobId: string) {
    setError('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/smart-import/jobs/${jobId}`)
      if (!response.ok) throw new Error(t('Unable to open this import.'))
      setExtraction(await response.json() as ExtractionResult)
      const historyResponse = await apiFetch(`${apiBaseUrl}/api/smart-import/jobs?portfolioId=${encodeURIComponent(portfolioId)}`)
      if (historyResponse.ok) setRecentJobs(await historyResponse.json() as ImportJobSummary[])
    } catch (openError) {
      setError(openError instanceof Error ? openError.message : t('Unable to open this import.'))
    }
  }
  function chooseFile(file: File | null) {
    setError('')
    setExtraction(null)
    if (!file) {
      setSelectedFile(null)
      return
    }
    const extension = file.name.toLowerCase().split('.').pop() ?? ''
    const detectedType = ACCEPTED_TYPES.includes(file.type) ? file.type : MIME_BY_EXTENSION[extension]
    if (!detectedType) {
      setSelectedFile(null)
      setError(t('Unsupported file type. Choose PDF, JPEG, PNG, WebP, CSV or XLSX.'))
      return
    }
    if (file.size > MAX_FILE_BYTES) {
      setSelectedFile(null)
      setError(t('The selected file exceeds the 15 MiB upload limit.'))
      return
    }
    setSelectedFile(file.type === detectedType
      ? file
      : new File([file], file.name, { type: detectedType, lastModified: file.lastModified }))
  }

  async function analyze(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!portfolioId || !selectedFile || analyzing) return
    setAnalyzing(true)
    setError('')
    setExtraction(null)
    const body = new FormData()
    body.append('portfolioId', portfolioId)
    body.append('file', selectedFile)
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/smart-import/analyze`, {
        method: 'POST',
        body,
      })
      if (!response.ok) {
        let message = t('Unable to analyze document.')
        try {
          const data = await response.json() as { message?: string; detail?: string }
          message = data.message || data.detail || message
        } catch {
          // Keep the localized fallback.
        }
        throw new Error(message)
      }
      setExtraction(await response.json() as ExtractionResult)
      const historyResponse = await apiFetch(`${apiBaseUrl}/api/smart-import/jobs?portfolioId=${encodeURIComponent(portfolioId)}`)
      if (historyResponse.ok) setRecentJobs(await historyResponse.json() as ImportJobSummary[])
    } catch (analyzeError) {
      setError(analyzeError instanceof Error ? t(analyzeError.message) : t('Unable to analyze document.'))
    } finally {
      setAnalyzing(false)
    }
  }

  return (
    <div className="mx-auto w-full max-w-6xl space-y-6">
      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
        <div className="flex items-start gap-4 border-b border-slate-100 p-5 sm:p-6">
          <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-xl bg-violet-50 text-violet-700">
            <Sparkles size={23} />
          </div>
          <div className="min-w-0 flex-1">
            <h3 className="text-lg font-bold text-slate-950">{t('Smart Import')}</h3>
            <p className="mt-1 max-w-3xl text-sm leading-6 text-slate-500">
              {t('Upload a financial statement and let AI identify positions, investment transactions and cash movements for your review.')}
            </p>
          </div>
          <span className="hidden shrink-0 items-center gap-1.5 rounded-full bg-violet-50 px-3 py-1.5 text-xs font-semibold text-violet-700 sm:flex">
            <Sparkles size={13} /> Gemini
          </span>
        </div>

        <form onSubmit={analyze} className="grid gap-5 p-5 sm:p-6 lg:grid-cols-[minmax(0,1fr)_300px]">
          <div>
            <label className="mb-2 block text-sm font-semibold text-slate-800">{t('Financial document')}</label>
            <label className="flex min-h-48 cursor-pointer flex-col items-center justify-center rounded-xl border-2 border-dashed border-slate-300 bg-slate-50 px-5 py-7 text-center transition hover:border-violet-400 hover:bg-violet-50/40"
              onDragOver={event => event.preventDefault()}
              onDrop={event => { event.preventDefault(); chooseFile(event.dataTransfer.files?.[0] ?? null) }}>
              <span className="mb-3 flex h-12 w-12 items-center justify-center rounded-xl bg-white text-violet-700 shadow-sm">
                {selectedFile ? <FileSpreadsheet size={23} /> : <FileUp size={23} />}
              </span>
              <span className="text-sm font-semibold text-slate-800">
                {selectedFile ? selectedFile.name : t('Choose a file or drag it here')}
              </span>
              <span className="mt-1 text-xs text-slate-500">
                {t('PDF, JPEG, PNG, WebP, CSV or XLSX · Maximum 15 MiB')}
              </span>
              {selectedFile && (
                <span className="mt-2 text-xs text-violet-700">{(selectedFile.size / 1024 / 1024).toFixed(2)} MiB</span>
              )}
              <input
                type="file"
                accept={ACCEPTED_EXTENSIONS}
                className="sr-only"
                onChange={event => { chooseFile(event.target.files?.[0] ?? null); event.target.value = '' }}
              />
            </label>
          </div>

          <div className="flex flex-col">
            <label htmlFor="smart-import-portfolio" className="mb-2 block text-sm font-semibold text-slate-800">
              {t('Destination portfolio')}
            </label>
            <select
              id="smart-import-portfolio"
              value={portfolioId}
              onChange={event => setPortfolioId(event.target.value)}
              disabled={loadingPortfolios || portfolios.length === 0}
              className="h-12 w-full rounded-xl border border-slate-300 bg-white px-3 text-sm outline-none transition focus:border-violet-500 focus:ring-4 focus:ring-violet-100 disabled:bg-slate-100"
            >
              <option value="">{loadingPortfolios ? t('Loading portfolios...') : t('Select a portfolio')}</option>
              {portfolios.map(portfolio => (
                <option key={portfolio.id} value={portfolio.id}>{portfolio.name}</option>
              ))}
            </select>

            <div role="alert" className="mt-4 rounded-xl border border-amber-300 bg-amber-50 p-3">
              <div className="flex items-start gap-2 text-amber-900">
                <AlertTriangle size={18} className="mt-0.5 shrink-0" />
                <div>
                  <p className="text-xs font-bold">{t('Privacy warning — do not upload sensitive documents')}</p>
                  <p className="mt-1 text-xs leading-5">{t('This Smart Import configuration uses the free Gemini API tier. Do not upload real financial statements or files containing personal, banking or other sensitive information. Use synthetic or anonymized files only.')}</p>
                </div>
              </div>
            </div>
            <div className="mt-3 rounded-xl border border-blue-100 bg-blue-50/70 p-3">
              <div className="flex items-start gap-2 text-blue-800">
                <ShieldCheck size={17} className="mt-0.5 shrink-0" />
                <p className="text-xs leading-5">
                  {t('Your document is sent through the authenticated LedgerFlow Core API to the private extraction service.')}
                </p>
              </div>
            </div>

            <button
              type="submit"
              disabled={!portfolioId || !selectedFile || analyzing || loadingPortfolios}
              className="mt-auto flex min-h-12 items-center justify-center gap-2 rounded-xl bg-violet-700 px-4 py-3 text-sm font-semibold text-white transition hover:bg-violet-800 disabled:cursor-not-allowed disabled:opacity-50"
            >
              {analyzing ? <LoaderCircle size={17} className="animate-spin" /> : <Sparkles size={17} />}
              {analyzing ? t('Analyzing document...') : t('Analyze document')}
            </button>
          </div>
        </form>
      </section>

      {error && (
        <div role="alert" className="flex items-start gap-2 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
          <XCircle size={18} className="mt-0.5 shrink-0" />{error}
        </div>
      )}

      {portfolioId && (
        <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
          <div className="flex items-center justify-between border-b border-slate-100 px-5 py-4">
            <div><h3 className="font-semibold text-slate-900">{t('Recent imports')}</h3><p className="mt-1 text-xs text-slate-500">{t('Saved extraction drafts for this portfolio.')}</p></div>
            {historyLoading && <LoaderCircle size={17} className="animate-spin text-slate-400" />}
          </div>
          {recentJobs.length === 0 ? (
            <p className="px-5 py-6 text-sm text-slate-500">{t('No imports yet.')}</p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full min-w-[700px] text-left text-sm">
                <thead className="bg-slate-50 text-xs uppercase tracking-wide text-slate-500"><tr>
                  <th className="px-4 py-3">{t('File')}</th><th className="px-4 py-3">{t('Type')}</th><th className="px-4 py-3">{t('Status')}</th><th className="px-4 py-3">{t('Candidates')}</th><th className="px-4 py-3">{t('Created')}</th><th className="px-4 py-3"></th>
                </tr></thead>
                <tbody className="divide-y divide-slate-100">{recentJobs.map(job => (
                  <tr key={job.id} className="hover:bg-slate-50/70">
                    <td className="max-w-[240px] truncate px-4 py-3 font-medium text-slate-800">{job.originalFilename}</td>
                    <td className="px-4 py-3 text-slate-600">{job.documentType}</td>
                    <td className="px-4 py-3"><span className="rounded-full bg-blue-50 px-2.5 py-1 text-xs font-semibold text-blue-700">{t(job.status)}</span></td>
                    <td className="px-4 py-3 text-slate-600">{job.positionCount + job.transactionCount + job.cashMovementCount}</td>
                    <td className="px-4 py-3 text-slate-600">{formatDate(job.createdAt)}</td>
                    <td className="px-4 py-3 text-right"><button type="button" onClick={() => openJob(job.id)} className="font-semibold text-violet-700 hover:text-violet-900">{t('Open')}</button></td>
                  </tr>
                ))}</tbody>
              </table>
            </div>
          )}
        </section>
      )}
      {extraction && (
        <section className="space-y-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h3 className="text-lg font-bold text-slate-950">{t('Extraction preview')}</h3>
              <p className="mt-1 text-sm text-slate-500">{t('Review the AI-extracted candidates before any financial data is recorded.')}</p>
            </div>
            <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-3 py-1.5 text-xs font-semibold text-emerald-700">
              <CheckCircle2 size={14} />{t('Analysis completed')}
            </span>
          </div>

          <div className="grid gap-3 sm:grid-cols-3">
            <SummaryCard label={t('Position candidates')} value={extraction.positions.length} />
            <SummaryCard label={t('Transaction candidates')} value={extraction.transactions.length} />
            <SummaryCard label={t('Cash movement candidates')} value={extraction.cash_movements.length} />
          </div>

          <div className="grid gap-4 rounded-2xl border border-slate-200 bg-white p-5 sm:grid-cols-2 lg:grid-cols-4">
            <div><p className="text-xs text-slate-500">{t('Document type')}</p><p className="mt-1 text-sm font-semibold">{extraction.document_type}</p></div>
            <div><p className="text-xs text-slate-500">{t('Institution')}</p><p className="mt-1 text-sm font-semibold"><Value value={extraction.institution} /></p></div>
            <div><p className="text-xs text-slate-500">{t('Statement date')}</p><p className="mt-1 text-sm font-semibold">{formatDate(extraction.statement_date)}</p></div>
            <div><p className="text-xs text-slate-500">{t('Currency')}</p><p className="mt-1 text-sm font-semibold"><Value value={extraction.currency} /></p></div>
            <div><p className="text-xs text-slate-500">{t('Period')}</p><p className="mt-1 text-sm font-semibold">{formatDate(extraction.period_start)} – {formatDate(extraction.period_end)}</p></div>
            <div><p className="text-xs text-slate-500">{t('Masked account reference')}</p><p className="mt-1 text-sm font-semibold"><Value value={extraction.account_reference_masked} /></p></div>
            <div><p className="text-xs text-slate-500">{t('Extraction model')}</p><p className="mt-1 text-sm font-semibold"><Value value={extraction.model} /></p></div>
            <div><p className="text-xs text-slate-500">{t('Extracted at')}</p><p className="mt-1 text-sm font-semibold">{formatDate(extraction.extracted_at)}</p></div>
          </div>

          {extraction.positions.length > 0 && (
            <CandidateTable title={t('Position snapshots')} icon={<FileText size={18} />} headers={[t('Instrument'), t('Ticker / ISIN'), t('Quantity'), t('Unit price'), t('Gross value'), t('As of')]} rows={extraction.positions.map(item => [
              item.instrument_name || '—', [item.ticker, item.isin].filter(Boolean).join(' / ') || '—',
              item.quantity || '—', item.unit_price || '—', item.gross_value || '—', item.as_of_date || '—',
            ])} />
          )}

          {extraction.transactions.length > 0 && (
            <CandidateTable title={t('Investment transactions')} icon={<FileSpreadsheet size={18} />} headers={[t('Operation'), t('Instrument / description'), t('Quantity'), t('Gross value'), t('Trade date'), t('Settlement date')]} rows={extraction.transactions.map(item => [
              item.operation, item.instrument_name || item.description || '—', item.quantity || '—',
              item.gross_value || '—', item.trade_date || '—', item.settlement_date || '—',
            ])} />
          )}

          {extraction.cash_movements.length > 0 && (
            <CandidateTable title={t('Cash movements')} icon={<FileSpreadsheet size={18} />} headers={[t('Movement'), t('Description'), t('Amount'), t('Currency'), t('Date')]} rows={extraction.cash_movements.map(item => [
              item.movement_type, item.description || '—', item.amount || '—', item.currency || '—', item.movement_date || '—',
            ])} />
          )}

          {extraction.positions.length + extraction.transactions.length + extraction.cash_movements.length === 0 && (
            <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">{t('No financial candidates were identified in this document.')}</div>
          )}

          {(extraction.warnings.length > 0 || extraction.uncertain_fields.length > 0) && (
            <div className="rounded-2xl border border-amber-200 bg-amber-50 p-5">
              <div className="flex items-center gap-2 font-semibold text-amber-900"><AlertTriangle size={18} />{t('Items requiring attention')}</div>
              {extraction.warnings.length > 0 && <ul className="mt-3 list-disc space-y-1 pl-5 text-sm text-amber-900">{extraction.warnings.map((warning, index) => <li key={index}>{warning}</li>)}</ul>}
              {extraction.uncertain_fields.length > 0 && <p className="mt-3 text-sm text-amber-900"><strong>{t('Uncertain fields')}:</strong> {extraction.uncertain_fields.join(', ')}</p>}
            </div>
          )}

          <div className="rounded-2xl border border-slate-200 bg-slate-50 p-5">
            <div className="flex items-start gap-3">
              <ShieldCheck size={20} className="mt-0.5 shrink-0 text-emerald-700" />
              <div>
                <p className="text-sm font-semibold text-slate-900">{t('No financial records have been saved.')}</p>
                <p className="mt-1 text-sm leading-6 text-slate-600">{t('This is an extraction preview only. LedgerFlow must normalize values, match instruments and reconcile existing positions and transactions before you can review and confirm the import.')}</p>
                <p className="mt-3 break-all text-xs text-slate-500">{t('Import job')}: {extraction.job_id || '—'} · {t('Extraction ID')}: {extraction.extraction_id} · SHA-256: {extraction.source_file_sha256}</p>
              </div>
            </div>
          </div>
        </section>
      )}
    </div>
  )
}

function CandidateTable({
  title,
  icon,
  headers,
  rows,
}: {
  title: string
  icon: React.ReactNode
  headers: string[]
  rows: string[][]
}) {
  return (
    <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
      <div className="flex items-center gap-2 border-b border-slate-100 px-5 py-4">
        <span className="text-violet-700">{icon}</span>
        <h4 className="font-semibold text-slate-900">{title}</h4>
        <span className="ml-auto rounded-full bg-slate-100 px-2.5 py-1 text-xs font-semibold text-slate-600">{rows.length}</span>
      </div>
      <div className="overflow-x-auto">
        <table className="w-full min-w-[680px] text-left text-sm">
          <thead className="bg-slate-50 text-xs uppercase tracking-wide text-slate-500">
            <tr>{headers.map(header => <th key={header} className="px-4 py-3 font-semibold">{header}</th>)}</tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {rows.map((row, index) => <tr key={index} className="align-top hover:bg-slate-50/70">
              {row.map((value, cell) => <td key={cell} className="px-4 py-3 text-slate-700"><Value value={value} /></td>)}
            </tr>)}
          </tbody>
        </table>
      </div>
    </section>
  )
}
