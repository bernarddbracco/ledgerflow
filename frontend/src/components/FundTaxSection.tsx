import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { limitDecimalPlaces } from '../numberInput'
import { apiFetch } from '../api'

type Portfolio = { id: string; name: string; baseCurrency: string }
type Instrument = { id: string; code: string; name: string; assetClass: string; cvmCnpj?: string | null }
type SettlementAccount = { id: string; accountNumber: string; accountHolder: string; currency: string }
type OpenLot = { id: string; acquisitionDate: string; quantityRemaining: number; remainingCostBasis: number }
type TaxRule = {
  id: string; version: number; effectiveFrom: string; effectiveTo: string | null
  comeCotasEnabled: boolean; iofEnabled: boolean; comeCotasRate: number | null; comeCotasMonths: number[]
  incomeTaxRate: number | null; taxRegime: string; reviewStatus: string
}
type RateBracket = { taxRegime: string; minHoldingDays: number; maxHoldingDays: number | null; incomeTaxRate: number }
type TaxEvent = { id: string; eventDate: string; description: string; eventType: string; instrumentIds: string[] }
type Preview = {
  id: string; strategy: string; quantity: number; grossAmount: number; allocatedCostBasis: number
  taxableGain: number; incomeTaxRate: number | string; estimatedIncomeTax: number; estimatedIof: number
  comeCotasCredit: number; estimatedTaxDue: number; taxEstimateAvailable: boolean
  warnings: string[]; allocations: Array<{ lotId: string; acquisitionDate: string; quantity: number; allocatedCostBasis: number; taxableGain: number; estimatedTax: number; estimatedIof: number }>
}
const field = 'w-full rounded-xl border border-slate-300 bg-white px-3 py-2.5 text-sm text-slate-800 outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100'
const button = 'inline-flex min-h-10 items-center justify-center rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-700 disabled:opacity-50'
const today = new Date().toISOString().slice(0, 10)
const percent = (value: number | string | null) => value == null || value === '' ? '—' : `${(Number(value) * 100).toFixed(2)}%`
const money = (value: number) => new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' }).format(value)

export default function FundTaxSection({ apiBaseUrl = '' }: { apiBaseUrl?: string }) {
  const [portfolios, setPortfolios] = useState<Portfolio[]>([])
  const [funds, setFunds] = useState<Instrument[]>([])
  const [accounts, setAccounts] = useState<SettlementAccount[]>([])
  const [lots, setLots] = useState<OpenLot[]>([])
  const [portfolioId, setPortfolioId] = useState('')
  const [instrumentId, setInstrumentId] = useState('')
  const [rules, setRules] = useState<TaxRule[]>([])
  const [rateBrackets, setRateBrackets] = useState<RateBracket[]>([])
  const [events, setEvents] = useState<TaxEvent[]>([])
  const [audit, setAudit] = useState<Array<Record<string, unknown>>>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [effectiveFrom, setEffectiveFrom] = useState(today)
  const [effectiveTo, setEffectiveTo] = useState('')
  const [comeCotasEnabled, setComeCotasEnabled] = useState(true)
  const [iofEnabled, setIofEnabled] = useState(false)
  const [comeCotasRate, setComeCotasRate] = useState('0.15')
  const [comeCotasMonths, setComeCotasMonths] = useState('5,11')
  const [incomeTaxRate, setIncomeTaxRate] = useState('0.15')
  const [taxRegime, setTaxRegime] = useState('LONG_TERM')
  const [confirmRule, setConfirmRule] = useState(false)
  const [eventDate, setEventDate] = useState(today)
  const [eventDescription, setEventDescription] = useState('')
  const [eventJustification, setEventJustification] = useState('')
  const [eventEvidence, setEventEvidence] = useState('')
  const [eventFunds, setEventFunds] = useState<string[]>([])
  const [showFundPicker, setShowFundPicker] = useState(false)
  const [fundPickerSearch, setFundPickerSearch] = useState('')
  const [fundPickerSelection, setFundPickerSelection] = useState<string[]>([])
  const [previewDate, setPreviewDate] = useState(today)
  const [quantity, setQuantity] = useState('')
  const [unitPrice, setUnitPrice] = useState('')
  const [strategy, setStrategy] = useState('FIFO')
  const [manualAllocations, setManualAllocations] = useState('')
  const [preview, setPreview] = useState<Preview | null>(null)
  const [settlementAccountId, setSettlementAccountId] = useState('')
  const [tradeDate, setTradeDate] = useState(today)
  const [settlementDate, setSettlementDate] = useState(today)
  const [manualIncomeTaxAmount, setManualIncomeTaxAmount] = useState('')
  const [manualIofAmount, setManualIofAmount] = useState('')
  const [manualTaxReason, setManualTaxReason] = useState('')
  const [taxEvidenceReference, setTaxEvidenceReference] = useState('')

  const loadData = useCallback(async () => {
    const [portfolioResponse, accountResponse, fundResponses] = await Promise.all([
      apiFetch(`${apiBaseUrl}/api/portfolios`),
      apiFetch(`${apiBaseUrl}/api/accounts`),
      Promise.all(['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].map(assetClass =>
        apiFetch(`${apiBaseUrl}/api/instruments?assetClass=${assetClass}`))),
    ])
    if (!portfolioResponse.ok || !accountResponse.ok) throw new Error('Unable to load portfolios or settlement accounts.')
    const portfolioData = await portfolioResponse.json() as Portfolio[]
    const accountData = await accountResponse.json() as SettlementAccount[]
    setAccounts(accountData)
    setSettlementAccountId(current => accountData.some(item => item.id === current) ? current : accountData[0]?.id ?? '')
    const fundData: Instrument[] = []
    for (const response of fundResponses) {
      if (!response.ok) throw new Error('Unable to load fund instruments.')
      fundData.push(...await response.json() as Instrument[])
    }
    setPortfolios(portfolioData)
    setFunds(fundData)
    setPortfolioId(current => portfolioData.some(item => item.id === current) ? current : portfolioData[0]?.id ?? '')
    setInstrumentId(current => fundData.some(item => item.id === current) ? current : fundData[0]?.id ?? '')
  }, [apiBaseUrl])

  const loadLots = useCallback(async () => {
    if (!portfolioId || !instrumentId) { setLots([]); return }
    const response = await apiFetch(`${apiBaseUrl}/api/fund-tax/lots?portfolioId=${portfolioId}&instrumentId=${instrumentId}`)
    if (!response.ok) throw new Error('Unable to load open lots.')
    setLots(await response.json() as OpenLot[])
  }, [apiBaseUrl, portfolioId, instrumentId])

  const loadDetails = useCallback(async () => {
    if (!instrumentId) return

    async function loadEndpoint<T>(path: string): Promise<T> {
      const response = await apiFetch(`${apiBaseUrl}${path}`)
      if (!response.ok) {
        let detail = ''
        try {
          const body = await response.json() as { message?: string; detail?: string }
          detail = body.message || body.detail || ''
        } catch {
          // The HTTP status and endpoint are enough to identify non-JSON failures.
        }
        throw new Error(`GET ${path} returned HTTP ${response.status}${detail ? `: ${detail}` : ''}`)
      }
      return await response.json() as T
    }

    const paths = [
      `/api/fund-tax/instruments/${instrumentId}/rules`,
      '/api/fund-tax/events',
      '/api/fund-tax/audit',
      '/api/fund-tax/rate-brackets',
    ]
    const results = await Promise.allSettled([
      loadEndpoint<TaxRule[]>(paths[0]),
      loadEndpoint<TaxEvent[]>(paths[1]),
      loadEndpoint<Array<Record<string, unknown>>>(paths[2]),
      loadEndpoint<RateBracket[]>(paths[3]),
    ])

    if (results[0].status === 'fulfilled') setRules(results[0].value)
    if (results[1].status === 'fulfilled') setEvents(results[1].value)
    if (results[2].status === 'fulfilled') setAudit(results[2].value)
    if (results[3].status === 'fulfilled') setRateBrackets(results[3].value)

    const failures = results.flatMap((result, index) => result.status === 'rejected'
      ? [result.reason instanceof Error ? result.reason.message : `GET ${paths[index]} failed.`]
      : [])
    if (failures.length > 0) {
      throw new Error(`Unable to load all tax history data: ${failures.join('; ')}`)
    }
  }, [apiBaseUrl, instrumentId])

  useEffect(() => { void loadData().catch(reason => setError(reason instanceof Error ? reason.message : 'Unable to load tax section.')) }, [loadData])
  useEffect(() => { void loadDetails().catch(reason => setError(reason instanceof Error ? reason.message : 'Unable to load tax history.')) }, [loadDetails])
  useEffect(() => { void loadLots().catch(reason => setError(reason instanceof Error ? reason.message : 'Unable to load open lots.')) }, [loadLots])

  async function submit(event: FormEvent<HTMLFormElement>, url: string, body: unknown, success: string) {
    event.preventDefault()
    setBusy(true); setError(''); setNotice('')
    try {
      const response = await apiFetch(`${apiBaseUrl}${url}`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
      })
      if (!response.ok) {
        const result = await response.json().catch(() => ({})) as { detail?: string; message?: string }
        throw new Error(result.detail || result.message || 'Request failed.')
      }
      setNotice(success)
      await loadDetails()
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Request failed.')
    } finally { setBusy(false) }
  }

  function createRule(event: FormEvent<HTMLFormElement>) {
    return submit(event, `/api/fund-tax/instruments/${instrumentId}/rules`, {
      effectiveFrom, effectiveTo: effectiveTo || null, comeCotasEnabled, iofEnabled,
      comeCotasRate: comeCotasEnabled ? Number(comeCotasRate) : null,
      comeCotasMonths: comeCotasEnabled ? comeCotasMonths.split(',').map(value => Number(value.trim())).filter(Number.isInteger) : [],
      incomeTaxRate: ['FIXED', 'CUSTOM'].includes(taxRegime) && incomeTaxRate !== '' ? Number(incomeTaxRate) : null,
      taxRegime, reviewStatus: confirmRule ? 'CONFIRMED' : 'PENDING_REVIEW', sourceType: 'MANUAL',
    }, confirmRule ? 'Confirmed tax rule version registered.' : 'Tax rule version registered as pending review.')
  }

  const selectedEventFunds = funds.filter(fund => eventFunds.includes(fund.id))
  const filteredPickerFunds = funds.filter(fund => {
    const query = fundPickerSearch.trim().toLocaleLowerCase('pt-BR')
    if (!query) return true
    const normalizedQuery = query.replace(/\\D/g, '')
    const cnpj = (fund.cvmCnpj ?? '').replace(/\\D/g, '')
    return fund.name.toLocaleLowerCase('pt-BR').includes(query)
      || fund.code.toLocaleLowerCase('pt-BR').includes(query)
      || (normalizedQuery.length > 0 && cnpj.includes(normalizedQuery))
  })

  function openFundPicker() {
    setFundPickerSelection(eventFunds)
    setFundPickerSearch('')
    setShowFundPicker(true)
  }

  function applyFundPickerSelection() {
    setEventFunds(fundPickerSelection)
    setShowFundPicker(false)
  }

  function createEvent(event: FormEvent<HTMLFormElement>) {
    return submit(event, '/api/fund-tax/events', {
      eventDate, eventType: 'SPECIAL_COME_COTAS', description: eventDescription,
      justification: eventJustification, evidenceReference: eventEvidence || null,
      instrumentIds: eventFunds,
    }, 'Special come-cotas event registered.')
  }

  async function runPreview(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setBusy(true); setError(''); setNotice(''); setPreview(null)
    try {
      const body: Record<string, unknown> = {
        portfolioId, instrumentId, previewDate, quantity: Number(quantity),
        unitPrice: Number(unitPrice), strategy,
      }
      if (strategy === 'MANUAL') body.manualAllocations = JSON.parse(manualAllocations)
      const response = await apiFetch(`${apiBaseUrl}/api/fund-tax/redemption-preview`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
      })
      if (!response.ok) {
        const result = await response.json().catch(() => ({})) as { detail?: string; message?: string }
        throw new Error(result.detail || result.message || 'Unable to calculate preview.')
      }
      setPreview(await response.json() as Preview)
      await loadDetails()
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to calculate preview.')
    } finally { setBusy(false) }
  }

  async function runRegularComeCotas() {
    if (!portfolioId || !instrumentId || !unitPrice) return
    setBusy(true); setError(''); setNotice('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/fund-tax/come-cotas/preview`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ portfolioId, instrumentId, referenceDate: previewDate, unitPrice: Number(unitPrice) }),
      })
      if (!response.ok) {
        const result = await response.json().catch(() => ({})) as { detail?: string; message?: string }
        throw new Error(result.detail || result.message || 'Unable to calculate regular come-cotas.')
      }
      const result = await response.json() as { lotsProcessed: number; newTaxAdvance: number }
      setNotice(`Come-cotas normal calculado: ${result.lotsProcessed} lotes; antecipação ${money(result.newTaxAdvance)}.`)
      await loadDetails()
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to calculate regular come-cotas.')
    } finally { setBusy(false) }
  }

  async function runSpecialComeCotas(eventId: string) {
    if (!portfolioId || !instrumentId || !unitPrice) return
    setBusy(true); setError(''); setNotice('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/fund-tax/events/${eventId}/calculate`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ portfolioId, instrumentId, unitPrice: Number(unitPrice) }),
      })
      if (!response.ok) {
        const result = await response.json().catch(() => ({})) as { detail?: string; message?: string }
        throw new Error(result.detail || result.message || 'Unable to calculate special come-cotas.')
      }
      const result = await response.json() as { lotsProcessed: number; newTaxAdvance: number }
      setNotice(`Come-cotas especial calculado: ${result.lotsProcessed} lotes; antecipação ${money(result.newTaxAdvance)}.`)
      await loadDetails()
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to calculate special come-cotas.')
    } finally { setBusy(false) }
  }

  async function executeRedemption() {
    if (!preview || !settlementAccountId) return
    setBusy(true); setError(''); setNotice('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/fund-tax/redemptions`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Idempotency-Key': crypto.randomUUID() },
        body: JSON.stringify({ previewId: preview.id, accountId: settlementAccountId, tradeDate, settlementDate,
          manualIncomeTaxAmount: manualIncomeTaxAmount === '' ? null : Number(manualIncomeTaxAmount),
          manualIofAmount: manualIofAmount === '' ? null : Number(manualIofAmount),
          manualTaxReason: manualIncomeTaxAmount !== '' || manualIofAmount !== '' ? manualTaxReason : null,
          taxEvidenceReference: manualIncomeTaxAmount !== '' || manualIofAmount !== '' ? taxEvidenceReference : null,
        }),
      })
      if (!response.ok) {
        const result = await response.json().catch(() => ({})) as { detail?: string; message?: string }
        throw new Error(result.detail || result.message || 'Unable to execute redemption.')
      }
      const result = await response.json() as { transactionId: string; replayed: boolean }
      setNotice(`Resgate registrado. Transação: ${result.transactionId}${result.replayed ? ' (reprocessamento idempotente)' : ''}.`)
      setManualIncomeTaxAmount(''); setManualIofAmount(''); setManualTaxReason(''); setTaxEvidenceReference('')
      await loadDetails()
      await loadLots()
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to execute redemption.')
    } finally { setBusy(false) }
  }

  return (
    <div className="space-y-6">
      <div className="rounded-2xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">
        <strong>Ambiente experimental:</strong> LedgerFlow é uma aplicação de teste. Regras, cálculos e operações de fundos são experimentais e não constituem orientação para decisões reais de investimento ou tributação.
      </div>
      {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 p-3 text-sm text-red-700">{error}</div>}
      {notice && <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 p-3 text-sm text-emerald-800">{notice}</div>}

      <section className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-6">
        <div className="mb-4">
          <h2 className="text-lg font-bold text-slate-900">Regras fiscais versionadas</h2>
          <p className="mt-1 text-sm text-slate-500">Cada alteração cria uma nova versão com vigência própria; versões anteriores não são sobrescritas.</p>
        </div>
        <div className="grid gap-3 md:grid-cols-2">
          <label className="text-sm font-medium text-slate-700">Fundo
            <select className={field + ' mt-1'} value={instrumentId} onChange={event => setInstrumentId(event.target.value)}>
              {funds.map(fund => <option key={fund.id} value={fund.id}>{fund.name} · {fund.code}</option>)}
            </select>
          </label>
          <label className="text-sm font-medium text-slate-700">Regime tributário
            <select className={field + ' mt-1'} value={taxRegime} onChange={event => setTaxRegime(event.target.value)}>
              <option value="SHORT_TERM">Curto prazo (22,5% / 20%)</option><option value="LONG_TERM">Longo prazo (22,5% / 20% / 17,5% / 15%)</option><option value="FIXED">Alíquota fixa</option>
              <option value="EXEMPT">Isento</option><option value="CUSTOM">Personalizado</option>
            </select>
          </label>
        </div>
        <div className="mt-4 rounded-xl border border-slate-200 p-4">
          <h3 className="text-sm font-semibold text-slate-800">Tabela regressiva de IR por prazo de aplicação</h3>
          <p className="mt-1 text-xs text-slate-500">Dias corridos entre aquisição do lote e resgate. A classificação curto/longo prazo é definida na regra do fundo.</p>
          <div className="mt-3 grid gap-4 md:grid-cols-2">
            {(['SHORT_TERM', 'LONG_TERM'] as const).map(regime => (
              <div key={regime}>
                <p className="mb-2 text-xs font-semibold text-slate-700">{regime === 'SHORT_TERM' ? 'Fundos de curto prazo' : 'Fundos de longo prazo'}</p>
                <div className="space-y-1 text-xs text-slate-600">
                  {rateBrackets.filter(item => item.taxRegime === regime).map(item => (
                    <div key={item.minHoldingDays} className="flex justify-between border-b border-slate-100 py-1">
                      <span>{item.maxHoldingDays == null ? `A partir de ${item.minHoldingDays} dias` : `${item.minHoldingDays} a ${item.maxHoldingDays} dias`}</span>
                      <strong>{percent(item.incomeTaxRate)}</strong>
                    </div>
                  ))}
                </div>
              </div>
            ))}
          </div>
        </div>
        <form onSubmit={createRule} className="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-4">
          <label className="text-sm text-slate-600">Início da vigência<input required type="date" className={field + ' mt-1'} value={effectiveFrom} onChange={e => setEffectiveFrom(e.target.value)} /></label>
          <label className="text-sm text-slate-600">Fim da vigência<input type="date" className={field + ' mt-1'} value={effectiveTo} onChange={e => setEffectiveTo(e.target.value)} /></label>
          {['FIXED', 'CUSTOM'].includes(taxRegime) && <label className="text-sm text-slate-600">Alíquota fixa de IR (fração, ex. 0,15)<input type="number" min="0" max="1" step="0.000001" className={field + ' mt-1'} value={incomeTaxRate} onChange={e => setIncomeTaxRate(e.target.value)} /></label>}
          {['SHORT_TERM', 'LONG_TERM'].includes(taxRegime) && <div className="flex items-center rounded-xl bg-blue-50 px-3 py-2 text-sm text-blue-800">IR calculado automaticamente pela tabela regressiva, conforme o prazo de cada lote.</div>}
          {taxRegime === 'EXEMPT' && <div className="flex items-center rounded-xl bg-slate-50 px-3 py-2 text-sm text-slate-600">Regime isento: não há alíquota de IR a preencher.</div>}
          <label className="flex items-center gap-2 self-end pb-3 text-sm text-slate-700"><input type="checkbox" checked={comeCotasEnabled} onChange={e => setComeCotasEnabled(e.target.checked)} /> Sujeito a come-cotas</label>
          <label className="flex items-center gap-2 self-end pb-3 text-sm text-slate-700"><input type="checkbox" checked={iofEnabled} onChange={e => setIofEnabled(e.target.checked)} /> Sujeito a IOF no resgate em menos de 30 dias</label>
          {comeCotasEnabled && <>
            <label className="text-sm text-slate-600">Alíquota come-cotas<input type="number" min="0" max="1" step="0.000001" className={field + ' mt-1'} value={comeCotasRate} onChange={e => setComeCotasRate(e.target.value)} /></label>
            <label className="text-sm text-slate-600">Meses (separados por vírgula)<input className={field + ' mt-1'} value={comeCotasMonths} onChange={e => setComeCotasMonths(e.target.value)} /></label>
          </>}
          <label className="flex items-end gap-2 pb-3 text-sm text-slate-700"><input type="checkbox" checked={confirmRule} onChange={e => setConfirmRule(e.target.checked)} /> Revisei e confirmo a regra e sua evidência</label>
          <div className="flex items-end"><button disabled={busy || !instrumentId} className={button}>Registrar nova versão</button></div>
        </form>
        <div className="mt-5 overflow-x-auto">
          <table className="w-full min-w-[680px] text-left text-sm">
            <thead className="text-xs uppercase text-slate-500"><tr><th className="py-2">Versão</th><th>Vigência</th><th>Come-cotas</th><th>IOF</th><th>IR</th><th>Revisão</th></tr></thead>
            <tbody>{rules.map(rule => <tr key={rule.id} className="border-t border-slate-100"><td className="py-3">v{rule.version}</td><td>{rule.effectiveFrom} – {rule.effectiveTo || 'atual'}</td><td>{rule.comeCotasEnabled ? percent(rule.comeCotasRate) + ' · ' + rule.comeCotasMonths.join(', ') : 'Não'}</td><td>{rule.iofEnabled ? 'Sim' : 'Não'}</td><td>{percent(rule.incomeTaxRate)}</td><td>{rule.reviewStatus}</td></tr>)}
              {rules.length === 0 && <tr><td colSpan={6} className="py-4 text-slate-500">Nenhuma regra cadastrada para este fundo.</td></tr>}</tbody>
          </table>
        </div>
      </section>

      {showFundPicker && <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/50 p-4" role="presentation" onMouseDown={event => { if (event.target === event.currentTarget) setShowFundPicker(false) }}>
        <section role="dialog" aria-modal="true" aria-labelledby="fund-picker-title" className="flex max-h-[85vh] w-full max-w-2xl flex-col rounded-2xl bg-white shadow-2xl">
          <div className="border-b border-slate-200 p-5"><div className="flex items-start justify-between gap-3"><div><h2 id="fund-picker-title" className="text-lg font-bold text-slate-900">Adicionar fundos para regime especial</h2><p className="mt-1 text-sm text-slate-500">Pesquise por nome ou CNPJ e selecione todos os fundos que participarão deste evento.</p></div><button type="button" aria-label="Fechar" className="rounded-lg px-2 py-1 text-xl text-slate-500 hover:bg-slate-100" onClick={() => setShowFundPicker(false)}>×</button></div>
            <input autoFocus className={field + ' mt-4'} value={fundPickerSearch} onChange={event => setFundPickerSearch(event.target.value)} placeholder="Buscar fundo pelo nome ou CNPJ" />
            <p className="mt-2 text-xs text-slate-500">{fundPickerSelection.length} selecionado(s) · {filteredPickerFunds.length} resultado(s)</p>
          </div>
          <div className="min-h-0 flex-1 space-y-1 overflow-y-auto p-3">{filteredPickerFunds.map(fund => <label key={fund.id} className="flex cursor-pointer items-start gap-3 rounded-xl p-3 hover:bg-slate-50"><input type="checkbox" className="mt-1" checked={fundPickerSelection.includes(fund.id)} onChange={event => setFundPickerSelection(current => event.target.checked ? [...current, fund.id] : current.filter(id => id !== fund.id))} /><span className="min-w-0 flex-1"><span className="block text-sm font-medium text-slate-800">{fund.name}</span><span className="mt-0.5 block text-xs text-slate-500">{fund.cvmCnpj ? `CNPJ ${fund.cvmCnpj}` : fund.code} · {fund.assetClass}</span></span></label>)}
            {filteredPickerFunds.length === 0 && <p className="p-6 text-center text-sm text-slate-500">Nenhum fundo encontrado para essa pesquisa.</p>}</div>
          <div className="flex flex-wrap justify-end gap-2 border-t border-slate-200 p-4"><button type="button" className="inline-flex min-h-10 items-center justify-center rounded-xl border border-slate-300 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50" onClick={() => setShowFundPicker(false)}>Cancelar</button><button type="button" className={button} onClick={applyFundPickerSelection}>Adicionar {fundPickerSelection.length} fundo(s)</button></div>
        </section>
      </div>}

      <section className="grid gap-6 xl:grid-cols-2">
        <div className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-6">
          <h2 className="text-lg font-bold text-slate-900">Come-cotas especial</h2>
          <p className="mt-1 text-sm text-slate-500">Evento isolado, associado somente aos fundos selecionados por quem o cadastrou.</p>
          <form onSubmit={createEvent} className="mt-4 space-y-3">
            <label className="block text-sm text-slate-600">Data do evento<input required type="date" className={field + ' mt-1'} value={eventDate} onChange={e => setEventDate(e.target.value)} /></label>
            <label className="block text-sm text-slate-600">Descrição<input required className={field + ' mt-1'} value={eventDescription} onChange={e => setEventDescription(e.target.value)} /></label>
            <label className="block text-sm text-slate-600">Justificativa<textarea required rows={2} className={field + ' mt-1'} value={eventJustification} onChange={e => setEventJustification(e.target.value)} /></label>
            <label className="block text-sm text-slate-600">Referência/evidência<input className={field + ' mt-1'} value={eventEvidence} onChange={e => setEventEvidence(e.target.value)} /></label>
            <div className="rounded-xl border border-slate-200 p-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div><p className="text-sm font-semibold text-slate-800">Fundos participantes</p><p className="text-xs text-slate-500">{eventFunds.length} fundo(s) selecionado(s)</p></div>
                <button type="button" className="inline-flex min-h-10 items-center justify-center rounded-xl border border-blue-200 bg-blue-50 px-4 py-2 text-sm font-semibold text-blue-700 hover:bg-blue-100" onClick={openFundPicker}>Adicionar fundos para regime especial</button>
              </div>
              {selectedEventFunds.length > 0 ? <div className="mt-3 flex flex-wrap gap-2">{selectedEventFunds.map(fund => <span key={fund.id} className="inline-flex items-center gap-2 rounded-full bg-slate-100 px-3 py-1.5 text-xs text-slate-700">{fund.name}<button type="button" aria-label={`Remover ${fund.name}`} className="font-bold text-slate-500 hover:text-red-600" onClick={() => setEventFunds(current => current.filter(id => id !== fund.id))}>×</button></span>)}</div> : <p className="mt-3 text-sm text-slate-500">Nenhum fundo adicionado. Use o botão para pesquisar e selecionar os participantes.</p>}
            </div>
            <button className={button} disabled={busy || eventFunds.length === 0}>Registrar evento especial</button>
          </form>
          <div className="mt-4 space-y-2">{events.map(item => <div key={item.id} className="rounded-xl bg-slate-50 p-3 text-sm"><strong>{item.description}</strong><div className="text-slate-500">{item.eventDate} · {item.instrumentIds.length} fundo(s) selecionado(s)</div>{item.instrumentIds.includes(instrumentId) && <button type="button" className={button + ' mt-2'} disabled={busy || !portfolioId || !unitPrice} onClick={() => void runSpecialComeCotas(item.id)}>Calcular para o fundo selecionado</button>}</div>)}</div>
        </div>

        <div className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-6">
          <h2 className="text-lg font-bold text-slate-900">Preview tributário de resgate</h2>
          <p className="mt-1 text-sm text-slate-500">Simula resgates parciais sem movimentar posição ou caixa.</p>
          <form onSubmit={runPreview} className="mt-4 space-y-3">
            <label className="block text-sm text-slate-600">Carteira<select className={field + ' mt-1'} value={portfolioId} onChange={e => setPortfolioId(e.target.value)}>{portfolios.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select></label>
            <label className="block text-sm text-slate-600">Data de referência<input type="date" className={field + ' mt-1'} value={previewDate} onChange={e => setPreviewDate(e.target.value)} /></label>
            <div className="grid grid-cols-2 gap-3">
              <label className="text-sm text-slate-600">Quantidade<input required type="number" min="0.00000001" step="0.00000001" className={field + ' mt-1'} value={quantity} onChange={e => setQuantity(e.target.value)} /></label>
              <label className="text-sm text-slate-600">Valor da cota (R$)<input required type="number" min="0.01" step="0.01" className={field + ' mt-1'} value={unitPrice} onChange={e => setUnitPrice(limitDecimalPlaces(e.target.value))} /></label>
            </div>
            <label className="block text-sm text-slate-600">Estratégia de alocação<select className={field + ' mt-1'} value={strategy} onChange={e => setStrategy(e.target.value)}><option value="FIFO">FIFO</option><option value="LIFO">LIFO</option><option value="LOWEST_TAX">Menor imposto estimado</option><option value="MANUAL">Alocação manual</option></select></label>
            {strategy === 'MANUAL' && <div className="space-y-2"><p className="text-xs text-slate-500">Lotes disponíveis: use os IDs abaixo para montar as alocações manuais.</p><div className="max-h-32 overflow-auto rounded-lg border border-slate-200 p-2 text-xs">{lots.map(lot => <div key={lot.id} className="flex justify-between gap-3 py-1"><code>{lot.id}</code><span>{lot.quantityRemaining} cotas · custo {money(lot.remainingCostBasis)}</span></div>)}</div><label className="block text-sm text-slate-600">Alocações JSON<textarea required rows={3} className={field + ' mt-1 font-mono'} placeholder='[{"lotId":"...","quantity":10}]' value={manualAllocations} onChange={e => setManualAllocations(e.target.value)} /></label></div>}
            <div className="flex flex-wrap gap-2"><button className={button} disabled={busy || !portfolioId || !instrumentId}>Calcular preview</button><button type="button" className="inline-flex min-h-10 items-center justify-center rounded-xl border border-slate-300 bg-white px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-50" disabled={busy || !portfolioId || !instrumentId || !unitPrice} onClick={() => void runRegularComeCotas()}>Calcular come-cotas normal</button></div>
          </form>
          {preview && <div className="mt-5 rounded-xl border border-blue-100 bg-blue-50/60 p-4">
            <div className="grid grid-cols-2 gap-3 text-sm sm:grid-cols-3">
              <div><span className="text-slate-500">Valor bruto</span><strong className="mt-1 block">{money(preview.grossAmount)}</strong></div>
              <div><span className="text-slate-500">Custo alocado</span><strong className="mt-1 block">{money(preview.allocatedCostBasis)}</strong></div>
              <div><span className="text-slate-500">Ganho tributável</span><strong className="mt-1 block">{money(preview.taxableGain)}</strong></div>
              <div><span className="text-slate-500">IOF estimado</span><strong className="mt-1 block">{money(preview.estimatedIof)}</strong></div>
              <div><span className="text-slate-500">IR estimado (após IOF)</span><strong className="mt-1 block">{money(preview.estimatedIncomeTax)}</strong></div>
              <div><span className="text-slate-500">Crédito come-cotas</span><strong className="mt-1 block">{money(preview.comeCotasCredit)}</strong></div>
              <div><span className="text-slate-500">Imposto estimado</span><strong className="mt-1 block">{money(preview.estimatedTaxDue)}</strong></div>
            </div>
            {!preview.taxEstimateAvailable && <p className="mt-3 text-sm font-medium text-amber-800">Regra fiscal confirmada não encontrada para a data. Estimativa incompleta.</p>}
            <div className="mt-3 space-y-1 text-xs text-slate-600">{preview.warnings.map(warning => <p key={warning}>• {warning}</p>)}</div>
            <div className="mt-4 grid gap-3 sm:grid-cols-3"><label className="text-sm text-slate-600">Conta de liquidação<select className={field + ' mt-1'} value={settlementAccountId} onChange={e => setSettlementAccountId(e.target.value)}>{accounts.map(account => <option key={account.id} value={account.id}>{account.accountNumber} · {account.accountHolder} ({account.currency})</option>)}</select></label><label className="text-sm text-slate-600">Data da operação<input type="date" className={field + ' mt-1'} value={tradeDate} onChange={e => setTradeDate(e.target.value)} /></label><label className="text-sm text-slate-600">Liquidação<input type="date" className={field + ' mt-1'} value={settlementDate} onChange={e => setSettlementDate(e.target.value)} /></label></div>
            <div className="mt-4 rounded-xl border border-slate-200 p-4">
              <h3 className="text-sm font-semibold text-slate-800">Impostos efetivos informados pela instituição (opcional)</h3>
              <p className="mt-1 text-xs text-slate-500">Informe IR e/ou IOF efetivamente cobrados. Campos em branco mantêm a estimativa automática; os valores informados ficam registrados separadamente, com motivo e evidência.</p>
              <div className="mt-3 grid gap-3 sm:grid-cols-2">
                <label className="text-sm text-slate-600">IR efetivo (R$)<input type="number" min="0" step="0.01" className={field + ' mt-1'} value={manualIncomeTaxAmount} onChange={e => setManualIncomeTaxAmount(limitDecimalPlaces(e.target.value))} placeholder="Opcional" /></label>
                <label className="text-sm text-slate-600">IOF efetivo (R$)<input type="number" min="0" step="0.01" className={field + ' mt-1'} value={manualIofAmount} onChange={e => setManualIofAmount(limitDecimalPlaces(e.target.value))} placeholder="Opcional" /></label>
                {(manualIncomeTaxAmount !== '' || manualIofAmount !== '') && <>
                  <label className="text-sm text-slate-600 sm:col-span-2">Motivo do lançamento manual<input required className={field + ' mt-1'} value={manualTaxReason} onChange={e => setManualTaxReason(e.target.value)} placeholder="Ex.: valor do extrato ou informe da administradora" /></label>
                  <label className="text-sm text-slate-600 sm:col-span-2">Referência/evidência (opcional)<input className={field + ' mt-1'} value={taxEvidenceReference} onChange={e => setTaxEvidenceReference(e.target.value)} placeholder="Documento, protocolo ou observação" /></label>
                </>}
              </div>
            </div>
            <button type="button" className={button + ' mt-4'} disabled={busy || !settlementAccountId || strategy === 'MANUAL' && !manualAllocations || (manualIncomeTaxAmount !== '' || manualIofAmount !== '') && !manualTaxReason.trim()} onClick={() => void executeRedemption()}>Confirmar resgate parcial</button>
            <div className="mt-4 overflow-x-auto"><table className="w-full min-w-[520px] text-left text-xs"><thead><tr><th className="py-2">Lote</th><th>Quantidade</th><th>Custo</th><th>Ganho</th><th>IOF</th><th>IR</th></tr></thead><tbody>{preview.allocations.map(item => <tr key={item.lotId} className="border-t border-blue-100"><td className="py-2 font-mono">{item.lotId.slice(0, 8)}</td><td>{item.quantity}</td><td>{money(item.allocatedCostBasis)}</td><td>{money(item.taxableGain)}</td><td>{money(item.estimatedIof)}</td><td>{money(item.estimatedTax)}</td></tr>)}</tbody></table></div>
          </div>}
        </div>
      </section>

      <section className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-6">
        <h2 className="text-lg font-bold text-slate-900">Histórico auditável</h2>
        <p className="mt-1 text-sm text-slate-500">Eventos, versões fiscais, snapshots e previews são registrados sem sobrescrever o histórico.</p>
        <div className="mt-4 space-y-2">{audit.map((entry, index) => <div key={String(entry.id ?? index)} className="flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 py-3 text-sm"><div><strong>{String(entry.aggregateType)} · {String(entry.action)}</strong><div className="text-xs text-slate-500">{String(entry.reason ?? '')}</div></div><span className="text-xs text-slate-500">{String(entry.createdAt ?? '')}</span></div>)}
          {audit.length === 0 && <p className="py-3 text-sm text-slate-500">Nenhuma atividade registrada ainda.</p>}</div>
      </section>
    </div>
  )
}
