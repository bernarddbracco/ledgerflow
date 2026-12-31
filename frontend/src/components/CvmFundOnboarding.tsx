import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { apiFetch } from '../api'
import { useI18n } from '../i18n'

type CvmRecord = {
  entityType: 'FUND' | 'CLASS' | 'SUBCLASS'
  entityId: string
  cnpj: string | null
  name: string
  status: string
  officialCode: string | null
  parentId: string | null
}

const inputClass = 'min-h-10 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100'
const primaryButton = 'inline-flex min-h-10 items-center justify-center rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50'

async function responseError(response: Response) {
  try {
    const body = await response.json() as { message?: string; detail?: string }
    return body.message || body.detail || `Request failed: HTTP ${response.status}`
  } catch {
    return `Request failed: HTTP ${response.status}`
  }
}

export default function CvmFundOnboarding({
  apiBaseUrl,
  onImported,
}: {
  apiBaseUrl: string
  onImported: () => Promise<void>
}) {
  const { t } = useI18n()
  const [query, setQuery] = useState('')
  const [results, setResults] = useState<CvmRecord[]>([])
  const [selected, setSelected] = useState<CvmRecord | null>(null)
  const [loading, setLoading] = useState(false)
  const [importing, setImporting] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const searchSequence = useRef(0)
  const searchTimeout = useRef<number | null>(null)

  const searchCatalog = useCallback(async (searchTerm: string) => {
    const normalizedQuery = searchTerm.trim()
    const sequence = ++searchSequence.current
    if (normalizedQuery.length < 2) {
      setResults([])
      setLoading(false)
      setError('')
      return
    }
    setLoading(true)
    setError('')
    setSuccess('')
    setSelected(null)
    try {
      const params = new URLSearchParams({ q: normalizedQuery, limit: '50' })
      const response = await apiFetch(`${apiBaseUrl}/api/market-data/cvm/funds?${params}`)
      if (!response.ok) throw new Error(await responseError(response))
      const records = await response.json() as CvmRecord[]
      if (sequence === searchSequence.current) setResults(records)
    } catch (cause) {
      if (sequence === searchSequence.current) {
        setResults([])
        setError(cause instanceof Error ? t(cause.message) : t('Unable to search the CVM catalogue.'))
      }
    } finally {
      if (sequence === searchSequence.current) setLoading(false)
    }
  }, [apiBaseUrl, t])

  useEffect(() => {
    const normalizedQuery = query.trim()
    if (normalizedQuery.length < 2) {
      searchSequence.current += 1
      setResults([])
      setLoading(false)
      setError('')
      return
    }

    searchTimeout.current = window.setTimeout(() => {
      searchTimeout.current = null
      void searchCatalog(normalizedQuery)
    }, 350)

    return () => {
      if (searchTimeout.current !== null) {
        window.clearTimeout(searchTimeout.current)
        searchTimeout.current = null
      }
      // Invalidate an in-flight request as soon as the query changes,
      // not only when the next debounced request starts.
      searchSequence.current += 1
    }
  }, [query, searchCatalog])

  function search(event: FormEvent) {
    event.preventDefault()
    if (searchTimeout.current !== null) {
      window.clearTimeout(searchTimeout.current)
      searchTimeout.current = null
    }
    void searchCatalog(query)
  }

  async function onboard(record: CvmRecord) {
    if (!record.cnpj || !/^[0-9]{14}$/.test(record.cnpj)) {
      setError(t('This CVM record does not have a valid CNPJ and cannot be added to the Core catalogue.'))
      return
    }
    setImporting(true)
    setError('')
    setSuccess('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/market-data/cvm/funds/onboard`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ cnpj: record.cnpj, entityType: record.entityType, entityId: record.entityId }),
      })
      if (!response.ok) throw new Error(await responseError(response))
      const instrument = await response.json() as { name: string; code: string }
      setSuccess(t('Fund added to the LedgerFlow catalogue: {{name}}', { name: instrument.name }))
      setSelected(null)
      await onImported()
    } catch (cause) {
      setError(cause instanceof Error ? t(cause.message) : t('Unable to import the selected CVM fund.'))
    } finally {
      setImporting(false)
    }
  }

  return (
    <section className="mb-5 rounded-2xl border border-slate-200 bg-white p-5">
      <div className="mb-4">
        <h2 className="text-base font-semibold text-slate-900">{t('Find a fund in the CVM catalogue')}</h2>
        <p className="mt-1 text-sm text-slate-500">{t('Search by fund name or CNPJ. Only the selected record is added to the Core catalogue; the complete CVM catalogue remains in Market Data.')}</p>
      </div>
      <form onSubmit={search} className="flex flex-col gap-2 sm:flex-row">
        <input className={inputClass} value={query} onChange={event => setQuery(event.target.value)}
          placeholder={t('Fund name or 14-digit CNPJ')} minLength={2} />
        <button className={primaryButton} type="submit" disabled={loading || query.trim().length < 2}>
          {loading ? t('Searching…') : t('Search CVM')}
        </button>
      </form>
      {error && <p role="alert" className="mt-3 rounded-lg bg-red-50 p-3 text-sm text-red-700">{error}</p>}
      {success && <p role="status" className="mt-3 rounded-lg bg-emerald-50 p-3 text-sm text-emerald-700">{success}</p>}
      {results.length > 0 && (
        <div className="mt-4 overflow-x-auto rounded-xl border border-slate-200">
          <table className="w-full min-w-[640px] text-left text-sm">
            <thead className="bg-slate-50 text-xs uppercase text-slate-500">
              <tr><th className="px-3 py-3">{t('Name')}</th><th className="px-3 py-3">{t('CNPJ')}</th><th className="px-3 py-3">{t('Record type')}</th><th className="px-3 py-3">{t('Status')}</th><th className="px-3 py-3">{t('Action')}</th></tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {results.map(record => (
                <tr key={`${record.entityType}-${record.entityId}`}>
                  <td className="px-3 py-3 font-medium text-slate-800">{record.name}</td>
                  <td className="px-3 py-3 font-mono text-xs">{record.cnpj || '—'}</td>
                  <td className="px-3 py-3">{t(record.entityType)}</td>
                  <td className="px-3 py-3">{record.status || '—'}</td>
                  <td className="px-3 py-3">
                    <button type="button" className={primaryButton}
                      disabled={importing || !record.cnpj || !/^[0-9]{14}$/.test(record.cnpj) || record.status?.toLocaleLowerCase() !== 'em funcionamento normal'}
                      onClick={() => { setSelected(record); void onboard(record) }}>
                      {importing && selected?.entityId === record.entityId ? t('Adding…') : t('Add to Core')}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {!loading && query.trim().length >= 2 && results.length === 0 && !error && (
        <p className="mt-4 text-sm text-slate-500">{t('No CVM records found for this search.')}</p>
      )}
    </section>
  )
}
