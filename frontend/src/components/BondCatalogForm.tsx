import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { apiFetch } from '../api'
import { useI18n } from '../i18n'

type Instrument = {
  id: string
  code: string
  name: string
  assetClass: string
  currency: string
  isin: string | null
  issuer: string | null
  exchange: string | null
  maturityDate: string | null
  editableByCurrentUser?: boolean
}
type TreasuryQuote = {
  officialTitle: string
  referenceDate: string
  purchaseRate: number | null
  redemptionRate: number | null
  purchasePrice: number | null
  redemptionPrice: number | null
  markToMarketPrice: number | null
  source: string
  importedAt: string
}
type Issuer = { id: string; code: string; name: string; federal: boolean; countryCode: string | null }
type Coupon = {
  id?: string
  couponNumber: number
  paymentDate: string
  amortizationPercent: number | null
  interestReincorporated: boolean
}
type Bond = {
  instrument: Instrument
  indexer: string | null
  contractedRate: number | null
  contractedRateUnit: string | null
  issueDate: string | null
  accrualStartDate: string | null
  maturityDate: string
  couponPaymentsPerYear: number | null
  preFixedRatePercent: number | null
  yieldDayBasis: string | null
  yieldRateConvention: string | null
  dayCountConvention: string | null
  amortizationType: string | null
  amortizationBasis: 'ISSUE_VALUE' | 'COUPON_DATE_VALUE'
  businessDayConvention: string | null
  issuerCountryCode: string
  bondCategory: string
  brazilianTaxIncentive: string
  coupons: Array<Coupon & { id: string; code: string; maturityDate: string }>
}
type PortfolioOption = { id: string; name: string; countryCode: string | null }
type AdjustedCoupon = { id: string; couponNumber: number; contractualPaymentDate: string; adjustedPaymentDate: string; countryCode: string; calendarId: string; businessDayConvention: string }
type AuditEntry = {
  id: string
  couponId: string
  action: 'CREATED' | 'UPDATED'
  changedByUserId: string
  previousValues: string
  newValues: string
  changedAt: string
}
type Props = {
  apiBaseUrl: string
  initialInstrument?: Instrument
  initialValues?: { code: string; name: string; currency: string; isin: string; issuer: string; exchange: string }
  onSaved: (instrument: Instrument) => void
  onCancel: () => void
}
const inputClass = 'min-h-10 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900'
const buttonClass = 'rounded-lg bg-blue-600 px-4 py-2.5 text-sm font-semibold text-white disabled:opacity-50'
const secondaryButtonClass = 'rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm font-semibold text-slate-700 disabled:opacity-50'
const emptyCoupon = (couponNumber: number, paymentDate: string, amortizationPercent: number | null = 0): Coupon => ({
  couponNumber, paymentDate, amortizationPercent, interestReincorporated: false,
})
function addMonths(date: string, months: number): string {
  const [year, month, day] = date.split('-').map(Number)
  const first = new Date(Date.UTC(year, month - 1 + months, 1))
  const lastDay = new Date(Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0)).getUTCDate()
  const anchorLastDay = new Date(Date.UTC(year, month, 0)).getUTCDate()
  const targetDay = day === anchorLastDay ? lastDay : Math.min(day, lastDay)
  return [first.getUTCFullYear(), String(first.getUTCMonth() + 1).padStart(2, '0'), String(targetDay).padStart(2, '0')].join('-')
}
export default function BondCatalogForm({ apiBaseUrl, initialInstrument, initialValues, onSaved, onCancel }: Props) {
  const { t } = useI18n()
  const [code, setCode] = useState(initialInstrument?.code ?? initialValues?.code ?? '')
  const [name, setName] = useState(initialInstrument?.name ?? initialValues?.name ?? '')
  const [currency, setCurrency] = useState(initialInstrument?.currency ?? initialValues?.currency ?? 'BRL')
  const [isin, setIsin] = useState(initialInstrument?.isin ?? initialValues?.isin ?? '')
  const [issuer, setIssuer] = useState(initialInstrument?.issuer ?? initialValues?.issuer ?? '')
  const [issuerCountryCode, setIssuerCountryCode] = useState('BR')
  const [bondCategory, setBondCategory] = useState('OTHER')
  const [brazilianTaxIncentive, setBrazilianTaxIncentive] = useState('NONE')
  const [issuers, setIssuers] = useState<Issuer[]>([])
  const [issuerId, setIssuerId] = useState('')
  const [issuerSearch, setIssuerSearch] = useState('')
  const [creatingIssuer, setCreatingIssuer] = useState(false)
  const [newIssuerCode, setNewIssuerCode] = useState('')
  const [newIssuerName, setNewIssuerName] = useState('')
  const [newIssuerFederal, setNewIssuerFederal] = useState(false)
  const [issuerError, setIssuerError] = useState<string | null>(null)
  const [officialQuote, setOfficialQuote] = useState<TreasuryQuote | null>(null)
  const [exchange, setExchange] = useState(initialInstrument?.exchange ?? initialValues?.exchange ?? 'B3')
  const [indexer, setIndexer] = useState('')
  const [contractedRate, setContractedRate] = useState('')
  const [issueDate, setIssueDate] = useState('')
  const [accrualStartDate, setAccrualStartDate] = useState('')
  const [maturityDate, setMaturityDate] = useState(initialInstrument?.maturityDate ?? '')
  const [couponFrequency, setCouponFrequency] = useState('')
  const [preFixedRatePercent, setPreFixedRatePercent] = useState('')
  const [yieldDayBasis, setYieldDayBasis] = useState('')
  const [yieldRateConvention, setYieldRateConvention] = useState('')
  const [dayCountConvention, setDayCountConvention] = useState('')
  const [amortizationType, setAmortizationType] = useState('')
  const [amortizationBasis, setAmortizationBasis] = useState<'ISSUE_VALUE' | 'COUPON_DATE_VALUE'>('ISSUE_VALUE')
  const [businessDayConvention, setBusinessDayConvention] = useState('')
  const [portfolios, setPortfolios] = useState<PortfolioOption[]>([])
  const [calendarPortfolioId, setCalendarPortfolioId] = useState('')
  const [adjustedSchedule, setAdjustedSchedule] = useState<AdjustedCoupon[]>([])
  const [calendarError, setCalendarError] = useState<string | null>(null)
  const [coupons, setCoupons] = useState<Coupon[]>([])
  const [audit, setAudit] = useState<AuditEntry[]>([])
  const [auditCouponId, setAuditCouponId] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [savingCouponId, setSavingCouponId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const effectiveAmortization = (index: number): number => {
    const coupon = coupons[index]
    if (index === coupons.length - 1 && amortizationBasis === 'COUPON_DATE_VALUE') return 100
    if (index === coupons.length - 1 && coupon.amortizationPercent == null && amortizationBasis === 'ISSUE_VALUE') {
      const allocated = coupons.slice(0, index).reduce((total, item) => total + (item.amortizationPercent ?? 0), 0)
      return Math.max(0, 100 - allocated)
    }
    return coupon.amortizationPercent ?? 0
  }
  const amortizationTotal = coupons.reduce((total, _, index) => total + effectiveAmortization(index), 0)
  const remainingPrincipal = (index: number): number => {
    let remaining = 100
    for (let i = 0; i <= index; i++) {
      const percent = effectiveAmortization(i)
      remaining = amortizationBasis === 'ISSUE_VALUE'
        ? remaining - percent
        : remaining * (1 - percent / 100)
    }
    return Math.max(0, remaining)
  }
  const amortizationValid = coupons.every((_, index) => effectiveAmortization(index) >= 0 && effectiveAmortization(index) <= 100)
    && (amortizationBasis !== 'ISSUE_VALUE' || amortizationTotal <= 100.000001)

  const isEditing = Boolean(initialInstrument?.id)
  const readOnlyMode = isEditing && !initialInstrument?.editableByCurrentUser
  const selectedIssuer = issuers.find(item => item.id === issuerId)
  const isLegacyConversion = Boolean(initialInstrument?.id && !initialInstrument.maturityDate)
  const bondPath = useMemo(() => initialInstrument?.maturityDate
    ? `/api/bonds/${encodeURIComponent(initialInstrument.code)}/${initialInstrument.maturityDate}`
    : '', [initialInstrument?.code, initialInstrument?.maturityDate])

  useEffect(() => {
    let active = true
    apiFetch(apiBaseUrl + '/api/issuers')
      .then(async response => {
        if (!response.ok) throw new Error('Unable to load issuers')
        return await response.json() as Issuer[]
      })
      .then(data => {
        if (!active) return
        setIssuers(data)
        const selected = data.find(item => item.name.toLowerCase() === issuer.toLowerCase())
          ?? (issuer.toLowerCase().includes('tesouro nacional') || issuer.toLowerCase().includes('tesouro direto')
            ? data.find(item => item.code === 'TESOURO_DIRETO') : undefined)
        if (selected) setIssuerId(selected.id)
      })
      .catch(loadError => { if (active) setIssuerError(loadError instanceof Error ? t(loadError.message) : 'Unable to load issuers.') })
    return () => { active = false }
  }, [apiBaseUrl])

  async function createIssuer() {
    setIssuerError(null)
    try {
      const response = await apiFetch(apiBaseUrl + '/api/issuers', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ code: newIssuerCode, name: newIssuerName, federal: newIssuerFederal, countryCode: 'BR' }),
      })
      const data = await response.json() as Issuer & { message?: string }
      if (!response.ok) throw new Error(data.message || 'Unable to create issuer')
      setIssuers(current => [...current.filter(item => item.id !== data.id), data].sort((a, b) => a.name.localeCompare(b.name)))
      setIssuerId(data.id)
      setIssuer(data.name)
      setCreatingIssuer(false)
      setNewIssuerCode('')
      setNewIssuerName('')
      setNewIssuerFederal(false)
    } catch (createError) {
      setIssuerError(createError instanceof Error ? t(createError.message) : 'Unable to create issuer.')
    }
  }

  useEffect(() => {
    if (!bondPath) { setOfficialQuote(null); return }
    let active = true
    apiFetch(apiBaseUrl + bondPath + '/market-data')
      .then(async response => {
        if (response.status === 204 || response.status === 404) return null
        if (!response.ok) throw new Error('Unable to load official Treasury quote data')
        return await response.json() as TreasuryQuote
      })
      .then(data => { if (active) setOfficialQuote(data) })
      .catch(() => { if (active) setOfficialQuote(null) })
    return () => { active = false }
  }, [apiBaseUrl, bondPath])

  useEffect(() => {
    if (!initialInstrument || !bondPath) return
    let active = true
    setLoading(true)
    apiFetch(apiBaseUrl + bondPath)
      .then(async response => {
        if (!response.ok) throw new Error(`Unable to load bond (HTTP ${response.status})`)
        return await response.json() as Bond
      })
      .then(bond => {
        if (!active) return
        const loadedIndexer = bond.indexer ?? ''
        setIndexer(loadedIndexer)
        if (loadedIndexer && loadedIndexer !== 'PREFIXED') {
          const legacySpread = bond.contractedRateUnit === 'PERCENTAGE_POINTS_PER_YEAR'
            ? bond.contractedRate
            : null
          setContractedRate((bond.contractedRateUnit === 'PERCENTAGE_OF_INDEX'
            ? (bond.contractedRate ?? 100)
            : 100).toString())
          setPreFixedRatePercent((bond.preFixedRatePercent ?? legacySpread)?.toString() ?? '')
        } else {
          setContractedRate('')
          setPreFixedRatePercent(bond.preFixedRatePercent?.toString() ?? '')
        }
        setIssueDate(bond.issueDate ?? '')
        setAccrualStartDate(bond.accrualStartDate ?? '')
        setMaturityDate(bond.maturityDate)
        setCouponFrequency(bond.couponPaymentsPerYear?.toString() ?? '')
        setYieldDayBasis(bond.yieldDayBasis ?? '')
        setYieldRateConvention(bond.yieldRateConvention ?? '')
        setDayCountConvention(bond.dayCountConvention ?? '')
        setAmortizationType(bond.amortizationType ?? '')
        setAmortizationBasis(bond.amortizationBasis ?? 'ISSUE_VALUE')
        setBusinessDayConvention(bond.businessDayConvention ?? '')
        setIssuerCountryCode(bond.issuerCountryCode ?? 'BR')
        setBondCategory(bond.bondCategory ?? 'OTHER')
        setBrazilianTaxIncentive(bond.brazilianTaxIncentive ?? 'NONE')
        setCoupons(bond.coupons.map(item => ({
          id: item.id, couponNumber: item.couponNumber, paymentDate: item.paymentDate,
          amortizationPercent: Number(item.amortizationPercent), interestReincorporated: item.interestReincorporated,
        })))
      })
      .catch(loadError => { if (active) setError(loadError instanceof Error ? t(loadError.message) : 'Unable to load bond.') })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [apiBaseUrl, bondPath, initialInstrument])

  useEffect(() => {
    let active = true
    apiFetch(apiBaseUrl + '/api/portfolios').then(async response => {
      if (!response.ok) throw new Error('Unable to load portfolios')
      return await response.json() as PortfolioOption[]
    }).then(data => {
      if (active) {
        setPortfolios(data)
        setCalendarPortfolioId(current => current || data.find(item => item.countryCode)?.id || '')
      }
    }).catch(() => { if (active) setCalendarError('Unable to load portfolios for calendar preview.') })
    return () => { active = false }
  }, [apiBaseUrl])

  useEffect(() => {
    if (!bondPath || !calendarPortfolioId || coupons.length === 0) { setAdjustedSchedule([]); return }
    let active = true
    apiFetch(apiBaseUrl + `${bondPath}/schedule?portfolioId=${encodeURIComponent(calendarPortfolioId)}${businessDayConvention ? `&businessDayConvention=${encodeURIComponent(businessDayConvention)}` : ""}`)
      .then(async response => {
        const data = await response.json() as AdjustedCoupon[] & { message?: string }
        if (!response.ok) throw new Error((data as unknown as { message?: string }).message || 'Unable to calculate adjusted dates.')
        return data
      }).then(data => { if (active) { setAdjustedSchedule(data); setCalendarError(null) } })
      .catch(loadError => { if (active) { setAdjustedSchedule([]); setCalendarError(loadError instanceof Error ? t(loadError.message) : 'Unable to calculate adjusted dates.') } })
    return () => { active = false }
  }, [apiBaseUrl, bondPath, calendarPortfolioId, coupons.length, businessDayConvention])

  function generateSchedule() {
    if (!issueDate || !accrualStartDate) {
      setError(t("Set both the issue date and accrual start date before generating the payment schedule."))
      return
    }
    if (!maturityDate) { setError(t("Set the maturity date before generating the payment schedule.")); return }
    const frequency = couponFrequency === '' ? null : Number(couponFrequency)
    if (frequency === null) { setError(t("Select coupon payments per year before generating the schedule.")); return }
    if (frequency === 0) {
      setCoupons([emptyCoupon(1, maturityDate, 100)])
      setError(null); setMessage(t("Bullet redemption generated for maturity."))
      return
    }
    const anchor = issueDate
    const accrualBoundary = accrualStartDate
    if (!anchor || !accrualBoundary || maturityDate <= anchor || maturityDate <= accrualBoundary || accrualBoundary < anchor) {
      setError(t('Issue date and accrual start date must both be set before maturity to project periodic coupons.'))
      return
    }
    const interval = 12 / frequency
    const dates: string[] = []
    for (let period = 1; period <= 600; period++) {
      const next = addMonths(anchor, interval * period)
      if (next <= accrualBoundary) continue
      if (next >= maturityDate) { dates.push(maturityDate); break }
      dates.push(next)
    }
    if (!dates.length || dates[dates.length - 1] !== maturityDate) dates.push(maturityDate)
    let values = dates.map((date, index) => emptyCoupon(index + 1, date,
      index === dates.length - 1 && amortizationBasis === 'COUPON_DATE_VALUE' ? 100
        : index === dates.length - 1 && amortizationBasis === 'ISSUE_VALUE' ? null : 0))
    if (amortizationType === 'SAC' && values.length) {
      const installment = Math.floor((100 / values.length) * 1_000_000) / 1_000_000
      let outstanding = 100
      values = values.map((item, index) => {
        let percent: number | null
        if (amortizationBasis === 'ISSUE_VALUE') {
          percent = index === values.length - 1 ? null : installment
        } else {
          percent = index === values.length - 1 ? 100 : Number((installment * 100 / outstanding).toFixed(6))
          outstanding -= installment
        }
        return { ...item, amortizationPercent: percent }
      })
    }
    setCoupons(values)
    setError(null)
    setMessage(t('{{count}} future payment dates generated. Review the dates and principal amortization before saving.', { count: values.length }))
  }

  function updateCoupon(index: number, patch: Partial<Coupon>) {
    setCoupons(current => current.map((item, i) => i === index ? { ...item, ...patch } : item))
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if ((issueDate && issueDate >= maturityDate)
      || (accrualStartDate && accrualStartDate >= maturityDate)
      || (issueDate && accrualStartDate && accrualStartDate < issueDate)) {
      setError(t("Issue date must be before maturity, and accrual start date must be on or after issue date and before maturity."))
      return
    }
    if (!amortizationValid) { setError(t("Amortization percentages must be between 0 and 100, and issue-value amortization cannot exceed 100% in total.")); return }
    if (couponFrequency !== '' && coupons.length === 0 && issueDate && accrualStartDate) {
      setError(t("Generate and review the expected payment schedule before saving this Bond."))
      return
    }
    setSubmitting(true); setError(null); setMessage(null)
    try {
      const payload = {
        code, name, currency, isin: isin || null, issuer: issuer || null, issuerId: issuerId || null, exchange: exchange || null,
        issuerCountryCode, bondCategory, brazilianTaxIncentive,
        indexer: indexer || null, contractedRate: indexer && indexer !== 'PREFIXED' ? (contractedRate || '100') : null, contractedRateUnit: indexer && indexer !== 'PREFIXED' ? 'PERCENTAGE_OF_INDEX' : null,
        issueDate: issueDate || null, accrualStartDate: accrualStartDate || null, maturityDate,
        couponPaymentsPerYear: couponFrequency === '' ? null : Number(couponFrequency),
        preFixedRatePercent: preFixedRatePercent || null, yieldDayBasis: yieldDayBasis || null,
        yieldRateConvention: yieldRateConvention || null, dayCountConvention: dayCountConvention || null,
        amortizationType: amortizationType || null, amortizationBasis, businessDayConvention: businessDayConvention || null,
        instrumentId: isLegacyConversion ? initialInstrument?.id : null,
        coupons: coupons.map(coupon => ({
          paymentDate: coupon.paymentDate, amortizationPercent: coupon.amortizationPercent,
          interestReincorporated: coupon.interestReincorporated,
        })),
      }
      const response = await apiFetch(apiBaseUrl + (isEditing && !isLegacyConversion ? bondPath : '/api/bonds'), {
        method: isEditing && !isLegacyConversion ? 'PUT' : 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
      })
      const data = await response.json() as Bond & { message?: string }
      if (!response.ok) throw new Error(data.message || `Unable to save bond (HTTP ${response.status})`)
      setMessage(t("Bond details saved. Its payment schedule is available for review and audit."))
      onSaved(data.instrument)
    } catch (submitError) {
      setError(submitError instanceof TypeError && submitError.message === 'Failed to fetch'
        ? 'Could not reach the LedgerFlow API. Check your connection and try again. If the problem persists, the API or application proxy may be unavailable.'
        : submitError instanceof Error ? t(submitError.message) : 'Unable to save bond.')
    } finally { setSubmitting(false) }
  }

  async function saveCoupon(coupon: Coupon) {
    if (!coupon.id || !bondPath) return
    setSavingCouponId(coupon.id); setError(null); setMessage(null)
    try {
      const response = await apiFetch(apiBaseUrl + `${bondPath}/coupons/${coupon.id}`, {
        method: 'PUT', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          paymentDate: coupon.paymentDate, amortizationPercent: effectiveAmortization(coupon.couponNumber - 1),
          interestReincorporated: coupon.interestReincorporated,
        }),
      })
      const saved = await response.json() as Coupon & { id: string }
      if (!response.ok) throw new Error((saved as unknown as { message?: string }).message || 'Unable to save payment.')
      setCoupons(current => current.map(item => item.id === saved.id ? { ...item, ...saved } : item))
      setMessage(t('Payment {{number}} saved.', { number: coupon.couponNumber }))
    } catch (saveError) { setError(saveError instanceof Error ? t(saveError.message) : 'Unable to save payment.') }
    finally { setSavingCouponId(null) }
  }

  async function loadAudit(coupon: Coupon) {
    if (!coupon.id || !bondPath) return
    setAuditCouponId(coupon.id); setError(null)
    try {
      const response = await apiFetch(apiBaseUrl + `${bondPath}/coupons/${coupon.id}/audit`)
      if (!response.ok) throw new Error(`Unable to load audit history (HTTP ${response.status})`)
      setAudit(await response.json() as AuditEntry[])
    } catch (auditError) { setError(auditError instanceof Error ? t(auditError.message) : 'Unable to load audit history.') }
  }

  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div><h3 className="font-bold">{readOnlyMode ? t("Consult bond registration") : isLegacyConversion ? t("Complete legacy bond record") : isEditing ? t("Bond master data") : t("Register bond")}</h3><p className="mt-1 text-xs text-slate-500">{readOnlyMode ? t("This instrument is shared. Its global registration is read-only under the ownership rule.") : t("Contractual terms belong to the bond identified by code and maturity date, not to an individual investment operation.")}</p></div>
        <button type="button" onClick={onCancel} className={secondaryButtonClass}>{t("Back")}</button>
      </div>
      {error && <p role="alert" className="mt-3 rounded-lg bg-rose-50 p-3 text-sm text-rose-700">{t(error)}</p>}
      {message && <p className="mt-3 rounded-lg bg-emerald-50 p-3 text-sm text-emerald-700">{t(message)}</p>}
      {loading ? <p className="py-8 text-sm text-slate-500">{t("Loading bond details…")}</p> : (
        <form onSubmit={submit} className="mt-4 space-y-5">
          <fieldset disabled={readOnlyMode} className="space-y-5">
          <div><h4 className="text-sm font-semibold text-slate-900">{t("Bond identification")}</h4><div className="mt-3 grid min-w-0 gap-4 sm:grid-cols-2">
            <label className="text-xs font-medium text-slate-600">{t("Code")}<input required maxLength={40} readOnly={readOnlyMode} className={inputClass} value={code} onChange={event => setCode(event.target.value)} placeholder="LFT" /></label>
            <label className="text-xs font-medium text-slate-600">{t("Name")}<input required maxLength={150} className={inputClass} value={name} onChange={event => setName(event.target.value)} placeholder="Tesouro Selic 2029" /></label>
            <label className="text-xs font-medium text-slate-600">{t("Currency")}<select className={inputClass} value={currency} onChange={event => setCurrency(event.target.value)}><option>BRL</option><option>USD</option><option>EUR</option></select></label>
            <label className="block min-w-0 text-xs font-medium text-slate-600">{t("ISIN")}<span className="font-normal text-slate-400">{t("(optional)")}</span><input maxLength={12} pattern="[A-Za-z0-9]{12}" title={t("ISIN must contain exactly 12 letters or numbers when provided.")} className={inputClass} value={isin} onChange={event => setIsin(event.target.value.toUpperCase())} /><span className="mt-1 block text-[11px] font-normal text-slate-500">{t("Leave blank if the security has no ISIN. If provided, enter all 12 characters.")}</span></label>
            <div className="text-xs font-medium text-slate-600">
              <label>{t("Issuer")}<input disabled={readOnlyMode} className={inputClass} value={issuerSearch} onChange={event => setIssuerSearch(event.target.value)} placeholder={t("Search issuer by name or code")} /><select disabled={readOnlyMode} className={inputClass} value={issuerId} onChange={event => {
                const selected = issuers.find(item => item.id === event.target.value)
                setIssuerId(event.target.value)
                setIssuer(selected?.name ?? '')
              }}><option value="">{t("Select an issuer")}</option>{issuers.filter(item => !issuerSearch || (item.name + ' ' + item.code).toLowerCase().includes(issuerSearch.toLowerCase())).map(item => <option key={item.id} value={item.id}>{item.name}{item.federal ? ' · Federal' : ''}</option>)}</select></label>
              {!readOnlyMode && <button type="button" className="mt-2 text-xs font-semibold text-blue-700 underline" onClick={() => setCreatingIssuer(value => !value)}>{creatingIssuer ? t("Cancel new issuer") : t("Create new issuer")}</button>}
              {creatingIssuer && <div className="mt-2 space-y-2 rounded-lg border border-slate-200 p-3">
                <label className="block">{t("Issuer code")}<input required maxLength={40} className={inputClass} value={newIssuerCode} onChange={event => setNewIssuerCode(event.target.value.toUpperCase())} placeholder="BNDES" /></label>
                <label className="block">{t("Issuer name")}<input required maxLength={150} className={inputClass} value={newIssuerName} onChange={event => setNewIssuerName(event.target.value)} /></label>
                <label className="flex items-center gap-2"><input type="checkbox" checked={newIssuerFederal} onChange={event => setNewIssuerFederal(event.target.checked)} />{t("Federal issuer")}</label>
                <button type="button" className={secondaryButtonClass} disabled={!newIssuerCode.trim() || !newIssuerName.trim()} onClick={() => void createIssuer()}>{t("Save issuer")}</button>
              </div>}
              {issuerError && <p role="alert" className="mt-1 text-rose-600">{t(issuerError)}</p>}
              {selectedIssuer?.federal && <div className="mt-3 rounded-lg border border-blue-200 bg-blue-50 p-3 text-slate-700">
                <p className="font-semibold">{t("Federal Treasury issuer — suggested asset codes")}</p>
                <p className="mt-1">{t("Use the intuitive family code below. Keep the maturity date in its own field; do not put the SELIC identifier in the asset code.")}</p>
                <table className="mt-2 w-full text-left"><tbody>
                  <tr><td className="py-1 pr-3 font-semibold">LFT</td><td>{t("Tesouro Selic")}</td></tr>
                  <tr><td className="py-1 pr-3 font-semibold">NTN-B-PRINCIPAL</td><td>{t("Tesouro IPCA+ without semiannual coupons")}</td></tr>
                  <tr><td className="py-1 pr-3 font-semibold">NTN-B</td><td>{t("Tesouro IPCA+ with semiannual coupons")}</td></tr>
                  <tr><td className="py-1 pr-3 font-semibold">LTN</td><td>{t("Tesouro Prefixado")}</td></tr>
                  <tr><td className="py-1 pr-3 font-semibold">NTN-F</td><td>{t("Tesouro Prefixado with semiannual coupons")}</td></tr>
                  <tr><td className="py-1 pr-3 font-semibold">NTN-C</td><td>{t("Tesouro IGP-M+")}</td></tr>
                  <tr><td className="py-1 pr-3 font-semibold">RendA+</td><td>{t("Tesouro RendA+")}</td></tr>
                  <tr><td className="py-1 pr-3 font-semibold">Educa+</td><td>{t("Tesouro Educa+")}</td></tr>
                </tbody></table>
              </div>}
            </div>
            <label className="text-xs font-medium text-slate-600">{t("Issuer country (ISO-2)")}<input required maxLength={2} pattern="[A-Za-z]{2}" className={inputClass} value={issuerCountryCode} onChange={event => setIssuerCountryCode(event.target.value.toUpperCase())} placeholder="BR, US, GB..." /></label>
            <label className="text-xs font-medium text-slate-600">{t("Bond category")}<select className={inputClass} value={bondCategory} onChange={event => setBondCategory(event.target.value)}><option value="GOVERNMENT">{t("Government")}</option><option value="CORPORATE">{t("Corporate")}</option><option value="SUPRANATIONAL">{t("Supranational")}</option><option value="MUNICIPAL">{t("Municipal")}</option><option value="OTHER">{t("Other")}</option></select></label>
            <label className="text-xs font-medium text-slate-600">{t("Brazilian tax incentive")}<select className={inputClass} value={brazilianTaxIncentive} onChange={event => setBrazilianTaxIncentive(event.target.value)}><option value="NONE">{t("No Brazilian tax incentive")}</option><option value="LAW_12431_DEBENTURE">{t("Law 12.431 incentivized debenture")}</option></select></label>
            <label className="text-xs font-medium text-slate-600">{t("Exchange")}<input maxLength={30} className={inputClass} value={exchange} onChange={event => setExchange(event.target.value)} placeholder="Tesouro Direto" /></label>
            <label className="text-xs font-medium text-slate-600">{t("Maturity date")}<input required type="date" readOnly={isEditing && !isLegacyConversion} className={inputClass} value={maturityDate} onChange={event => setMaturityDate(event.target.value)} /></label>
          </div></div>
          {officialQuote && <div className="rounded-xl border border-blue-200 bg-blue-50 p-4">
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div><h4 className="text-sm font-semibold text-slate-900">{t("Official Treasury Direct market data")}</h4>
                <p className="mt-1 text-xs text-slate-600">{officialQuote.officialTitle} · {t("Reference date")} {officialQuote.referenceDate}</p></div>
              <span className="text-xs font-medium text-slate-600">{officialQuote.source}</span>
            </div>
            <div className="mt-3 grid gap-3 sm:grid-cols-3">
              <div><p className="text-xs text-slate-500">{t("Purchase rate")}</p><p className="font-semibold">{officialQuote.purchaseRate == null ? '—' : String(officialQuote.purchaseRate) + '%'}</p></div>
              <div><p className="text-xs text-slate-500">{t("Redemption rate")}</p><p className="font-semibold">{officialQuote.redemptionRate == null ? '—' : String(officialQuote.redemptionRate) + '%'}</p></div>
              <div><p className="text-xs text-slate-500">{t("PU base (mark to market)")}</p><p className="font-semibold">{officialQuote.markToMarketPrice == null ? '—' : officialQuote.markToMarketPrice.toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 8 })}</p></div>
              <div><p className="text-xs text-slate-500">{t("Purchase price")}</p><p className="font-semibold">{officialQuote.purchasePrice == null ? '—' : officialQuote.purchasePrice.toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 8 })}</p></div>
              <div><p className="text-xs text-slate-500">{t("Redemption price")}</p><p className="font-semibold">{officialQuote.redemptionPrice == null ? '—' : officialQuote.redemptionPrice.toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 8 })}</p></div>
              <div><p className="text-xs text-slate-500">{t("Last synchronization")}</p><p className="font-semibold">{new Date(officialQuote.importedAt).toLocaleString()}</p></div>
            </div>
            <p className="mt-3 text-[11px] text-slate-600">{t("The daily Treasury Direct dataset does not provide SELIC code, ISIN or issue date. These fields remain blank until confirmed by an official complementary source.")}</p>
          </div>}
          <div><h4 className="text-sm font-semibold text-slate-900">{t("Contractual and yield conventions")}</h4><div className="mt-3 grid min-w-0 gap-4 sm:grid-cols-2">
            <label className="text-xs font-medium text-slate-600">{t("Indexer")}<select className={inputClass} value={indexer} onChange={event => {
              const value = event.target.value
              setIndexer(value)
              if (value && value !== 'PREFIXED') {
                setContractedRate('100')
              } else {
                setContractedRate('')
              }
            }}><option value="">{t("Not informed")}</option><option value="PREFIXED">{t("PREFIXED")}</option><option value="CDI">CDI</option><option value="IPCA">IPCA</option><option value="SELIC">SELIC</option><option value="IGP_M">IGP-M</option><option value="CPI_US">{t("CPI (US)")}</option></select></label>
            {indexer !== '' && indexer !== 'PREFIXED' && <label className="text-xs font-medium text-slate-600">{t("Index participation (% of index)") }<input type="number" min="0" step="0.0000000001" className={inputClass} value={contractedRate} onChange={event => setContractedRate(event.target.value)} /><span className="mt-1 block text-[11px] font-normal text-slate-500">{t("Example: 100 means 100% of CDI or IPCA. The additional fixed annual spread is entered separately below.")}</span></label>}
            <label className="block min-w-0 text-xs font-medium text-slate-700">{t("Issue date")}<input type="date" max={maturityDate || undefined} disabled={isEditing && coupons.length > 0 && Boolean(issueDate)} className={inputClass} value={issueDate} onChange={event => setIssueDate(event.target.value)} /><span className="mt-1 block text-[11px] font-normal text-slate-500">{t("Optional · enter only when supplied by an official source.")}</span></label>
            <label className="block min-w-0 text-xs font-medium text-slate-700">{t("Accrual start date")}<input type="date" min={issueDate || undefined} max={maturityDate || undefined} disabled={isEditing && coupons.length > 0 && Boolean(accrualStartDate)} className={inputClass} value={accrualStartDate} onChange={event => setAccrualStartDate(event.target.value)} /><span className="mt-1 block text-[11px] font-normal text-slate-500">{t("Optional · enter only when supplied by an official source.")}</span></label>
            <label className="text-xs font-medium text-slate-600">{t("Coupon payments per year")}<select disabled={isEditing && coupons.length > 0} className={inputClass} value={couponFrequency} onChange={event => setCouponFrequency(event.target.value)}><option value="">{t("Not informed")}</option><option value="0">{t("No coupons (bullet)")}</option><option value="1">{t("1 — Annual")}</option><option value="2">{t("2 — Semiannual")}</option><option value="4">{t("4 — Quarterly")}</option><option value="6">{t("6 — Every two months")}</option><option value="12">{t("12 — Monthly")}</option></select></label>
            {indexer !== '' && <label className="text-xs font-medium text-slate-600">{t("Fixed rate / spread (% p.a.)")}<input type="number" min="0" step="0.0000000001" className={inputClass} value={preFixedRatePercent} onChange={event => setPreFixedRatePercent(event.target.value)} /></label>}
            <label className="text-xs font-medium text-slate-600">{t("Yield day basis")}<select className={inputClass} value={yieldDayBasis} onChange={event => setYieldDayBasis(event.target.value)}><option value="">{t("Not informed")}</option><option value="BUSINESS_DAYS">{t("Business days")}</option><option value="CALENDAR_DAYS">{t("Calendar days")}</option></select></label>
            <label className="text-xs font-medium text-slate-600">{t("Yield rate convention")}<select className={inputClass} value={yieldRateConvention} onChange={event => setYieldRateConvention(event.target.value)}><option value="">{t("Not informed")}</option><option value="EXPONENTIAL">{t("Exponential")}</option><option value="LINEAR">{t("Linear")}</option></select></label>
            <label className="text-xs font-medium text-slate-600">{t("Day-count convention")}<select className={inputClass} value={dayCountConvention} onChange={event => setDayCountConvention(event.target.value)}><option value="">{t("Not informed")}</option><option value="ACT_365">{t("Actual / 365")}</option><option value="ACT_360">{t("Actual / 360")}</option><option value="BUSINESS_252">{t("Business days / 252")}</option><option value="THIRTY_360">30 / 360</option></select></label>
            <label className="text-xs font-medium text-slate-600">{t("Amortization")}<select disabled={isEditing && coupons.length > 0} className={inputClass} value={amortizationType} onChange={event => setAmortizationType(event.target.value)}><option value="">{t("Not informed")}</option><option value="BULLET">{t("Bullet")}</option><option value="PERIODIC_INTEREST">{t("Periodic interest")}</option><option value="PRICE">{t("Price")}</option><option value="SAC">SAC</option><option value="CUSTOM">{t("Custom")}</option></select></label>
            <label className="text-xs font-medium text-slate-600">{t("Business day convention")}<select className={inputClass} value={businessDayConvention} onChange={event => setBusinessDayConvention(event.target.value)}><option value="">{t("Not configured")}</option><option value="FOLLOWING">{t("Following")}</option><option value="MODIFIED_FOLLOWING">{t("Modified Following")}</option><option value="PRECEDING">{t("Preceding")}</option></select></label>
          </div></div>
          <div className="rounded-xl border border-slate-200 p-4">
            <label className="block max-w-xl text-xs font-medium text-slate-600">{t("Amortization percentage is based on")}<select disabled={isEditing && coupons.length > 0} className={inputClass} value={amortizationBasis} onChange={event => { setAmortizationBasis(event.target.value as 'ISSUE_VALUE' | 'COUPON_DATE_VALUE'); setCoupons([]); setMessage(t("Amortization basis changed. Generate the payment schedule again to apply the new basis.")) }}><option value="ISSUE_VALUE">{t("Face value at issue")}</option><option value="COUPON_DATE_VALUE">{t("Outstanding value on each coupon date")}</option></select>
            </label>
            <p className="mt-2 text-xs text-slate-500">{amortizationBasis === 'ISSUE_VALUE' ? t("Each percentage is calculated over original face value. The maturity amount is automatically completed with the remaining percentage when left blank.") : t("Each percentage is calculated over principal outstanding immediately before that payment. Maturity is automatically set to 100% of the remaining principal.")}</p>
            <div className="flex flex-wrap items-center justify-between gap-3 mt-3"><div><h4 className="font-semibold text-slate-900">{t("Expected future payment schedule")}</h4><p className="mt-1 text-xs text-slate-500">{t("Generated dates are a draft. Confirm each payment date, interest incorporation flag and principal amortization percentage. After a schedule exists, edit individual rows; schedule-defining terms stay locked to preserve consistency.")}</p></div><button type="button" className={secondaryButtonClass} onClick={generateSchedule}>{t("Generate / regenerate schedule")}</button></div>
            {coupons.length > 0 && <div className="mt-3 flex flex-wrap items-center gap-3 text-xs">
              <span className="font-semibold text-slate-700">{amortizationBasis === "ISSUE_VALUE" ? "Total amortization: " + amortizationTotal.toFixed(6) + "%" : t("Amortization is calculated over outstanding principal per payment")}</span>
              <span className={amortizationValid ? 'font-semibold text-emerald-700' : 'font-semibold text-rose-700'}>{amortizationValid ? t("Percentages within limits") : t("Review amortization percentages")}</span>
              <span className="text-slate-500">{t("Outstanding principal is calculated after each payment.")}</span>
            </div>}
            {coupons.length > 0 ? <div className="mt-4 overflow-x-auto"><table className="w-full min-w-[920px] text-left text-sm"><thead className="text-xs uppercase text-slate-500"><tr><th className="pb-2 pr-3">#</th><th className="pb-2 pr-3">{t("Payment date")}</th><th className="pb-2 pr-3">{t("Amortization %")}</th><th className="pb-2 pr-3">{t("Principal after payment")}</th><th className="pb-2 pr-3">{t("Interest incorporated")}</th><th className="pb-2">{t("Audit / save")}</th></tr></thead><tbody className="divide-y divide-slate-100">{coupons.map((coupon, index) => <tr key={coupon.id ?? coupon.couponNumber}><td className="py-2 pr-3 font-semibold">{index === coupons.length - 1 ? t("Maturity") : coupon.couponNumber}</td><td className="py-2 pr-3"><input type="date" className={inputClass} value={coupon.paymentDate} onChange={event => updateCoupon(index, { paymentDate: event.target.value })} /></td><td className="py-2 pr-3"><input type="number" min="0" max="100" step="0.000001" disabled={index === coupons.length - 1 && amortizationBasis === 'COUPON_DATE_VALUE'} className={inputClass} value={coupon.amortizationPercent == null && index === coupons.length - 1 && amortizationBasis === 'ISSUE_VALUE' ? effectiveAmortization(index) : coupon.amortizationPercent ?? ''} onChange={event => updateCoupon(index, { amortizationPercent: event.target.value === '' ? null : Number(event.target.value) })} /></td><td className="py-2 pr-3 font-mono">{remainingPrincipal(index).toFixed(6)}%</td><td className="py-2 pr-3"><label className="flex items-center gap-2"><input type="checkbox" checked={coupon.interestReincorporated} onChange={event => updateCoupon(index, { interestReincorporated: event.target.checked })} /><span className="text-xs">{t("Yes")}</span></label></td><td className="py-2"><div className="flex gap-2"><button type="button" className={secondaryButtonClass} disabled={!coupon.id} onClick={() => void loadAudit(coupon)}>{t("History")}</button><button type="button" className={buttonClass} disabled={!coupon.id || savingCouponId === coupon.id} onClick={() => void saveCoupon(coupon)}>{savingCouponId === coupon.id ? t("Saving…") : t("Save")}</button></div></td></tr>)}</tbody></table></div> : <p className="mt-3 text-sm text-slate-500">{t("No schedule generated yet. Periodic coupon dates require an issue date or accrual start date. A bullet bond can still be scheduled at maturity.")}</p>}
            {bondPath && coupons.length > 0 && <div className="mt-4 rounded-lg border border-slate-200 p-3">
              <div className="flex flex-wrap items-center justify-between gap-3"><div><h5 className="text-sm font-semibold">{t("Portfolio-adjusted payment dates")}</h5><p className="text-xs text-slate-500">{t("Contractual dates remain unchanged; the portfolio country selects the holiday calendar. Preview uses the last saved schedule.")}</p></div>
                <select className={`${inputClass} max-w-xs`} value={calendarPortfolioId} onChange={event => setCalendarPortfolioId(event.target.value)}><option value="">{t("Select portfolio")}</option>{portfolios.map(item => <option key={item.id} value={item.id}>{item.name} · {item.countryCode ?? t("country not set")}</option>)}</select>
              </div>
              {calendarError && <p className="mt-2 text-xs text-rose-600">{t(calendarError)}</p>}
              {adjustedSchedule.length > 0 && <div className="mt-3 overflow-x-auto"><table className="w-full text-left text-xs"><thead><tr className="text-slate-500"><th className="pb-2 pr-3">#</th><th className="pb-2 pr-3">{t("Contractual date")}</th><th className="pb-2">{t("Adjusted date")}</th></tr></thead><tbody>{adjustedSchedule.map(item => <tr key={item.id} className="border-t border-slate-100"><td className="py-2 pr-3">{item.couponNumber}</td><td className="py-2 pr-3">{item.contractualPaymentDate}</td><td className="py-2 font-semibold">{item.adjustedPaymentDate}</td></tr>)}</tbody></table><p className="mt-2 text-[11px] text-slate-500">{t("Calendar")} {adjustedSchedule[0].calendarId} · {adjustedSchedule[0].businessDayConvention}</p></div>}
            </div>}
            {auditCouponId && <div className="mt-4 rounded-lg bg-slate-50 p-3"><div className="flex items-center justify-between"><h5 className="text-sm font-semibold">{t("Payment change history")}</h5><button type="button" className={secondaryButtonClass} onClick={() => setAuditCouponId(null)}>{t("Close")}</button></div>{audit.length ? <ul className="mt-2 space-y-2 text-xs">{audit.map(item => <li key={item.id} className="rounded border border-slate-200 bg-white p-2"><p className="font-semibold">{item.action} · {new Date(item.changedAt).toLocaleString()}</p><p className="mt-1">{t("Before:")} {item.previousValues}</p><p>{t("After:")} {item.newValues}</p><p className="text-slate-500">{t("Changed by:")} {item.changedByUserId}</p></li>)}</ul> : <p className="mt-2 text-xs text-slate-500">{t("No changes recorded for this payment yet.")}</p>}</div>}
          </div>
          </fieldset>
          <div className="flex flex-wrap gap-2">{!readOnlyMode && <button disabled={submitting} className={buttonClass}>{submitting ? t("Saving…") : isLegacyConversion ? t("Convert to Bond and confirm schedule") : isEditing ? t("Save bond details") : t("Create bond and confirm schedule")}</button>}<button type="button" onClick={onCancel} className={secondaryButtonClass}>{readOnlyMode ? t("Close cadastro") : t("Cancel")}</button></div>
        </form>
      )}
    </section>
  )
}
