import { useEffect, useState, type FormEvent } from 'react'
import { apiFetch } from '../api'
import { getIntlLocale, useI18n } from '../i18n'

type FundInstrument = {
  id: string
  code: string
  name: string
  assetClass: string
  cvmCnpj?: string | null
}

type FundRule = {
  id: string
  instrumentId: string
  ruleCode: string
  valueNumeric: number | string
  valueText: string
  unit: string
  effectiveFrom: string
  effectiveTo: string
  essential: boolean
  sourceType: string
  sourceDocumentUrl: string
  sourceDocumentSha256: string
  sourcePage: number | string
  evidenceText: string
  extractionMethod: string
  confidence: number | string
  reviewStatus: string
}

type Issuer = { id: string; code: string; name: string; federal: boolean; countryCode: string | null }

type FundProvider = {
  id: string
  cnpj: string
  legalName: string
  cvmCode: string
  countryCode: string
  status: string
  roles: string[]
}

const essentialRules = [
  { value: 'applicationQuotation', label: 'Application quotation' },
  { value: 'applicationSettlement', label: 'Application settlement' },
  { value: 'redemptionQuotation', label: 'Redemption quotation' },
  { value: 'redemptionSettlement', label: 'Redemption settlement' },
]
const ruleOptions = [
  ...essentialRules,
  { value: 'applicationCutoffTime', label: 'Application cutoff time' },
  { value: 'redemptionCutoffTime', label: 'Redemption cutoff time' },
  { value: 'minimumApplication', label: 'Minimum application' },
  { value: 'minimumBalance', label: 'Minimum balance' },
  { value: 'minimumMovement', label: 'Minimum movement' },
  { value: 'redemptionGracePeriod', label: 'Redemption grace period' },
  { value: 'administrationFee', label: 'Administration fee' },
  { value: 'managementFee', label: 'Management fee' },
  { value: 'performanceFee', label: 'Performance fee' },
  { value: 'entryFee', label: 'Entry fee' },
  { value: 'exitFee', label: 'Exit fee' },
  { value: 'benchmark', label: 'Performance benchmark' },
  { value: 'investmentPolicy', label: 'Investment policy' },
  { value: 'targetAudience', label: 'Target audience' },
  { value: 'taxTreatment', label: 'Tax treatment' },
  { value: 'derivativesAllowed', label: 'Derivatives allowed' },
  { value: 'leverageAllowed', label: 'Leverage allowed' },
]
const roles = [
  { value: 'ADMINISTRATOR', label: 'Administrator' },
  { value: 'MANAGER', label: 'Manager' },
  { value: 'CUSTODIAN', label: 'Custodian' },
]
const inputClass = 'min-h-10 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100'
const buttonClass = 'inline-flex min-h-10 items-center justify-center rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-700 disabled:opacity-50'
const secondaryButtonClass = 'inline-flex min-h-10 items-center justify-center rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm font-semibold text-slate-600 hover:bg-slate-50'

export default function FundAdministration({
  apiBaseUrl,
  instruments,
  preferredFundId,
}: {
  apiBaseUrl: string
  instruments: FundInstrument[]
  preferredFundId?: string
}) {
  const { t } = useI18n()
  const funds = instruments.filter(item => ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(item.assetClass))
  const [selectedFundId, setSelectedFundId] = useState('')
  const [fundSearch, setFundSearch] = useState('')
  const [rulesList, setRulesList] = useState<FundRule[]>([])
  const [providers, setProviders] = useState<FundProvider[]>([])
  const [selectedProviderId, setSelectedProviderId] = useState('')
  const [providerRole, setProviderRole] = useState('ADMINISTRATOR')
  const [editingRuleId, setEditingRuleId] = useState('')
  const [ruleCode, setRuleCode] = useState('applicationSettlement')
  const [valueNumeric, setValueNumeric] = useState('')
  const [valueText, setValueText] = useState('')
  const [unit, setUnit] = useState('BUSINESS_DAYS')
  const [effectiveFrom, setEffectiveFrom] = useState(new Date().toISOString().slice(0, 10))
  const [effectiveTo, setEffectiveTo] = useState('')
  const [sourceUrl, setSourceUrl] = useState('')
  const [sourceHash, setSourceHash] = useState('')
  const [sourcePage, setSourcePage] = useState('')
  const [evidenceText, setEvidenceText] = useState('')
  const [extractionMethod, setExtractionMethod] = useState('MANUAL')
  const [confidence, setConfidence] = useState('')
  const [sourceType, setSourceType] = useState('MANUAL')
  const [reviewStatus, setReviewStatus] = useState('CONFIRMED')
  const [providerName, setProviderName] = useState('')
  const [providerCnpj, setProviderCnpj] = useState('')
  const [providerCvmCode, setProviderCvmCode] = useState('')
  const [providerCreateRole, setProviderCreateRole] = useState('ADMINISTRATOR')
  const [providerSearch, setProviderSearch] = useState('')
  const [issuers, setIssuers] = useState<Issuer[]>([])
  const [issuerSearch, setIssuerSearch] = useState('')
  const [selectedIssuerId, setSelectedIssuerId] = useState('')
  const [issuerCode, setIssuerCode] = useState('')
  const [issuerName, setIssuerName] = useState('')
  const [busy, setBusy] = useState(false)
  const [importingRules, setImportingRules] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  useEffect(() => {
    if (preferredFundId && funds.some(item => item.id === preferredFundId)) {
      setSelectedFundId(preferredFundId)
    } else if (!selectedFundId && funds.length > 0) {
      setSelectedFundId(funds[0].id)
    }
  }, [funds, preferredFundId, selectedFundId])

  async function loadRules(fundId: string) {
    if (!fundId) { setRulesList([]); return }
    const response = await apiFetch(`${apiBaseUrl}/api/instruments/${fundId}/fund-rules`)
    if (!response.ok) throw new Error(await response.text())
    setRulesList(await response.json() as FundRule[])
  }

  async function loadProviders(query = providerSearch) {
    const params = new URLSearchParams()
    if (query.trim()) params.set('q', query.trim())
    const response = await apiFetch(`${apiBaseUrl}/api/fund-service-providers?${params.toString()}`)
    if (!response.ok) throw new Error(await response.text())
    setProviders(await response.json() as FundProvider[])
  }

  useEffect(() => {
    void loadRules(selectedFundId).catch(reason => setError(reason instanceof Error ? reason.message : 'Unable to load fund rules.'))
  }, [selectedFundId])

  useEffect(() => {
    void loadProviders('').catch(reason => setError(reason instanceof Error ? reason.message : 'Unable to load providers.'))
    void loadIssuers('').catch(reason => setError(reason instanceof Error ? reason.message : 'Unable to load issuers.'))
  }, [])


  async function loadIssuers(query = issuerSearch) {
    const params = new URLSearchParams()
    if (query.trim()) params.set('q', query.trim())
    const response = await apiFetch(`${apiBaseUrl}/api/issuers?${params.toString()}`)
    if (!response.ok) throw new Error(await response.text())
    setIssuers(await response.json() as Issuer[])
  }


  async function importCvmRules() {
    if (!selectedFundId) return
    setImportingRules(true); setError(''); setNotice('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/market-data/cvm/funds/${selectedFundId}/import-rules`, {
        method: 'POST',
      })
      if (!response.ok) throw new Error(await response.text())
      const result = await response.json() as { imported: number; alreadyPresent: number; totalAvailable: number }
      await loadRules(selectedFundId)
      setNotice(result.totalAvailable === 0
        ? t('No CVM rules have been extracted for this CNPJ yet. Run the Lâmina extraction in Market Data Import Center, then retry.')
        : `${t('CVM import completed')}: ${result.imported} ${t('new rules')}, ${result.alreadyPresent} ${t('already imported')}.`)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to import CVM fund rules.')
    } finally { setImportingRules(false) }
  }

  async function createIssuer(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setBusy(true); setError(''); setNotice('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/issuers`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ code: issuerCode, name: issuerName, federal: false, countryCode: 'BR' }),
      })
      if (!response.ok) throw new Error(await response.text())
      const created = await response.json() as Issuer
      setIssuerCode(''); setIssuerName('')
      await loadIssuers('')
      setSelectedIssuerId(created.id)
      setNotice(t('Issuer created.'))
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to create issuer.')
    } finally { setBusy(false) }
  }

  async function assignIssuer(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedFundId || !selectedIssuerId) return
    setBusy(true); setError(''); setNotice('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/instruments/${selectedFundId}/issuer`, {
        method: 'PUT', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ issuerId: selectedIssuerId }),
      })
      if (!response.ok) throw new Error(await response.text())
      setNotice(t('Issuer linked to fund.'))
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to link issuer.')
    } finally { setBusy(false) }
  }

  async function saveRule(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedFundId) return
    setBusy(true); setError(''); setNotice('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/instruments/${selectedFundId}/fund-rules${editingRuleId ? `/${editingRuleId}` : ''}`, {
        method: editingRuleId ? 'PUT' : 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          ruleCode, valueNumeric: valueNumeric.trim() ? Number(valueNumeric) : null,
          valueText: valueText.trim() || null, unit, effectiveFrom: effectiveFrom || null,
          effectiveTo: effectiveTo || null, sourceType: editingRuleId ? sourceType : (sourceUrl ? 'CVM_REGULATION' : 'MANUAL'),
          sourceDocumentUrl: sourceUrl || null, sourceDocumentSha256: sourceHash || null,
          sourcePage: sourcePage ? Number(sourcePage) : null, evidenceText: evidenceText || null,
          extractionMethod, confidence: confidence ? Number(confidence) : null, reviewStatus,
        }),
      })
      if (!response.ok) throw new Error(await response.text())
      setEditingRuleId(''); setValueNumeric(''); setValueText(''); setEffectiveTo(''); setSourceUrl(''); setSourceHash(''); setSourcePage(''); setEvidenceText(''); setExtractionMethod('MANUAL'); setConfidence(''); setSourceType('MANUAL'); setReviewStatus('CONFIRMED')
      await loadRules(selectedFundId)
      setNotice(t('Fund rule saved with its validity period.'))
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to save fund rule.')
    } finally { setBusy(false) }
  }

  function editRule(rule: FundRule) {
    setEditingRuleId(rule.id)
    setRuleCode(rule.ruleCode)
    setValueNumeric(rule.valueNumeric === '' ? '' : String(rule.valueNumeric))
    setValueText(rule.valueText || '')
    setUnit(rule.unit)
    setEffectiveFrom(rule.effectiveFrom || '')
    setEffectiveTo(rule.effectiveTo || '')
    setSourceUrl(rule.sourceDocumentUrl || '')
    setSourceHash(rule.sourceDocumentSha256 || '')
    setSourcePage(rule.sourcePage === '' ? '' : String(rule.sourcePage))
    setEvidenceText(rule.evidenceText || '')
    setExtractionMethod(rule.extractionMethod || 'MANUAL')
    setConfidence(rule.confidence === '' ? '' : String(rule.confidence))
    setSourceType(rule.sourceType || 'MANUAL')
    setReviewStatus(rule.reviewStatus || 'PENDING_REVIEW')
    setError('')
    setNotice('')
  }

  function cancelRuleEdit() {
    setEditingRuleId('')
    setRuleCode('applicationSettlement')
    setValueNumeric('')
    setValueText('')
    setUnit('BUSINESS_DAYS')
    setEffectiveFrom(new Date().toISOString().slice(0, 10))
    setEffectiveTo('')
    setSourceUrl('')
    setSourceHash('')
    setSourcePage('')
    setEvidenceText('')
    setExtractionMethod('MANUAL')
    setConfidence('')
    setSourceType('MANUAL')
    setReviewStatus('CONFIRMED')
  }

  async function createProvider(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setBusy(true); setError(''); setNotice('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/fund-service-providers`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          legalName: providerName, cnpj: providerCnpj || null, cvmCode: providerCvmCode || null,
          roles: [providerCreateRole], sourceType: 'MANUAL',
        }),
      })
      if (!response.ok) throw new Error(await response.text())
      const created = await response.json() as FundProvider
      setProviderName(''); setProviderCnpj(''); setProviderCvmCode('')
      await loadProviders('')
      setSelectedProviderId(created.id)
      setProviderRole(providerCreateRole)
      setNotice(t('Fund service provider created.'))
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to create provider.')
    } finally { setBusy(false) }
  }

  async function assignProvider(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedFundId || !selectedProviderId) return
    setBusy(true); setError(''); setNotice('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/instruments/${selectedFundId}/fund-providers`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ providerId: selectedProviderId, role: providerRole, sourceType: 'MANUAL' }),
      })
      if (!response.ok) throw new Error(await response.text())
      setNotice(t('Provider linked to fund.'))
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to link provider.')
    } finally { setBusy(false) }
  }

  const selectedFund = funds.find(item => item.id === selectedFundId)
  const filteredFunds = funds.filter(item => `${item.name} ${item.code}`.toLocaleLowerCase().includes(fundSearch.trim().toLocaleLowerCase()))
  const fmtDate = (value: string) => value ? new Date(`${value}T12:00:00`).toLocaleDateString(getIntlLocale()) : '—'

  return (
    <div className="space-y-5">
      <section className="rounded-2xl border border-slate-200 bg-white p-5">
        <h3 className="font-bold text-slate-900">{t('Fund rules and service providers')}</h3>
        <p className="mt-1 text-sm text-slate-500">{t('Maintain versioned operating terms, administrators, managers and custodians for each fund.')}</p>
        <div className="mt-4 max-w-2xl space-y-2">
          <label className="block text-xs font-semibold text-slate-600">{t('Search fund by name or code')}</label>
          <input className={inputClass} value={fundSearch} onChange={event => setFundSearch(event.target.value)} placeholder={t('Type the fund name or ticker')} />
          <label className="mb-1.5 block text-xs font-semibold text-slate-600">{t('Select fund')}</label>
          <select className={inputClass} value={selectedFundId} onChange={event => setSelectedFundId(event.target.value)}>
            <option value="">{t('Choose a fund')}</option>
            {filteredFunds.map(item => <option key={item.id} value={item.id}>{item.name} · {item.code}</option>)}
          </select>
          {selectedFund && <p className="mt-2 text-xs text-slate-500">{selectedFund.assetClass} · {selectedFund.code}{selectedFund.cvmCnpj ? ` · CNPJ ${selectedFund.cvmCnpj}` : ''}</p>}
          <div className="mt-3 flex flex-wrap items-center gap-3">
            <button type="button" className={buttonClass} disabled={importingRules || !selectedFund?.cvmCnpj} onClick={() => void importCvmRules()}>
              {importingRules ? t('Importing CVM rules...') : t('Import rules from Market Data')}
            </button>
            <span className="text-xs text-slate-500">{t('Find a fund by CNPJ or name in the CVM catalogue above, add it to Core, then import its extracted rules here.')}</span>
          </div>
        </div>
      </section>

      {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 p-3 text-sm text-red-700">{error}</div>}
      {notice && <div role="status" className="rounded-xl border border-green-200 bg-green-50 p-3 text-sm text-green-700">{notice}</div>}

      {!selectedFundId ? (
        <section className="rounded-2xl border border-slate-200 bg-white p-8 text-center text-sm text-slate-500">{t('No fund instruments are registered yet. Import or create a fund instrument first.')}</section>
      ) : (
        <>
          <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
            <div className="border-b border-slate-100 p-5">
              <h3 className="font-bold">{t('Operating rules')}</h3>
              <p className="mt-1 text-sm text-slate-500">{t('The three highlighted settlement and quotation deadlines are essential. All other fund rules can also be recorded.')}</p>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full min-w-[900px] text-left text-sm">
                <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr>
                  <th className="px-4 py-3">{t('Rule')}</th><th className="px-4 py-3">{t('Value')}</th><th className="px-4 py-3">{t('Day basis / unit')}</th><th className="px-4 py-3">{t('Valid from')}</th><th className="px-4 py-3">{t('Valid until')}</th><th className="px-4 py-3">{t('Review')}</th><th className="px-4 py-3">{t('Source / evidence')}</th><th className="px-4 py-3">{t('Actions')}</th>
                </tr></thead>
                <tbody className="divide-y divide-slate-100">
                  {rulesList.map(rule => <tr key={rule.id} className={rule.essential ? 'bg-blue-50/60' : ''}>
                    <td className="px-4 py-3 font-semibold">{t(ruleOptions.find(item => item.value === rule.ruleCode)?.label ?? rule.ruleCode)} {rule.essential && <span className="ml-1 rounded bg-blue-100 px-2 py-0.5 text-[10px] font-bold text-blue-800">{t('ESSENTIAL')}</span>}</td>
                    <td className="px-4 py-3">{rule.valueNumeric !== '' && rule.valueNumeric != null ? rule.valueNumeric : rule.valueText || '—'}</td>
                    <td className="px-4 py-3">{t(rule.unit === 'BUSINESS_DAYS' ? 'Business days' : rule.unit === 'CALENDAR_DAYS' ? 'Calendar days' : rule.unit)}</td><td className="px-4 py-3">{fmtDate(rule.effectiveFrom)}</td><td className="px-4 py-3">{fmtDate(rule.effectiveTo)}</td><td className="px-4 py-3">{t(rule.reviewStatus === 'CONFIRMED' ? 'Confirmed' : rule.reviewStatus === 'PENDING_REVIEW' ? 'Pending review' : rule.reviewStatus)}</td><td className="max-w-sm px-4 py-3 text-xs text-slate-500">{rule.sourceDocumentUrl && <a className="font-semibold text-blue-600 hover:underline" href={rule.sourceDocumentUrl} target="_blank" rel="noreferrer">{t('Source document')}{rule.sourcePage ? ` · p. ${rule.sourcePage}` : ''}</a>}{rule.evidenceText && <p className="mt-1 line-clamp-3">{rule.evidenceText}</p>}{rule.confidence !== '' && rule.confidence != null && <p className="mt-1">{t('Extraction confidence')}: {Math.round(Number(rule.confidence) * 100)}%</p>}</td><td className="px-4 py-3"><button type="button" className={secondaryButtonClass} onClick={() => editRule(rule)}>{t('Review / edit')}</button></td>
                  </tr>)}
                </tbody>
              </table>
              {rulesList.length === 0 && <p className="p-5 text-sm text-slate-500">{t('No rules registered for this fund yet.')}</p>}
            </div>
          </section>

          <section className="rounded-2xl border border-slate-200 bg-white p-5">
            <h3 className="font-bold">{t(editingRuleId ? 'Edit fund rule' : 'Add fund rule')}</h3>
            <form onSubmit={event => void saveRule(event)} className="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-4">
              <label className="text-xs font-semibold text-slate-600">{t('Rule')}<select className={inputClass} value={ruleCode} onChange={event => setRuleCode(event.target.value)}>{ruleOptions.map(item => <option key={item.value} value={item.value}>{t(item.label)}</option>)}</select></label>
              <label className="text-xs font-semibold text-slate-600">{t('Numeric value')}<input type="number" step="any" className={inputClass} value={valueNumeric} onChange={event => setValueNumeric(event.target.value)} placeholder="e.g. 2" /></label>
              <label className="text-xs font-semibold text-slate-600">{t('Text value')}<input className={inputClass} value={valueText} onChange={event => setValueText(event.target.value)} placeholder={t('Optional description')} /></label>
              <label className="text-xs font-semibold text-slate-600">{t('Unit / day basis')}<select className={inputClass} value={unit} onChange={event => setUnit(event.target.value)}><option value="BUSINESS_DAYS">{t('Business days')}</option><option value="CALENDAR_DAYS">{t('Calendar days')}</option><option value="PERCENTAGE">{t('Percentage')}</option><option value="CURRENCY">{t('Currency')}</option><option value="AMOUNT">{t('Amount')}</option><option value="TEXT">{t('Text')}</option><option value="BOOLEAN">{t('Yes / no')}</option><option value="MONTHS">{t('Months')}</option></select></label>
              <label className="text-xs font-semibold text-slate-600">{t('Valid from')}<input type="date" className={inputClass} value={effectiveFrom} onChange={event => setEffectiveFrom(event.target.value)} /></label>
              <label className="text-xs font-semibold text-slate-600">{t('Valid until')}<input type="date" className={inputClass} value={effectiveTo} onChange={event => setEffectiveTo(event.target.value)} /></label>
              <label className="text-xs font-semibold text-slate-600">{t('Source document URL')}<input className={inputClass} value={sourceUrl} onChange={event => setSourceUrl(event.target.value)} /></label>
              <label className="text-xs font-semibold text-slate-600">{t('Source page')}<input type="number" min="1" className={inputClass} value={sourcePage} onChange={event => setSourcePage(event.target.value)} /></label><label className="text-xs font-semibold text-slate-600">{t('Review status')}<select className={inputClass} value={reviewStatus} onChange={event => setReviewStatus(event.target.value)}><option value="PENDING_REVIEW">{t('Pending review')}</option><option value="CONFIRMED">{t('Confirmed')}</option><option value="REJECTED">{t('Rejected')}</option></select></label>
              <div className="flex gap-2 md:col-span-2 xl:col-span-4"><button className={buttonClass} disabled={busy || (!valueNumeric.trim() && !valueText.trim())}>{busy ? t('Saving...') : t(editingRuleId ? 'Update rule' : 'Save rule')}</button>{editingRuleId && <button type="button" className={secondaryButtonClass} onClick={cancelRuleEdit}>{t('Cancel edit')}</button>}</div>
            </form>
          </section>

          <div className="grid gap-5 xl:grid-cols-3">
            <section className="rounded-2xl border border-slate-200 bg-white p-5">
              <h3 className="font-bold">{t('Create service provider')}</h3>
              <p className="mt-1 text-sm text-slate-500">{t('Add an administrator, manager or custodian once and reuse the entity across funds.')}</p>
              <form onSubmit={event => void createProvider(event)} className="mt-4 space-y-3">
                <input required className={inputClass} value={providerName} onChange={event => setProviderName(event.target.value)} placeholder={t('Legal name')} />
                <input className={inputClass} value={providerCnpj} onChange={event => setProviderCnpj(event.target.value)} placeholder="CNPJ" />
                <input className={inputClass} value={providerCvmCode} onChange={event => setProviderCvmCode(event.target.value)} placeholder={t('CVM code (optional)')} />
                <select className={inputClass} value={providerCreateRole} onChange={event => setProviderCreateRole(event.target.value)}>{roles.map(role => <option key={role.value} value={role.value}>{t(role.label)}</option>)}</select>
                <button className={secondaryButtonClass} disabled={busy || !providerName.trim()}>{t('Create provider')}</button>
              </form>
            </section>
            <section className="rounded-2xl border border-slate-200 bg-white p-5">
              <h3 className="font-bold">{t('Create or search issuer')}</h3>
              <p className="mt-1 text-sm text-slate-500">{t('Reuse the existing issuer catalogue for the selected fund.')}</p>
              <form onSubmit={event => void createIssuer(event)} className="mt-4 space-y-3">
                <input required className={inputClass} value={issuerCode} onChange={event => setIssuerCode(event.target.value)} placeholder={t('Issuer code')} />
                <input required className={inputClass} value={issuerName} onChange={event => setIssuerName(event.target.value)} placeholder={t('Issuer legal name')} />
                <button className={secondaryButtonClass} disabled={busy || !issuerCode.trim() || !issuerName.trim()}>{t('Create issuer')}</button>
              </form>
              <form onSubmit={event => { event.preventDefault(); void loadIssuers() }} className="mt-4 flex gap-2">
                <input className={inputClass} value={issuerSearch} onChange={event => setIssuerSearch(event.target.value)} placeholder={t('Search issuer')} />
                <button className={secondaryButtonClass}>{t('Search')}</button>
              </form>
              <form onSubmit={event => void assignIssuer(event)} className="mt-3 space-y-3">
                <select required className={inputClass} value={selectedIssuerId} onChange={event => setSelectedIssuerId(event.target.value)}>
                  <option value="">{t('Select issuer')}</option>
                  {issuers.map(issuer => <option key={issuer.id} value={issuer.id}>{issuer.name} · {issuer.code}</option>)}
                </select>
                <button className={buttonClass} disabled={busy || !selectedIssuerId}>{t('Link issuer to selected fund')}</button>
              </form>
            </section>
            <section className="rounded-2xl border border-slate-200 bg-white p-5">
              <h3 className="font-bold">{t('Search and link provider')}</h3>
              <form onSubmit={event => { event.preventDefault(); void loadProviders() }} className="mt-4 flex gap-2">
                <input className={inputClass} value={providerSearch} onChange={event => setProviderSearch(event.target.value)} placeholder={t('Search by name or CNPJ')} />
                <button className={secondaryButtonClass}>{t('Search')}</button>
              </form>
              <form onSubmit={event => void assignProvider(event)} className="mt-3 space-y-3">
                <select required className={inputClass} value={selectedProviderId} onChange={event => setSelectedProviderId(event.target.value)}>
                  <option value="">{t('Select provider')}</option>
                  {providers.map(provider => <option key={provider.id} value={provider.id}>{provider.legalName}{provider.cnpj ? ` · ${provider.cnpj}` : ''}</option>)}
                </select>
                <select className={inputClass} value={providerRole} onChange={event => setProviderRole(event.target.value)}>{roles.map(role => <option key={role.value} value={role.value}>{t(role.label)}</option>)}</select>
                <button className={buttonClass} disabled={busy || !selectedProviderId}>{t('Link to selected fund')}</button>
              </form>
            </section>
          </div>
        </>
      )}
    </div>
  )
}
